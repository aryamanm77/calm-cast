# CalmCast 1.1.0 · Build 16

The Android debug build succeeded. The suite recorded 93 passes, zero failures and 1 skipped test (controllerPausesAndSeeksSavedFile). Android host tests used Robolectric on Android 11 and 16. Audio quality, lock-screen behavior and physical playback on a Galaxy M36 have not been tested.

## Guided repetition

- A test voice and controlled clock exercised all 1,000 pairs in three rounds with 6,000 speech requests and 6,000 response pauses. Each pair played at 0.75×, 1.0× and 1.10× before advancing.
- Verified that automatic timing starts after optional spoken guidance finishes. A simulated four-second line produced 6.2 seconds of silence, independent of prompt duration.
- Measured actual three-second pauses in a hands-free test with simulated speech callbacks. Verified the next utterance after the answer was the same question in the next round. Also tested the two-second plain Listening mode.
- Tested continuous looping, selected rounds, fixed and custom pauses, manual Continue, interruptions, restoring a partially elapsed ten-second interval, speed changes and skipping stale events.
- Compared the new APK with build 15. All native libraries, resources and bundled content match. Verified the signing certificate, APK alignment, archive integrity and download bytes.

APK SHA-256 `3e0f7b815c996bbef84717319b6c66a0da969a5a5985c25463c11c7bb415e3fd`
