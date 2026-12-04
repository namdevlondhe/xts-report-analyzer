# xts-report-analyzer

[![CI](https://github.com/namdevlondhe/xts-report-analyzer/actions/workflows/ci.yml/badge.svg)](https://github.com/namdevlondhe/xts-report-analyzer/actions/workflows/ci.yml)
![Kotlin](https://img.shields.io/badge/Kotlin-2.0.21-7F52FF?logo=kotlin&logoColor=white)
![JDK](https://img.shields.io/badge/JDK-17-orange)
[![License: MIT](https://img.shields.io/badge/License-MIT-blue.svg)](LICENSE)

**`xts-report` turns CTS, VTS, GTS and other Compatibility Test Suite results into a triage dashboard, then gates CI on the outcome.**

Tradefed's own result page lists failures one by one. During a certification push, the questions are different:
*What broke since the last build? Which of these 200 failures share one cause? Which are already tracked, and
which tracking deadlines have passed? Did a module crash and quietly hide its tests?* This CLI answers those from
the `test_result.xml` files Tradefed already writes.

![The sample report scrolling from the summary through root causes and modules to failing tests](docs/demo.gif)

The [sample report](docs/sample-report/index.html) ([summary.md](docs/sample-report/summary.md),
[junit.xml](docs/sample-report/junit.xml)) is generated from the invented runs in [`samples/`](samples).
Download `index.html` to view it, because GitHub shows HTML as source.

## What it does

| | |
|---|---|
| **Merges shards and retries** | Pass any number of results for one build. They are applied in the order they started, so a retry's outcome wins. A test that failed and then passed is reported as **flaky**, not silently green. |
| **Groups failures by root cause** | A failure's signature is its exception, its message with numbers, hex IDs, UUIDs, paths and quoted values masked, and the first stack frame outside JUnit, Truth, the AndroidX runner, reflection and binder plumbing. Eight property-timeout failures with eight different property IDs become one row. |
| **Diffs against a baseline** | Each test is marked as a regression, a new failing test, still failing, or fixed. It also lists modules that finished in the baseline but not now, and tests that have no result any more, with the likely reason. |
| **Tracks known failures with deadlines** | A plain-text list of triaged failures, each with a bug ID and a fix-by date. An entry past its date counts as a failure again. Entries that match nothing are listed so the file doesn't rot. |
| **Gates CI** | `--fail-on unknown` (the default), `regressions`, `any` or `never`. Exit status 0 means the gate passed, 1 means it failed, 2 means an input couldn't be read. |
| **Writes three outputs** | `index.html` is one self-contained page with sortable, filterable tables and dark mode. `summary.md` is for a PR comment or `$GITHUB_STEP_SUMMARY`. `junit.xml` is for Jenkins, GitLab and the like, with known failures written as skipped. |
| **Handles real result files** | It streams the XML with StAX, so result files of hundreds of MB work. Logcat and bugreport elements are skipped, and each stack trace is cut at 8,000 characters. DTDs and external entities are disabled. It reads `test_result.xml` files, results zips, or a whole `android-cts/results` directory. |

## Architecture

```mermaid
flowchart LR
    subgraph Inputs
        X["test_result.xml<br/>results zip / directory"]
        B["baseline results"]
        K["known-failures.txt"]
    end
    subgraph parse
        L[ResultLocator] --> R["ResultReader<br/>StAX, streaming"]
    end
    subgraph analysis
        S["Snapshot<br/>merge shards + retries, flaky"]
        C["FailureClusters<br/>FailureSignature"]
        D[RunDiff]
        T["Triage<br/>known / expired / unknown"]
        A[Analysis + GatePolicy]
    end
    subgraph report
        H[HtmlReport]
        M[MarkdownReport]
        J[JUnitReport]
    end
    X --> L
    B --> L
    R --> S
    S --> C & D & T
    K --> T
    C & D & T --> A
    A --> H & M & J
    A --> E{{"exit 0 / 1"}}
```

`model`, `parse` and `analysis` are plain Kotlin with no I/O beyond reading the inputs, so every rule is unit-tested.
The only runtime dependency is [Clikt](https://ajalt.github.io/clikt/) for the command line.

## Run it

Requirements: JDK 17.

```bash
./gradlew installDist
build/install/xts-report/bin/xts-report samples/candidate samples/candidate-retry \
    --baseline samples/baseline \
    --known-failures samples/known-failures.txt \
    --today 2026-12-04 \
    --out build/report
```

```text
xts-report 0.1.0: CTS 15_r3 on example/ivi_ref_x86_64/ivi_ref:15/AP3A.241205.015/1204:userdebug/test-keys
  Inputs        2 result file(s), 22 module runs, 416 tests
  Pass rate     93.56% (378 of 404 executed)
  Failing       18: 10 unknown, 5 known, 3 expired
  Not finished  1 module run(s)
  Flaky         3
  Root causes   5
  vs baseline   13 regressions, 1 new, failing, 4 still failing, 2 fixed
Report: build/report/index.html
FAILED (--fail-on unknown): 10 failing test(s) not in the known-failures list; 3 known failure(s) past their fix-by date; 1 module(s) did not finish
```

With your own results, point it at a session directory, a results zip, or the whole results folder:

```bash
xts-report android-cts/results/2026.12.03_08.00.00 android-cts/results/2026.12.03_15.00.00.zip \
    --baseline last-release/test_result.xml --known-failures known-failures.txt --out cts-report
```

### Known-failures file

```text
# <module glob>  <test glob: package.Class#method>  [abi=]  [bug=]  [until=yyyy-mm-dd]  [note]
CtsMediaAudioTestCases    android.media.audio.cts.Audio*Test#*      bug=AUD-311  until=2027-01-15  Waiting for the audio policy update
CtsMediaDecoderTestCases  android.media.decoder.cts.DecoderTest#*   bug=MED-207  until=2026-11-30  Vendor firmware fix promised
CtsBluetoothTestCases     *   abi=x86   bug=BT-12   A test glob of * also covers the module not finishing
```

### In GitHub Actions

```yaml
- run: |
    xts-report results/ --baseline baseline/ --known-failures known-failures.txt --out cts-report
- if: always()
  run: cat cts-report/summary.md >> "$GITHUB_STEP_SUMMARY"
```

## Tests

```bash
./gradlew detekt test
```

There are 36 JUnit tests:

- **Parser:** every status spelling, unfinished modules with their reason, stack truncation, rejection of non-result files and malformed XML, and no external-entity resolution.
- **Locator:** files, directories and zips.
- **Merging:** retry precedence, flaky detection, order by start time rather than by argument order, and warnings about mixed builds.
- **Signatures:** masking and noise-frame skipping.
- **Known failures:** globs, ABI matching, expiry and unused entries.
- **Diff and gate:** all four gate policies.
- **Reports:** the JUnit XML is well formed, and hostile messages are escaped in the HTML.
- **CLI:** exit codes.

`SampleReportTest` renders the samples again and compares the result with `docs/sample-report`. After changing any output, run
`./gradlew sampleReport`.

The sample results are made by `python3 scripts/make_samples.py`, which is deterministic; CI checks that they
regenerate byte for byte. They use public AOSP CTS module and class names, but the builds, devices, failures and bug
IDs are invented. The GIF and screenshot come from `python3 scripts/make_demo_gif.py`, which runs headless Chrome on the
sample report.

## License

[MIT](LICENSE) © 2026 Namdev Londhe
