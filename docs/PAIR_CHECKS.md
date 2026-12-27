# CalmCast 1.1.0 · Build 17

The Android debug build succeeded. The suite recorded 94 passes, zero failures and 1 skipped test (controllerPausesAndSeeksSavedFile). Android host tests used Robolectric on Android 11 and 16. Audio quality, lock-screen behavior and physical playback on a Galaxy M36 have not been tested.

## Guided conversation playback

- A simulated voice exercised all 1,000 pairs in three rounds with 6,000 spoken lines and 3,000 turns. Each question was followed immediately by its answer, at 0.75×, 1.0× and 1.10×, before moving to the next pair.
- The prompt test checked the exact question, answer and “Your turn” sequence three times. The answer stayed visible. A four-second answer on the test clock gave 6.2 seconds of silence after the prompt.
- A real-time test measured three separate three-second delays with simulated speech callbacks. The next question began automatically after the third pause.
- Tested resuming question pauses saved by build 16, manual Continue, restoring a partially elapsed ten-second interval, selected rounds, skips, speed changes, continuous looping and plain Listening.
- Compared the new APK with build 16. All bundled conversations, native libraries, resources and assets match. Verified signing certificate, APK alignment, archive integrity and download bytes.

APK SHA-256 `82b3ea229baa904d52aa232f0ad7f73ff67916302392b2852c954c4db7b43fc7`
