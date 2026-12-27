# CalmCast 1.1.0 · Build 23

[Automatic icon changes](docs/ICONS_AND_ALERTS.md) · [Shadowing Practice](docs/SHADOWING.md) · [Library verification](docs/COLLOCATION_IMPORT.md)

Automatic rotation checks every three hours. Opening the app keeps the current launcher entry active. A background check switches icons when the screen is off. Android can delay the change.

The debug APK passed signature and alignment checks. The signing certificate matches build 22. The APK retains the same permissions and 1,000 phrase and statement entries. Eight targeted checks passed, including simulated launcher tests on Android 11 and 16. Physical Galaxy M36 testing remains pending.

APK SHA-256 `c930729df63b295eb1ab82087ded6c6f7d3da66909b30954ec96ddcb0ffc079b`

The sections and evidence below cover earlier builds.

# CalmCast 1.1.0 · Build 18

[Automatic icon changes](docs/ICONS_AND_ALERTS.md) · [Verification](docs/ICON_ROTATION_CHECKS.md)

Earlier versions follow.

# CalmCast 1.1.0 · Build 17

[Guided conversation verification](docs/PAIR_CHECKS.md) · [Practice controls](docs/SHADOWING.md)

The sections below describe earlier builds.

# CalmCast 1.1.0 · Build 16

[Guided Q&A verification](docs/REPEAT_CHECKS.md) · [Practice controls](docs/SHADOWING.md)

The following sections describe previous builds.

# CalmCast 1.1.0 · Build 15

[Question and answer verification](docs/QA_CHECKS.md) · [Import audit](docs/COLLOCATION_IMPORT.md) · [Practice controls](docs/SHADOWING.md)

The following sections document earlier builds.

# CalmCast 1.1.0 · Build 14

[Short sentence import audit](docs/COLLOCATION_IMPORT.md) · [Using the library](docs/COLLOCATION.md)

The offline library now contains 100 entries for each of ten verbs. All 990 prior IDs are preserved. The only additions are make-091 through make-100. Install over build 13 to keep saved data. The sections below document previous builds.

# CalmCast 1.1.0 · Build 13

See [launcher icons and notifications](docs/ICONS_AND_ALERTS.md) for the changes in this build.

# CalmCast 1.1.0 · Build 12

Open the [visual audit and regression results](docs/VISUAL_AUDIT.md) for build 12. The following implementation notes describe the build 11 baseline.

# CalmCast implementation and verification

**Build 1.1.0 (11) · app.calmcast · Android 10+ · ARM64 and x86-64**

The deliverable is a native Android Studio project and a debug-signed APK. It has not passed the full production acceptance checklist. No production signing key was created.

## Layout update

The Collocation screen now begins with a full-width Shadowing Practice button with a minimum height of 96 dp. Library and Settings group related choices. Shared rows, headings, search controls and player actions use wider spacing with adaptive margins on compact screens. The 360 dp host layout checks the width and height of the button.

## Guided Shadowing

Open **Collocation → Shadowing Practice**. The existing library and original examples in this debug APK were compared byte for byte with build 9, including both the JSON and original TSV. The signature matches build 9. The schema 1 to 2 SQLite migration preserved the original order, row, example selection and repetition in a saved list. See [practice controls and timing](docs/SHADOWING.md).

## Collocation

Open the Collocation tab and start a verb, a category or the complete library. The source contains 990 entries in 98 categories and 10 verbs. The original order and source text survived all 990 round trips. The asset inside the signed APK was byte-compared with the source project. See [the import audit](docs/COLLOCATION_IMPORT.md) and [the implementation guide](docs/COLLOCATION.md).

The debug app and instrumentation APK assembled. The earlier build 9 Android lint run reported **0 errors and 83 warnings**. The [historical lint report](docs/evidence/lint.txt) covers that earlier version. Lint was not rerun on build 11. The SQLite schema smoke check also passed with 5,000 rows. The Vosk speech sample checks the pre-existing podcast recognizer. Collocation uses Android speech synthesis independently.

## Home screen and permissions

The app provides three native RemoteViews widgets with immutable action intents and explicit destinations. The large widget follows skip preferences, updates on playback changes and samples progress in five-second intervals. The player and model page show a full-width, 18 dp progress bar with a cancel action. Android 13 and later can request POST_NOTIFICATIONS once when the activity first resumes. The notification settings link remains available after a denial.

## Automatic subtitle generation

Playback checks saved and publisher captions before scheduling local English recognition. The player shows job progress and a cancel action. The on-device page remains available for manual generation, progress and model storage. See the [transcription guide](docs/TRANSCRIPTION_GUIDE.md). The APK uses the same signing certificate as build 6.

## System bar fix

This build uses the original 1.1.0 application and its bundled English model. The newer version code allows an in-place update from 1.3.1 with the same signing key. The exported Room schema matches 1.3.1 byte for byte. The SQL migration checks preserved example favourites, captions and playback progress from schema 2 through schema 4. The feed updater retains the extra link fields from the newer schema.

The [inset fix](docs/INSET_AUDIT.md) applies to all 13 destinations including the on-device subtitle screen. All three sheets use the shared pinned header and all four dialog types share the same window protection.

## Original changes in 1.1.0

The player has a compact header, an independently scrollable subtitle area and a separate panel for additional controls. [Player options](docs/USER_GUIDE.md) lists the new locations. Explore filters open in a sheet. Home links to extra listening shelves. The Vosk Small US English model is packaged with the app and prepares itself on first use. No model download is needed.

## Implemented

| Area | Included behavior |
|---|---|
| Native foundation | Kotlin, Compose Material 3, Hilt, Navigation, Room with FTS4, DataStore, WorkManager, Retrofit, OkHttp, Kotlin Serialization, Coil and Media3. System splash, adaptive icon, edge-to-edge layout and seven palettes. |
| Discovery and archives | Starter RSS catalogue, Apple and Internet Archive search, direct HTTPS feeds, linked archive traversal, stable IDs, transactional index updates, search and filters, conditional refresh, followed shows and local ranking. |
| Listening | ExoPlayer in MediaSessionService, speech audio focus, stream caching, explicit downloads, resume checkpoints, adjustable speed, queue, repeat, configurable skips, chapters, mini-player, Standard, Focus and Audio only views. |
| Reading | Publisher VTT, SRT and timed JSON, position-based sentence selection, optional timed-word emphasis, searchable text, follow controls, bookmark and seek. Optional local English recognition using Vosk through Android MediaCodec. |
| Comfort and privacy | Session and sleep timers, fade, white, pink and brown noise, standalone foreground ambience, guided breathing, optional vibration, local check-ins, history controls, JSON export and full reset. |
| Delivery | Gradle wrapper, debug and unsigned release configurations, R8 rules, Android App Bundle configuration, Room schema, host and Android test sources, installation and release instructions. |

## Verified on the build host

- Built using JDK 17, Android Gradle Plugin 8.11.1, Kotlin 2.2.21, Gradle 8.13, compile and target SDK 36. The package installer minimum is API 29. Gradle resolved the bundleRelease task graph in a dry run. No release bundle was built or signed.
- Android build-tools verified the APK v2 signature. The signing certificate matches the 1.1.0 and 1.3.1 debug APKs. ZIP integrity passed. All eight shared objects have 16 KB ELF LOAD alignment. The APK passed zipalign with 16 KB native page alignment. See [package evidence](docs/evidence/apk-checks.txt).
- The public feed smoke test parsed 355 BBC 6 Minute English episodes, 185 Darknet Diaries episodes and 1,000 a16z Show episodes, plus 888 publisher WebVTT cues. These were snapshots from the test run. The content is not bundled.
- Independent host HTTP probes received MP3 headers from NPR and Darknet Diaries. The Archive search returned 30 new identifiers on the second page and a public metadata document with 11 files. Apple search repeated the first 30 results when passed an offset. A bounded search returned 99 distinct feed URLs, with 30 additional shows in the second local slice. The app uses local slicing for Apple. These probes do not establish real-time playback or host availability in a particular region.
- SQLite reopened a database built from the Room export and verified FTS triggers, deep pagination, favourites and position persistence with 5,000 records. See [performance notes](docs/PERFORMANCE.md).
- The model archive was extracted from the signed APK and matched its pinned SHA-256 checksum. Linux Vosk loaded the extracted model and returned 21 timed words for one short synthetic English speech sample in 4,000-sample chunks. No accuracy estimate follows from that check. Android JNI, thermal and decoder behavior require separate verification.

## Test results and installation status

70 tests passed and the device-only test was skipped. The expanded Gradle run used Robolectric with Android 11 and Android 16 and a JDK 21 test worker on the Linux host. The Android instrumentation APK compiled separately. Results are also available in the [JUnit XML](docs/evidence/android-host-tests.xml).

| Test group | Result |
|---|---|
| Engine and directory | 14 passed, including real RSS and VTT parsing, pagination, incremental GUID handling, mocked transport, validation, ranking, noise bounds and session fade logic |
| Room and cache | 2 passed, including database reopening, FTS, migration SQL and LRU eviction |
| HTTP integration | 1 passed with mocked pages, conditional request, refresh and transcript retrieval through the actual repository |
| English model | 1 passed for automatic offline preparation, reuse, deletion protection and restoration. |
| Compose UI | 2 passed across onboarding, search, Library, settings, theme selection, breathing, subtitle space, labelled player controls and menu navigation. The tests declare the media service unavailable because Robolectric does not provide the real bound session. |
| Automatic subtitles | 6 passed for playback activation, saved and publisher text, missing or malformed tracks, manual mode, cancellation, unique work and network constraints. |
| Widgets | 4 passed for the three native layouts, shortcut destinations, empty state, transport bounds and saved skip values. |
| Subtitle progress | 2 passed for full width, 18 dp height, accessibility range and the 18% state. |
| Permissions | 3 passed covering Android 11 and 16, first launch, relaunch and previously granted access. |
| Window insets | 12 passed with two navigation modes, compact portrait and landscape, Android 11 and Android 16. |
| Collocation data and narration | 6 JVM tests passed for all source fields, indexed search, default pauses, callback order using a test voice, voice failures, retry, focus interruption, replay, resume, shuffle, repeats and session limits. |
| Shadowing engine | 5 JVM tests passed covering previous-entry replay, optional rounds, solo modes, automatic and manual responses, timing, pause and restoration, continuous sessions, skipping and cache limits. |
| Shadowing settings | 2 Android host tests passed for a previous phrase, optional rounds and manual continuation settings. |
| Collocation interface | 4 Android host tests passed for verb and category navigation, search, player text, visibility controls, preferences, bookmark, queue and favourite actions. |
| Collocation Room and media adapter | 4 Android host tests passed for seeding twice, membership, remove and restore, queue ordering, collection deletion, history, resume, metadata and media commands. |
| Listening service | 2 Android host tests passed using a simulated English voice, direct service creation, handoff, pause and shutdown. In the first run the API 30 shadow omitted the app’s signature permission. The final test checks the manifest and models Android’s install-time grant. |
| MediaSession playback | 1 skipped on the host. The real controller test requires Android media-service binding. |

**Installation remains unverified.** No physical phone or hardware virtualization was available. The earlier software-only Android emulator could not install version 1.0.0. Its log is retained as historical evidence only. Version 1.1.0 needs installation, upgrade, playback and on-device transcription checks on a real device or hardware-accelerated emulator.

## Collocation limitations

Android provides the voices and callback timing. Live TTS restarts a paused line. The service temporarily caches up to 4 MiB of speech in RAM. Correct hardware playback of cached audio remains unverified. There is no arbitrary time seeking. Only explicitly selected network voices can require internet access. The host tests do not confirm physical voice timing, audio output, Bluetooth routes, notification interaction, screen-lock survival, performance on a Galaxy M36, real process death, rotation while speaking, or hardware-level audio focus. The test suite checks stored resume data and simulated transport behavior. Manual verification remains open for those device behaviors and for TalkBack, undo interaction and long listening sessions.

## Outstanding device verification

Use the [test matrix](docs/TESTING.md) to check real streaming, audio quality, seek and speed alignment with publisher media, physical controls, lock-screen and notification continuity, calls, route changes, process death and restore, offline downloads and interruption recovery, Android local generation, long-session fade, audio mixing and battery use. Review all themes with TalkBack and large text and profile the Galaxy M36 or equivalent. A green host run cannot replace these checks.

## Release requirements

Review the [known limitations](docs/LIMITATIONS.md) and [release guide](docs/RELEASE_GUIDE.md). Key restrictions include provider-dependent archives, no HTML crawling, a single local recognition model, estimated classifications, unmetered-network semantics, no new-episode alerts and no restore from JSON. Before distribution, verify the minified release and bundle on devices, update dependencies as appropriate, complete security, licensing, accessibility, content rights and privacy review, and use an owner-controlled upload key and Play internal testing. No signed release or store publication is included.
