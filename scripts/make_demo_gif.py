#!/usr/bin/env python3
"""Renders docs/demo.gif and docs/report.png from docs/sample-report/index.html with headless Chrome and Pillow.

    ./gradlew sampleReport && python3 scripts/make_demo_gif.py

The GIF scrolls through the real page; nothing is drawn by hand.
"""
import os
import shutil
import subprocess
import sys
import tempfile

from PIL import Image

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..")
PAGE = os.path.join(ROOT, "docs", "sample-report", "index.html")
WIDTH, VIEW, FULL = 1280, 800, 6000
STOPS = [0, 470, 1420, 2350, 3300, 4300]   # page offsets the GIF pauses at
STEP_FRAMES, HOLD_MS, STEP_MS, SCALE = 6, 1600, 60, 0.6


def chrome():
    for name in ("google-chrome", "chromium", "chromium-browser"):
        if shutil.which(name):
            return name
    sys.exit("Chrome or Chromium is needed")


def screenshot(path, height):
    subprocess.run(
        [chrome(), "--headless=new", "--disable-gpu", "--hide-scrollbars", f"--window-size={WIDTH},{height}",
         f"--screenshot={path}", "file://" + os.path.abspath(PAGE)],
        check=True, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL,
    )


def main():
    with tempfile.TemporaryDirectory() as tmp:
        full_path = os.path.join(tmp, "full.png")
        screenshot(full_path, FULL)
        full = Image.open(full_path).convert("RGB")
    page_end = full.height - VIEW
    frames, durations = [], []

    def add(offset, duration):
        offset = max(0, min(int(offset), page_end))
        view = full.crop((0, offset, WIDTH, offset + VIEW))
        frames.append(view.resize((int(WIDTH * SCALE), int(VIEW * SCALE)), Image.LANCZOS))
        durations.append(duration)

    for i, stop in enumerate(STOPS):
        add(stop, HOLD_MS)
        if i + 1 < len(STOPS):
            nxt = STOPS[i + 1]
            for step in range(1, STEP_FRAMES):
                add(stop + (nxt - stop) * step / STEP_FRAMES, STEP_MS)
    # One palette for the whole page, so colours that appear only further down (the green bars) survive.
    sample = full.resize((WIDTH // 2, full.height // 2))
    palette = sample.quantize(colors=160, method=Image.MEDIANCUT)
    frames = [f.quantize(palette=palette, dither=Image.NONE) for f in frames]
    out = os.path.join(ROOT, "docs", "demo.gif")
    frames[0].save(out, save_all=True, append_images=frames[1:], duration=durations, loop=0, optimize=True)
    full.crop((0, 0, WIDTH, 1050)).save(os.path.join(ROOT, "docs", "report.png"), optimize=True)
    print(f"wrote docs/demo.gif ({os.path.getsize(out) // 1024} KB) and docs/report.png")


if __name__ == "__main__":
    main()
