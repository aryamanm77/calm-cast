# CalmCast 1.1.0 · build 25

This is a debug update for Android 10 or newer on ARM64 or x86-64. Install as an update to a copy signed with the same certificate. Build 25 keeps the package name and signing certificate from build 23. The earlier preview build 24 is superseded.

## What changed

- [CalmCast Codes](CALMCAST_CODES.md) adds a waveform scanner, gallery import, PNG sharing and app links. The scanner needs camera permission only for live capture. The library still uses the existing 1,000 phrases and statements. No questions were reintroduced. Opening a code waits for Play or Start practice.
- [Podcast updates](PODCAST_SOURCES.md) check feeds when the app returns, while it remains visible, when the connection returns and via scheduled background work. Recent successful checks are reused for 15 minutes. The manual refresh asks for a fresh feed. These checks fetch episode metadata. They do not download every audio file.
- [Automatic icons](ICONS_AND_ALERTS.md) keep the same main activity independent of which of the 20 launcher entries is active. Switches wait for a background check when the display is off. The worker protects launches and visible windows and allows 30 seconds after the last window stops. Android and the launcher control timing and shortcut caching.

## Checks performed

The debug build passed Gradle assembly, APK signature verification, 16 KB ZIP alignment and archive integrity checks. The manifest contains 20 launcher entries pointing to LauncherEntry. Comparing with build 23, camera access is the only new permission. The bundled English recognition model, phrases, sentence data and remaining assets except the licensing notice matched the existing APK.

- The wire tests exercised all eight type identifiers, lengths 1–38, damaged payloads and noncanonical links. All 1,000 phrases and all category and verb anchors round-tripped.
- The desktop image checks decoded all 48 transformed JPEGs. Another 96 generated JPEGs at widths from 280 to 900 pixels decoded successfully. These tests used generated inputs, without lens, glare or autofocus effects.
- Android host checks covered gallery decoding from a content URI, three PNG exports and their compressed copies, clipboard contents, camera permission fallback, activity background and return and all eight destinations without autoplay. A separate run of the reader decoded the full share sheet screenshot and exported card to the same make-002 identifier.
- Simulated Android 11 and 16 launcher tests covered the three-hour boundary, 20 designs, fixed choices, a disabled entry, the stable launch intent and a background worker arriving during launch. Simulated time allows testing multiple rotations without waiting three hours.
- Tests using Room and HTTP fixtures covered a new episode after a connection failure, conditional checks, a stale validator, manual refresh, ordering, pagination and notification deduplication. The RSS parser found 3,156 playable entries in snapshots fetched from all five starter feeds. No audio was fetched for this check.
- SQLite checks covered upgrades, favourites, transcripts, progress, indexing and 5,000 rows. Playback regression checks covered practice modes, response intervals, replay, previous entry and service handoff in the test framework.

The combined Gradle test run passed 59 of 60 targeted checks. RenderAudit.walkthrough timed out waiting for the first-run Skip button after other tests had completed onboarding. Both RenderAudit tests passed in a fresh test process with the same app and test code. Run this first-run walkthrough separately with CALMCAST_SHOTS pointing to a writable output directory. The two desktop Java checks also passed separately.

## What still needs a phone

No Android phone was connected. Verify the actual Galaxy M36 launcher, delayed work under battery restrictions, launcher shortcut retention, reboot and three-hour rotation over elapsed time. Verify background feed updates under real network conditions. Camera recognition, torch, focus, haptic feedback, gallery saving, target-app sharing and frame rates still need device checks. See the validation steps in the linked guides.

APK SHA-256 `1c2695fda043cb5aaff85add88900942fa1cf06c49f3084d0f6c1f3bc58649a9`
