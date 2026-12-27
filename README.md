# CalmCast

**Listen naturally. Learn effortlessly.**

CalmCast is a native Android podcast player for English listening. It streams directly from publishers, indexes public feeds, follows available timed text and offers optional on-device recognition. There is no login or API key. Audio, transcripts and artwork remain subject to their publishers’ terms.

## CalmCast 1.4.0 · Build 27

Swipe the podcast or shadowing mini-player left or right to dismiss Now Playing. On a full player, swipe down from the title bar. Tapping the down arrow still minimizes the player. Removing the main task from Recents or dismissing its media notification also stops playback. Android controls whether the media notification can be dismissed. Press Home for background listening. Dismissing leaves listening history and the practice checkpoint intact.

Read the [build 25 verification notes](docs/BUILD_25.md) for tested paths and device checks.

Use **Scan CalmCast Code** in Home or Explore to read a waveform with the camera or import a screenshot. Use **Share Code** in the episode, player or phrase menu to create an image or copy an app link. See [CalmCast Codes](docs/CALMCAST_CODES.md) for sharing limits, offline behavior, privacy and wire format.

CalmCast checks for new episodes on return and every 15 minutes while visible. It also schedules hourly checks while connected in the background. Android can delay them. Tap **Refresh podcasts** in Home or Settings to request a fresh copy of each feed immediately. See [Podcast sources](docs/PODCAST_SOURCES.md).

See the [visual comparison, test results and device limits](docs/VISUAL_AUDIT.md).

Phrase & statement is the default. Guided Shadowing reads the phrase and then the statement in each selected round. Repeat aloud during your turn. Select Automatic or a fixed interval under Response time. Playback advances automatically. The earlier phrase and example drills are available under Listening preferences → Read aloud.

Start with [Shadowing Practice](docs/SHADOWING.md). Choose a verb, then Play all. Tap Previous to practise the preceding collocation from the first selected round.

Open **Collocation** to go directly to Shadowing Practice and browse 1,000 phrases with short everyday statements across 10 verbs and 99 categories. Select a verb and tap **Play all**. Android reads the text aloud, with an installed English voice preferred by default. See the [listening and implementation guide](docs/COLLOCATION.md) and [dataset audit](docs/COLLOCATION_IMPORT.md).

Long-press your home screen and choose **Widgets → CalmCast**. Select Dusk player, Mint mini or Quick access. The subtitle progress bar now spans the player. On Android 13 and later, CalmCast requests optional notification access on first open if needed. You can change this through **Settings → Notifications**.

In **Settings → Appearance → App icon**, Automatic cycles through 20 designs starting with Original. Pick any design and tap Apply to keep it. Open the app once on a new installation. WorkManager checks the icon every three hours offline, including while the activity is closed. Automatic changes wait until a background check finds the screen off. A delayed change can skip a design. Android may defer work on sleeping devices or after a force stop. Launcher caching and shortcut retention depend on the phone.

The notification settings let you manage download and subtitle progress, task results and new episodes from followed shows. Open an episode from its alert without starting playback. The media card includes the current position in the practice queue. See [build 13 notes](docs/ICONS_AND_ALERTS.md).

This release keeps the player and bundled model from the restored 1.1.0 line. Version code 27 supports updates from build 26 and earlier builds signed with the same key. Room retains schema 4 for existing libraries and migrates older databases. The inset fix covers the app, all sheets and all dialogs. See the [inset audit](docs/INSET_AUDIT.md).

The 1.1.0 interface predates the CC badges, CC-first sorting and subtitle file import features. The app does not expose those later controls.

The player reserves most of a typical phone screen for synchronized text. Open **⋮ Player options** for the named controls. The English speech model is bundled in the APK. With automatic fetching enabled, play an episode to start. If no saved track or usable publisher captions are available, the player starts local generation. Open **Generate subtitles** for progress, cancellation and manual retries. A saved episode can be processed offline.

## Start here

Open this directory in Android Studio with JDK 17 and SDK 36. Use `./gradlew assembleDebug` to build and `adb install -r app/build/outputs/apk/debug/app-debug.apk` to install. The minimum Android version is 10. This build supports ARM64 and x86-64.

[Using CalmCast](docs/USER_GUIDE.md) · [Build](docs/BUILD_GUIDE.md) · [Verification report](REPORT.md) · [Known limitations](docs/LIMITATIONS.md)

## Developer reference

- [Architecture](docs/ARCHITECTURE.md) and [performance](docs/PERFORMANCE.md)
- [Podcast sources](docs/PODCAST_SOURCES.md) and [transcription](docs/TRANSCRIPTION_GUIDE.md)
- [Testing](docs/TESTING.md), [security](docs/SECURITY.md) and [privacy](docs/PRIVACY.md)
- [Release preparation](docs/RELEASE_GUIDE.md) and [third-party notices](app/src/main/assets/NOTICE.txt)

Check the report before distribution. A debug build uses a development certificate. No production credential is included.
