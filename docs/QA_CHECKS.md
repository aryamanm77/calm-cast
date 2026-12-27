# CalmCast 1.1.0 · Build 15 verification

The Android debug build succeeded. The suite recorded 89 passes, zero failures and 1 skipped test (controllerPausesAndSeeksSavedFile). Android host tests used Robolectric for Android 11 and 16. Physical device audio, voice quality, Bluetooth and screen-off operation have not been verified on a Galaxy M36.

## Content

The APK contains 1,000 unique IDs with 100 entries for each of MAKE, DO, TAKE, HAVE, GIVE, GET, PUT, SET, GO and COME. All 2,000 lines match the supplied Markdown and have at most eight words each. The 99 categories, titles, short examples, ID order and version fields match build 14. EAT is absent.

The attachment repeats the same dialogue for set-056 and set-078, so there are 999 distinct exchanges. The label “give a tip” appears twice in the existing library, once for advice and once for money. Both senses and all source IDs are intact.

## Playback

- A test voice received all 2,000 utterances in order. Tests compared the active subtitle, visible text during the pause, ranges and progression against each supplied line.
- A separate real-time test measured both pauses after simulated speech completion. Tests exercised every practice mode, voice choice, speed, looping, skipping stale callbacks, interruptions, repeating from the question, and restoring paused lines and gaps.
- The app uses Android TTS events or cached audio position for highlighting. A second installed English voice is preferred for the answer. If unavailable, the primary voice reads both lines.
- The existing Read aloud picker defaults to Question & answer. Earlier reading choices remain available. In conversation playback, two seconds after each line replace classic prompts and custom intervals. Guided pacing rotates through selected speeds across entries.

## Persistence and packaging

The Room upgrade tests used the previous database schema and 1,000 original rows. Favourites, bookmarks, a custom collection, queue, history and resume position survived. Prior sessions start at the saved entry’s question. Saved conversation sessions retain the current question, answer or remaining pause.

All packaged resources, native libraries and other assets match build 14, except the two collocation data files. Signing certificate, alignment, archive integrity, full downloads and byte-range requests passed verification.

APK SHA-256 `2e648c289c3246967e7c78627af6292f80b807b0c999f6a73ed075f2fe5b02c0`
