# CalmCast 1.1.0 · Build 12 visual audit

The comparison uses build 11 at commit 3245d21 as its baseline. The updated debug build uses the same application ID and signing certificate. The version code advanced from 11 to 12 for Android update ordering.

## Visual inspection

The Android host walkthrough uses Robolectric 4.16.1, API 36 native graphics and a 390 × 844 mdpi viewport. It draws the actual activity and overlay windows after Compose settles. A local episode, three caption cues, saved playback position and simulated narration states make the comparison repeatable. No live podcast art appears in this fixture. The library text is read from the bundled collocation data.

The HTML gallery pairs 20 captures across all 16 destinations. The PNG archive includes raw visible Compose semantics bounds, additional states and contrast measurements. Each match counts one rectangle at identical coordinates, including repeated bounds. This metric cannot establish visual equivalence by itself. The host omits a physical handset’s system chrome. Long lists are sampled within the viewport.

| View | Before | After | Matching rectangles | Review |
|---|---:|---:|---:|---|
| Home | 61 | 67 | 59 | Featured episode and navigation. The conditional feed retry row at the bottom was visible only in the baseline capture. |
| Podcast player | 32 | 35 | 32 | Subtitle hierarchy, transport icons, timeline and timestamps. |
| Player options | 74 | 78 | 74 | Pinned header and handle, modal fill and action glyphs. |
| Transcript | 31 | 36 | 31 | Current cue, search focus, timestamps and follow state. |
| Collocation | 69 | 76 | 69 | Shadowing button, listening card and verb grid. |
| Shadowing Practice | 81 | 89 | 81 | Guided sequence setup, verb counts and primary action. |
| Practice options | 125 | 134 | 125 | Round selection, response time and studio preferences. |
| Listen again | 39 | 52 | 39 | Speech emphasis, phrase emphasis and enabled controls. |
| Your turn | 41 | 54 | 41 | Full example and a visual response cue. |
| Explore | 71 | 77 | 71 | Search, provider selection, category chips and podcast listings. |
| Sort & filter | 156 | 163 | 156 | Modal tone, multi-row choices and year field. |
| Podcast details | 67 | 75 | 67 | Cover, follow state and episode browsing. |
| Library | 52 | 57 | 52 | Action icons, collection headings and disclosure marks. |
| Downloads | 36 | 42 | 36 | Empty shelf and back navigation. |
| On-device subtitles | 53 | 60 | 53 | Subtitle availability, model storage and mini-player. |
| Settings | 54 | 59 | 54 | Section grouping and control hierarchy. |
| Appearance | 57 | 63 | 57 | Settings values, switches and navigation. |
| Private check-ins | 36 | 42 | 36 | Empty history and title hierarchy. |
| Breathing | 12 | 12 | 12 | Breath indicator and action treatment. |
| Welcome | 53 | 53 | 53 | Brand, primary action, selection chips and type. |

Of 1,200 visible rectangles in the original screen captures, 1,198 recur at identical coordinates, counting duplicates. Nineteen of the twenty pairs include every original rectangle. The two missing rectangles on Home belong to the partially visible “Some feeds couldn’t refresh” retry row and its text. That conditional row was present in the original and in an earlier build 12 run, but absent during the final capture. The retry condition and action are unchanged. No shared Home items moved. Additional unmerged nodes coincide with icon crossfade layers. Rectangle comparisons do not establish semantic identity. Visual inspection and navigation tests complement the measurements. The title widths that changed in the first comparison were restored before packaging.

The implementation retains the navigation declarations, screen sequence, fixed dimensions, insets, scroll containers and section order. The three XML widget trees have identical layout attributes. An automated comparison checked the order of row, column, grid, sheet and dialog declarations and view-model and navigation calls in each original composable source file. The player retains 33 dp accessibility bounds for the skip label inside the 38 dp painted ring and the original 50 dp hit area. A transparent icon draw became a semantic spacer. Artwork and transport sizing moved into shared rendering components.

## Design system

* **Finish.kt** sets the dark surfaces, selection colours, foreground contrast, shape scale, Android text roles and numerical styles. The app uses the native system font and existing font sizes and line heights. Existing scale, high contrast, OLED and dynamic colour preferences remain available.
* **Symbols.kt** contains native vector paths from Google Material Symbols Rounded at 24 optical size and weight 420. The app uses the same family across the five tabs, discovery, learning, playback and settings. The widget vectors derive from the same paths. The logo, splash and widget mark share a six-stroke design.
* **Artwork.kt** uses Coil’s existing cache and size constraints. A 12 × 12 sample of decoded artwork on a background dispatcher supplies a low-saturation tint, with a 48-entry colour cache. Missing artwork falls back to initials. High contrast and OLED bypass sampling. On media surfaces a cached brush fades into the canvas. No live blur runs.
* **Motion** uses native ripples and Material controls, 85 ms press feedback, 125 ms icon fades, 170 ms tone changes, 230 ms route fades and 240 ms image and studio changes. Custom motion observes the existing reduced-motion preference. System animation scale controls Compose animations. Standard Android components retain their own transitions.
* **Reading** preserves text, cue windows, user alignment and spacing. Real word ranges receive a tonal underline. Sentence-only timing still uses sentence emphasis. The response state keeps the example readable. The studio light now reacts to active playback instead of looping.
* **Additional surfaces** include empty shelves, search focus, check-ins, voice options, error and loading text, progress indicators, timer and mixer controls, offline actions, privacy confirmations and snackbars. These inherit common foreground, field, control, modal and surface tokens. The existing status and navigation bar policy, keyboard insets and sheet anchors remain in place. System-managed notification layouts and keyboards retain platform styling.

## Contrast and accessibility

The Android colour test evaluated all seven built-in palettes with high contrast both off and on. The minimum measured text ratio was 5.92∶1 across primary text, secondary text, accent and error against five tonal surfaces. The minimum primary button ratio was 9.20∶1. Selected container text passed 4.5∶1. These checks cover opaque tokens. Artwork, studio imagery, dynamic device palettes and disabled controls need separate device checks. The additional captures include 1.3× text and high contrast. Controls retain their original actions and labels. The compact and landscape host tests check sheet scrolling, status bar clearance, gesture and three-button insets, dialogs and close buttons on API 30 and 36.

## Build and regression

* Gradle assembled the debug app and instrumentation APK. The host and JVM suite completed with **72 passes, one skipped device-only MediaSession test and zero failures**. The Android instrumentation package was built for later device testing.
* Android build tools verified APK signature, ZIP integrity and 16 KB alignment. APK SHA-256 is `32c4e8f7559073261b5969512beda27f5fb4611ba347ba69769502cd361eaeaa`.
* A byte comparison with build 11 verified the manifest, model, original TSV and JSON, app entry points, all audio and data sources, widget logic and Room schemas. The import audit reproduced 990 distinct entries in 98 categories and all original examples across ten verbs. The packaged speech model passed the host audio sample.
* SQLite checks exercised 5,000 rows, full-text search, persistence, cascades and upgrades from 2 to 3 and 3 to 4. Host tests cover feed updates, linked transcripts, timed text, playback controls, settings, optional rounds, response intervals, previous-entry replay, queues, resume state and favourites.
* The metadata smoke test retrieved three publisher feeds. The app indexed 355 BBC items, 185 Megaphone items and 1,000 Simplecast items. The timed-text parser loaded 888 cues from a publisher VTT. These downloads tested metadata and subtitle access. The player screenshots use a local test episode. End-to-end playback on the phone remains a separate device check.

## Performance and limits

The previous APK was 106,733,743 bytes and the updated APK is 106,810,059 bytes. No new runtime libraries were added. Performance work removes the decorative home canvas paths and continuous studio animation, caches artwork colours and reuses vector paths. Package size and static cost are the measurable comparisons here.

No handset was connected and the cloud host lacks KVM acceleration. Device frame times, 60/90/120 Hz smoothness, GPU overdraw, jank, startup, heap, TalkBack traversal, live audio streaming, lock-screen and Bluetooth playback, physical update installation and speaker quality on the Galaxy M36 remain unverified. Screenshots cover representative states, not every item, font, artwork source or error permutation. Android supplies the software keyboard, media and notification surfaces. The player state exposes no buffered position, so the seek track renders real elapsed and remaining progress only. No changes were made to the player service to collect additional data.

## Reproduction

With the SDK and toolchains described in the project build guide, run `./gradlew -PandroidHost -PmodernInsets assembleDebug assembleDebugAndroidTest testDebugUnitTest`. Use a Java 21 test worker. Set `CALMCAST_SHOTS` to an existing empty directory to export captures and `CALMCAST_SMOKE_DIR` to the feed fixture directory populated by `python3 tests/public_smoke.py <directory>`. The source archive includes the walkthrough, test XML and APK evidence.
