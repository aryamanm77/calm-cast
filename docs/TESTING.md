# Testing

## Reproducible commands

```sh
./gradlew testDebugUnitTest
python3 tests/schema_test.py
./gradlew assembleDebug assembleDebugAndroidTest
./gradlew connectedDebugAndroidTest
```

The final command needs an authorized ARM64 or x86-64 Android 10+ device. To run the Android tests in an Android 11 host framework, use `./gradlew -PandroidHost testDebugUnitTest`. This optional Gradle property adds Robolectric to the test classpath. Keep the normal version of the test suite for physical devices. The host framework cannot validate audio hardware, the system package installer or Android power management.

Use the following opt-in procedure for public content checks. Fetch only where permitted. The test does not require user account data.

```sh
export CALMCAST_SMOKE_DIR="$PWD/build/feed-smoke"
python3 tests/public_smoke.py "$CALMCAST_SMOKE_DIR"
./gradlew testDebugUnitTest --rerun-tasks
```

The real feed test skips without the environment variable. Real counts change over time. If a publisher changes VTT host, review the allowlist in the helper before updating it. No publisher media is checked into the project. Host test reports are written under app/build/reports/tests.

## Coverage

EngineTest exercises RSS metadata, XXE rejection, duplicate removal, new GUIDs, pagination and cycles, Archive file selection, timestamp formats, seek gaps, session fade, noise bounds, query binding, recommendation preferences, mocked HTTP and optional real-source smoke tests. DirectoryTest verifies distinct Apple directory pages without relying on offset. The Python schema check executes the generated SQL against a disk-backed database.

IntegrationTest injects deterministic HTTP responses into the actual catalogue, including linked pages, validators, 304 and a timed transcript. StorageTest checks reopening Room, FTS, a migration statement and Media3 eviction. DeviceTest exercises onboarding, accessible actions, search navigation, library, theme selection, breathing controls, subtitle space and the three-dot player menu. ModelTest checks offline extraction, locking, reuse and restoration in isolated app storage. MediaSessionTest creates a temporary silent WAV in the test app’s private storage and checks real controller playback, pause and seek. It requires a device or functioning emulator and is skipped on Robolectric. The report states which tests actually ran.

## Manual release gates

| Scenario | Evidence to collect |
|---|---|
| Stream and lock | Start real MP3, AAC and M4A episodes. Lock for ten minutes. Check notification controls, audio continuity, Bluetooth buttons, calls and disconnect pause. |
| Resume and queue | Seek, wait for a checkpoint, force-stop and relaunch. Verify position, next and previous, reorder, repeat, autoplay off, saved media playback and completion. |
| Captions | Check real timed text, a gap, changes at 0.65× and 2×, a sentence seek, manual scroll, follow recovery and playback after rotation. |
| Speech | With a saved episode in airplane mode, generate subtitles on first use. Cancel, delete the working copy and repeat. Generate a long episode, check timestamps and storage cleanup, test low space and thermal interruption. |
| Downloads | Interrupt transfer, test servers with and without Range, save, verify offline start, remove, shrink cache and validate total storage. |
| Timers and ambience | Check eight minutes of playing time across pauses and buffering, sleep while paused, gain restoration, each noise type, focus loss and opt-in mood deletion. |
| Accessibility | Review TalkBack traversal, font scaling, high contrast, 320 dp width, landscape, tablet, keyboard input, dimming and reduced motion. |
| Resilience | Test invalid XML, unsupported formats, redirect loops, removed content, airplane mode, process recreation, large libraries, partial feed refresh and clear-all privacy controls. |

Run the signed release candidate on representative devices. Record exact build, Android version, model and observed result. Never infer an unobserved device pass from host results.

## System bar regression checks

Run `./gradlew -PandroidHost testDebugUnitTest --tests 'app.calmcast.InsetTest'` for Android 11. With a JDK 21 toolchain available, add `-PmodernInsets` to also run Android 16. The host-only tests set both system bar behaviors before the activity starts. See [inset measurements](INSET_AUDIT.md).

For a device pass, repeat the following with three-button and gesture navigation. Record any display cutout, font scaling, rotation and keyboard in use.

1. Scroll Home, Explore, Library and Settings. Check the first row, final row, snackbars, mini-player and navigation tabs against both bars.
2. Drag each sheet to full expansion. Scroll to both ends. Check that the handle, title, back button where present and × stay fixed and respond to taps. In Player options, tap Episode options, then New collection.
3. Open the keyboard in New collection and in transcript search. Confirm that the input, actions and final results can be reached. Try a long list of setting choices and dismiss it by tapping outside.
4. Repeat in landscape, split screen and with large text. Check bar icon contrast in every palette, with and without a modal. Verify against a phone with a display cutout.

Run `python3 tests/library_upgrade_test.py` to check the database migrations from schema 2 to schema 4. On a phone, use Update over 1.3.1 and check saved progress, favourites, captions, downloads and collections. Keep the previous installation and its data in place during that test.

## Build 8 checks

The host graphics tests render actual widget layouts in app/build/widget-previews. Run the Android host tests with -PmodernInsets using JDK 21 for the Android 16 cases. On a phone, check fresh install and update from build 7. Allow, decline and reopen the optional notification prompt in separate runs. Follow Settings → Notifications to the app-specific Android page. Verify the three widgets with an empty library, then after playback, cold start, resize, queue transition and a settings change. Test media controls after closing the app and during a network interruption. Verify percentage updates and cancellation with a downloaded episode.


## Build 9 checks

Run `python3 tools/import_collocations.py --check` from the project root and `./gradlew -PandroidHost -PmodernInsets assembleDebug assembleDebugAndroidTest testDebugUnitTest lintDebug`. Set the optional public feed snapshot directory described above for the feed smoke tests. The [build report](../REPORT.md) separates host results from tasks requiring audio hardware. Review the [listening guide](COLLOCATION.md) for the Collocation device matrix.
