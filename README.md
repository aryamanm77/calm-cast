# CalmCast

**Listen naturally. Learn effortlessly.**

CalmCast is a native Android podcast player for English listening. It streams directly from publishers, indexes public feeds, follows available timed text and offers optional on-device recognition. There is no login or API key. Audio, transcripts and artwork remain subject to their publishers’ terms.

## CalmCast 1.1.0 · Build 11

Start with [Shadowing Practice](docs/SHADOWING.md). Choose a verb, then Play all. Tap Previous to practise the preceding collocation from the first selected round.

Open **Collocation** for 990 original phrases and examples in 10 verbs and 98 categories. Select a verb and tap **Play all**. Android reads the text aloud, with an installed English voice preferred by default. See the [listening and implementation guide](docs/COLLOCATION.md) and [dataset audit](docs/COLLOCATION_IMPORT.md).

Long-press your home screen and choose **Widgets → CalmCast**. Select Dusk player, Mint mini or Quick access. The subtitle progress bar now spans the player. On Android 13 and later, CalmCast requests optional notification access on first open if needed. You can change this through **Settings → Notifications**.

This build restores the 1.1.0 source, player and bundled model. The Android version code is 11 to permit installation over builds through 1.3.1. Room retains schema 4 for existing libraries and migrates older databases. The inset fix covers the app, all sheets and all dialogs. See the [inset audit](docs/INSET_AUDIT.md).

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
