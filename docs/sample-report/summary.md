## CTS 15_r3 on example/ivi_ref_x86_64/ivi_ref:15/AP3A.241205.015/1204:userdebug/test-keys

**Gate failed** (`--fail-on unknown`): 10 failing test(s) not in the known-failures list; 3 known failure(s) past their fix-by date; 1 module(s) did not finish

| Pass rate | Passed | Failed | Assumption failures | Ignored | Modules not finished | Flaky |
|---|---|---|---|---|---|---|
| 93.56% | 378 | 18 | 8 | 12 | 1 of 22 | 3 |

Against `example/ivi_ref_x86_64/ivi_ref:15/AP3A.241105.008/1201:userdebug/test-keys`: -3.07 pp, 13 regressions, 1 new, failing, 4 still failing, 2 fixed.

### Regressions
- `x86_64 CtsBluetoothTestCases android.bluetooth.cts.BluetoothAdapterTest#testHandlePermissionWhenDisabled`
- `x86_64 CtsCarTestCases android.car.cts.CarPropertyManagerTest#testApplyConfigAfterRelease`
- `x86_64 CtsCarTestCases android.car.cts.CarPropertyManagerTest#testApplyValueWithNull`
- `x86_64 CtsCarTestCases android.car.cts.CarPropertyManagerTest#testCreateRangeConcurrently`
- `x86_64 CtsCarTestCases android.car.cts.CarPropertyManagerTest#testQueryTimeoutConcurrently`
- `x86_64 CtsCarTestCases android.car.cts.CarPropertyManagerTest#testReleaseTimeoutTwice`
- `x86_64 CtsCarTestCases android.car.cts.CarPropertyManagerTest#testSetRangeWithNull`
- `x86_64 CtsCarTestCases android.car.cts.CarPropertyManagerTest#testUpdateDefaultInvalidArgs`
- `x86_64 CtsMediaAudioTestCases android.media.audio.cts.AudioFocusTest#testApplyTimeoutConcurrently`
- `x86_64 CtsMediaAudioTestCases android.media.audio.cts.AudioFocusTest#testCheckCallbackInvalidArgs`
- `x86_64 CtsMediaAudioTestCases android.media.audio.cts.AudioManagerTest#testApplyCallbackWithNull`
- `x86_64 CtsMediaAudioTestCases android.media.audio.cts.AudioManagerTest#testCreateRequestTwice`
- `x86_64 CtsMediaAudioTestCases android.media.audio.cts.AudioManagerTest#testVerifyAreaForAllAreas`

### Failures needing triage
- `x86_64 CtsBluetoothTestCases android.bluetooth.cts.BluetoothAdapterTest#testHandlePermissionWhenDisabled`
- `x86_64 CtsCarTestCases android.car.cts.CarPropertyManagerTest#testApplyConfigAfterRelease`
- `x86_64 CtsCarTestCases android.car.cts.CarPropertyManagerTest#testApplyValueWithNull`
- `x86_64 CtsCarTestCases android.car.cts.CarPropertyManagerTest#testCreateRangeConcurrently`
- `x86_64 CtsCarTestCases android.car.cts.CarPropertyManagerTest#testQueryTimeoutConcurrently`
- `x86_64 CtsCarTestCases android.car.cts.CarPropertyManagerTest#testRegisterCallbackWithVariableUpdateRate`
- `x86_64 CtsCarTestCases android.car.cts.CarPropertyManagerTest#testReleaseTimeoutTwice`
- `x86_64 CtsCarTestCases android.car.cts.CarPropertyManagerTest#testSetRangeWithNull`
- `x86_64 CtsCarTestCases android.car.cts.CarPropertyManagerTest#testUpdateDefaultInvalidArgs`
- `x86_64 CtsLocationFineTestCases android.location.cts.fine.LocationManagerFineTest#testReleaseOwnerForAllAreas`
- `x86_64 CtsMediaDecoderTestCases android.media.decoder.cts.DecoderTest#testHandleBoundsWhenDisabled` (known failure expired 2026-11-30)
- `x86_64 CtsMediaDecoderTestCases android.media.decoder.cts.DecoderTest#testRegisterListener` (known failure expired 2026-11-30)
- `x86_64 CtsMediaDecoderTestCases android.media.decoder.cts.DecoderTest#testUpdateDefaultInvalidArgs` (known failure expired 2026-11-30)

### Modules that did not finish
- `x86_64 CtsBluetoothTestCases`: Instrumentation run failed due to 'Process crashed.'

### Top failure causes
| Tests | Modules | Signature |
|---|---|---|
| 8 | 1 | `AssertionError: Timed out after <n> ms waiting for property <hex> (area <hex>) to change @ PropertyEventCollector.awaitChange` |
| 5 | 1 | `SecurityException: Permission Denial: setPreferredDeviceForStrategy from pid=<n>, uid=<n> requires android.permission.MODIFY_AUDIO_ROUTING @ AudioManager.setPreferredDeviceForStrategy` |
| 3 | 1 | `AssertionFailedError: decoder output mismatch at frame <n>: PSNR <n> dB is below <n> dB @ DecoderTest.compareFrames` |
| 1 | 1 | `AssertionError: expected:<gps> but was:<fused> @ LocationManagerFineTest.testReleaseOwnerForAllAreas` |
| 1 | 1 | `Test failed to run to completion. Reason: 'Instrumentation run failed due to 'Process crashed.'…'. Check device logcat for details @ BluetoothAdapterTest.testHandlePermissionWhenDisabled` |

