#!/usr/bin/env python3
"""Writes the sample CTS results in samples/: a baseline build, a candidate build and a retry of the candidate.

The runs are invented. Module and class names are public AOSP CTS names; the builds, devices, failures and bug IDs
are made up. The generator is deterministic, so re-running it gives byte-identical files.

    python3 scripts/make_samples.py

Stories in the data, which the sample report should surface:
  * CarPropertyManagerTest: seven regressions with one root cause (a property-change timeout, different IDs),
    plus a new test failing the same way.
  * Audio routing permission failures: known, tracked as AUD-311 until 2027-01-15.
  * VP9 decoder mismatch: failing in both builds; its known-failure entry expired on 2026-11-30.
  * CtsBluetoothTestCases crashes half-way in the candidate and in the retry: tests go missing.
  * Three CtsViewTestCases focus timeouts pass on retry: flaky.
  * Two permission tests are fixed; their known-failure entry now matches nothing.
  * One location test fails in both builds and nobody has triaged it.
  * Telephony and camera tests are skipped by design on a car head unit.
"""
import os
import random
from xml.sax.saxutils import quoteattr, escape

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "samples")

BASELINE_BUILD = "example/ivi_ref_x86_64/ivi_ref:15/AP3A.241105.008/1201:userdebug/test-keys"
CANDIDATE_BUILD = "example/ivi_ref_x86_64/ivi_ref:15/AP3A.241205.015/1204:userdebug/test-keys"

# module -> {class: number of test methods}; x86 also runs for the modules marked True.
MODULES = {
    "CtsAppTestCases": ({"android.app.cts.ActivityManagerTest": 14, "android.app.cts.NotificationManagerTest": 12}, False),
    "CtsBluetoothTestCases": ({"android.bluetooth.cts.BluetoothAdapterTest": 16, "android.bluetooth.cts.BluetoothA2dpSinkTest": 8}, False),
    "CtsCameraTestCases": ({"android.hardware.camera2.cts.CameraManagerTest": 10}, False),
    "CtsCarBuiltinApiTestCases": ({"android.car.cts.builtin.os.UserManagerHelperTest": 9}, False),
    "CtsCarTestCases": ({
        "android.car.cts.CarPropertyManagerTest": 22,
        "android.car.cts.CarAudioManagerTest": 12,
        "android.car.cts.CarUxRestrictionsManagerTest": 8,
        "android.car.cts.CarPackageManagerTest": 7,
        "android.car.cts.CarInfoManagerTest": 6,
    }, False),
    "CtsDisplayTestCases": ({"android.display.cts.DisplayTest": 13}, False),
    "CtsGraphicsTestCases": ({"android.graphics.cts.BitmapTest": 18, "android.graphics.cts.CanvasTest": 15}, True),
    "CtsInputMethodTestCases": ({"android.view.inputmethod.cts.InputMethodManagerTest": 11}, False),
    "CtsLocationFineTestCases": ({"android.location.cts.fine.LocationManagerFineTest": 12}, False),
    "CtsMediaAudioTestCases": ({
        "android.media.audio.cts.AudioManagerTest": 16,
        "android.media.audio.cts.AudioFocusTest": 9,
        "android.media.audio.cts.AudioTrackTest": 14,
    }, False),
    "CtsMediaDecoderTestCases": ({"android.media.decoder.cts.DecoderTest": 18}, False),
    "CtsOsTestCases": ({"android.os.cts.BuildTest": 8, "android.os.cts.PowerManagerTest": 7}, True),
    "CtsPermissionTestCases": ({"android.permission.cts.PermissionControllerTest": 10, "android.permission.cts.NoLocationPermissionTest": 6}, False),
    "CtsSecurityTestCases": ({"android.security.cts.KernelSettingsTest": 9}, True),
    "CtsSensorTestCases": ({"android.hardware.cts.SensorTest": 11}, False),
    "CtsTelephonyTestCases": ({"android.telephony.cts.TelephonyManagerTest": 12}, False),
    "CtsViewTestCases": ({"android.view.cts.ViewTest": 20, "android.view.cts.WindowTest": 10}, False),
    "CtsWidgetTestCases": ({"android.widget.cts.TextViewTest": 16}, False),
    "CtsWifiTestCases": ({"android.net.wifi.cts.WifiManagerTest": 12}, False),
}

VERBS = ["Get", "Set", "Register", "Unregister", "Query", "Update", "Create", "Release", "Handle", "Apply", "Verify", "Check"]
NOUNS = ["Callback", "Listener", "State", "Config", "Permission", "Range", "Default", "Timeout", "Area", "Value",
         "Focus", "Request", "Session", "Flags", "Bounds", "Owner"]
SUFFIX = ["", "WithNull", "Twice", "AfterRelease", "Concurrently", "WhenDisabled", "InvalidArgs", "ForAllAreas"]


def methods(cls, count):
    rnd = random.Random(cls)
    names = []
    while len(names) < count:
        name = "test" + rnd.choice(VERBS) + rnd.choice(NOUNS) + rnd.choice(SUFFIX)
        if name not in names:
            names.append(name)
    return names


def frames(cls, method, line, extra=()):
    simple = cls.rsplit(".", 1)[1]
    lines = list(extra) + [
        f"at {cls}.{method}({simple}.java:{line})",
        "at java.lang.reflect.Method.invoke(Native Method)",
        "at org.junit.runners.model.FrameworkMethod$1.runReflectiveCall(FrameworkMethod.java:59)",
        "at org.junit.internal.runners.model.ReflectiveCallable.run(ReflectiveCallable.java:12)",
        "at org.junit.runners.ParentRunner.runLeaf(ParentRunner.java:366)",
        "at androidx.test.runner.AndroidJUnitRunner.onStart(AndroidJUnitRunner.java:444)",
        "at android.app.Instrumentation$InstrumentationThread.run(Instrumentation.java:2449)",
    ]
    return "\n\t".join(lines)


def failure(message, cls, method, line, extra=()):
    return message, f"{message}\n\t{frames(cls, method, line, extra)}"


def property_timeout(cls, method, rnd):
    prop = rnd.choice([0x11400400, 0x11400405, 0x15400500, 0x11200402, 0x11600503, 0x15200509])
    area = rnd.choice([0x1, 0x4, 0x31, 0x117])
    ms = rnd.choice([1500, 3000])
    return failure(
        f"java.lang.AssertionError: Timed out after {ms} ms waiting for property 0x{prop:08x} (area 0x{area:x}) to change",
        cls, method, rnd.randint(300, 1900),
        ["at android.car.cts.utils.PropertyEventCollector.awaitChange(PropertyEventCollector.java:118)"],
    )


def audio_permission(cls, method, rnd):
    return failure(
        "java.lang.SecurityException: Permission Denial: setPreferredDeviceForStrategy from pid="
        f"{rnd.randint(2000, 9000)}, uid={rnd.randint(10050, 10190)} requires android.permission.MODIFY_AUDIO_ROUTING",
        cls, method, rnd.randint(200, 900),
        ["at android.os.Parcel.createExceptionOrNull(Parcel.java:3069)",
         "at android.media.AudioManager.setPreferredDeviceForStrategy(AudioManager.java:2257)"],
    )


def vp9_mismatch(cls, method, rnd):
    return failure(
        f"junit.framework.AssertionFailedError: decoder output mismatch at frame {rnd.randint(20, 90)}: "
        f"PSNR {rnd.uniform(18, 26):.1f} dB is below 30.0 dB",
        cls, method, rnd.randint(400, 2400),
        ["at junit.framework.Assert.fail(Assert.java:50)",
         "at android.media.decoder.cts.DecoderTest.compareFrames(DecoderTest.java:3123)"],
    )


def focus_timeout(cls, method, rnd):
    return failure(
        f"java.lang.AssertionError: window did not gain focus within {rnd.choice([5000, 10000])} ms",
        cls, method, rnd.randint(100, 800),
        ["at com.android.compatibility.common.util.PollingCheck.waitFor(PollingCheck.java:93)",
         "at android.view.cts.util.WindowFocusHelper.awaitFocus(WindowFocusHelper.java:41)"],
    )


def location_mismatch(cls, method, rnd):
    return failure(
        "java.lang.AssertionError: expected:<gps> but was:<fused>",
        cls, method, 612,
        ["at org.junit.Assert.fail(Assert.java:89)", "at org.junit.Assert.assertEquals(Assert.java:146)"],
    )


def permission_denied(cls, method, rnd):
    return failure(
        "java.lang.AssertionError: Location access granted without ACCESS_FINE_LOCATION",
        cls, method, 233,
    )


def tests_of(module):
    classes, _ = MODULES[module]
    return [(cls, m) for cls, n in classes.items() for m in methods(cls, n)]


def plan_run(kind):
    """Returns {(module, abi): (done, reason, [(cls, method, status, failure)])} for one run."""
    rnd = random.Random(kind)
    run = {}
    for module, (classes, has_x86) in MODULES.items():
        for abi in ["x86_64"] + (["x86"] if has_x86 else []):
            tests = []
            for cls, method in tests_of(module):
                status, fail = "pass", None
                if module == "CtsTelephonyTestCases":
                    status = "IGNORED"
                elif module == "CtsCameraTestCases" and "Concurrently" not in method:
                    status = "ASSUMPTION_FAILURE"
                    fail = failure("org.junit.AssumptionViolatedException: Device has no camera with FEATURE_CAMERA_EXTERNAL", cls, method, 77)
                tests.append([cls, method, status, fail])
            run[(module, abi)] = [True, None, tests]

    def fail(module, predicate, make, abi="x86_64"):
        for test in run[(module, abi)][2]:
            cls, method = test[0], test[1]
            if predicate(cls, method):
                test[2], test[3] = "fail", make(cls, method, rnd)

    prop = "android.car.cts.CarPropertyManagerTest"
    audio_classes = ("android.media.audio.cts.AudioManagerTest", "android.media.audio.cts.AudioFocusTest")
    vp9 = methods("android.media.decoder.cts.DecoderTest", 18)[:3]
    loc = methods("android.location.cts.fine.LocationManagerFineTest", 12)[4]
    perm = methods("android.permission.cts.NoLocationPermissionTest", 6)[:2]
    prop_broken = methods(prop, 22)[3:10]
    audio_broken = methods(audio_classes[0], 16)[2:5] + methods(audio_classes[1], 9)[:2]
    view_flaky = methods("android.view.cts.WindowTest", 10)[1:4]

    fail("CtsMediaDecoderTestCases", lambda c, m: m in vp9, vp9_mismatch)
    fail("CtsLocationFineTestCases", lambda c, m: m == loc, location_mismatch)
    if kind == "baseline":
        fail("CtsPermissionTestCases", lambda c, m: m in perm, permission_denied)
        return run, BASELINE_BUILD

    # Candidate and its retry.
    car = run[("CtsCarTestCases", "x86_64")][2]
    car.insert(next(i for i, t in enumerate(car) if t[0] != prop), [prop, "testRegisterCallbackWithVariableUpdateRate", "pass", None])
    fail("CtsCarTestCases", lambda c, m: c == prop and (m in prop_broken or m == "testRegisterCallbackWithVariableUpdateRate"), property_timeout)
    fail("CtsMediaAudioTestCases", lambda c, m: m in audio_broken and c in audio_classes, audio_permission)
    bt = run[("CtsBluetoothTestCases", "x86_64")]
    bt[0], bt[1] = False, "Instrumentation run failed due to 'Process crashed.'"
    if kind == "candidate":
        fail("CtsViewTestCases", lambda c, m: c.endswith("WindowTest") and m in view_flaky, focus_timeout)
        bt[2] = bt[2][:11]
        bt[2][-1][2] = "incomplete"
        bt[2][-1][3] = failure("Test failed to run to completion. Reason: 'Instrumentation run failed due to 'Process crashed.''. Check device logcat for details",
                               bt[2][-1][0], bt[2][-1][1], 1)
        return run, CANDIDATE_BUILD

    # Retry: Tradefed re-runs only what did not pass. The focus timeouts pass now; the rest fail again.
    retried = {}
    for key, (done, reason, tests) in run.items():
        module = key[0]
        if module == "CtsViewTestCases":
            kept = [t for t in tests if t[0].endswith("WindowTest") and t[1] in view_flaky]
        elif module == "CtsBluetoothTestCases":
            kept = []
        else:
            kept = [t for t in tests if t[2] == "fail"]
        if kept or module == "CtsBluetoothTestCases":
            retried[key] = [done, reason, kept]
    return retried, CANDIDATE_BUILD


def write(kind, start):
    run, build = plan_run(kind)
    rnd = random.Random(kind + "-time")
    modules_xml = []
    passed = failed = 0
    clock = start
    for (module, abi), (done, reason, tests) in sorted(run.items()):
        runtime = sum(rnd.randint(300, 9000) for _ in tests) + rnd.randint(2000, 20000)
        clock += runtime
        mpass = sum(1 for t in tests if t[2] == "pass")
        passed += mpass
        failed += sum(1 for t in tests if t[2] == "fail")
        lines = [f'  <Module name="{module}" abi="{abi}" runtime="{runtime}" done="{str(done).lower()}" pass="{mpass}" total_tests="{len(tests)}">']
        if reason:
            lines.append(f'    <Reason message={quoteattr(reason)} error_name="INSTRUMENTATION_CRASH" error_code="520200" />')
        by_class = {}
        for t in tests:
            by_class.setdefault(t[0], []).append(t)
        for cls, members in by_class.items():
            lines.append(f'    <TestCase name="{cls}">')
            for _, method, status, fail in members:
                if fail is None:
                    lines.append(f'      <Test result="{status}" name="{method}" />')
                else:
                    message, stack = fail
                    lines.append(f'      <Test result="{status}" name="{method}">')
                    lines.append(f'        <Failure message={quoteattr(message)}>')
                    lines.append(f'          <StackTrace>{escape(stack)}</StackTrace>')
                    lines.append('        </Failure>')
                    if status == "fail":
                        lines.append(f'        <BugReport file_name="bugreport-{method}.zip" />')
                        lines.append(f'        <Logcat file_name="logcat-{method}.txt" />')
                    lines.append('      </Test>')
            lines.append('    </TestCase>')
        lines.append('  </Module>')
        modules_xml.append("\n".join(lines))
    end = clock + 60_000
    retry = kind == "candidate-retry"
    command = "cts --retry 0" if retry else "cts -m CtsAppTestCases ... (19 modules)"
    build_id = build.split("/")[3]
    header = f"""<?xml version='1.0' encoding='UTF-8' standalone='no' ?><?xml-stylesheet type="text/xsl" href="compatibility_result.xsl"?>
<Result start="{start}" end="{end}" start_display="{start}" end_display="{end}" command_line_args="{command}" devices="IVIREF0001" host_name="lab-runner-07" os_name="Linux" os_version="6.8.0" os_arch="amd64" java_vendor="Eclipse Adoptium" java_version="17.0.13" suite_name="CTS" suite_variant="CTS" suite_version="15_r3" suite_plan="cts" suite_build_number="12650638" report_version="5.0">
  <Build build_abis="x86_64,x86" build_abis_32="x86" build_abis_64="x86_64" build_board="ivi_ref" build_brand="example" build_device="ivi_ref" build_fingerprint="{build}" build_id="{build_id}" build_manufacturer="Example" build_model="IVI Reference x86_64" build_product="ivi_ref_x86_64" build_tags="test-keys" build_type="userdebug" build_version_base_os="" build_version_incremental="{build.split('/')[4].split(':')[0]}" build_version_release="15" build_version_sdk="35" build_version_security_patch="2026-11-05" />
  <Summary pass="{passed}" failed="{failed}" modules_done="{sum(1 for v in run.values() if v[0])}" modules_total="{len(run)}" />"""
    path = os.path.join(ROOT, kind, "test_result.xml")
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        f.write(header + "\n" + "\n".join(modules_xml) + "\n</Result>\n")
    print(f"wrote {os.path.relpath(path)}")


KNOWN_FAILURES = """\
# Failures the team has triaged. Format: <module glob> <test glob> [abi=] [bug=] [until=yyyy-mm-dd] [note]
# The test glob matches package.Class#method. A test glob of * also covers the module not finishing.

# Audio routing needs a privileged permission the CTS shell does not hold on this build.
CtsMediaAudioTestCases  android.media.audio.cts.Audio*Test#*  bug=AUD-311  until=2027-01-15  Waiting for the audio policy update

# VP9 hardware decoder firmware drops quality on 10-bit streams.
CtsMediaDecoderTestCases  android.media.decoder.cts.DecoderTest#*  bug=MED-207  until=2026-11-30  Vendor firmware fix promised

# Fixed in AP3A.241205: location access without permission.
CtsPermissionTestCases  android.permission.cts.NoLocationPermissionTest#*  bug=PRM-88  until=2027-02-01
"""


def main():
    write("baseline", 1_795_161_600_000)                       # 2026-11-20 08:00 UTC
    write("candidate", 1_796_284_800_000)                      # 2026-12-03 08:00 UTC
    write("candidate-retry", 1_796_284_800_000 + 7 * 3_600_000)  # the same day, 15:00 UTC
    with open(os.path.join(ROOT, "known-failures.txt"), "w", encoding="utf-8", newline="\n") as f:
        f.write(KNOWN_FAILURES)
    print("wrote samples/known-failures.txt")


if __name__ == "__main__":
    main()
