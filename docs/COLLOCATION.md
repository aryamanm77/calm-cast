# Collocation · Listening and implementation guide

See [Shadowing Practice](SHADOWING.md) for the new guided rounds, response intervals, studio and replay controls.

## Listen

Open **Collocation** in the bottom bar. Tap **Play all 1000** or choose a verb, category or saved list. Search matches phrases, statements, verbs and category names on your phone.

The default **Phrase & statement** format plays the phrase followed by its everyday statement. Guided Shadowing leaves time to repeat after each selected round. The standard player keeps both lines visible. Tap either line to replay it. A saved position from the earlier question format starts with the phrase at the same entry. Plain Listening uses two-second gaps. The player advances automatically. Pause preserves the current line or the remaining silence. Resuming a spoken line restarts that line. Use **Replay** to start the entry over. Tap the down arrow to return to browsing. Tap the mini-player to reopen the current entry. Starting podcast playback pauses speech and starting speech pauses the podcast.

- **Headphones** opens the English voices reported by Android. Installed voices come first. Choose a voice and tap **Preview voice**. Voices, accents, pitch and speed support vary by engine. Network voices require explicit selection and may send the text to the speech provider. To install voice data, open **Android voice settings** and select an English voice in the engine settings. Return to CalmCast and tap **Check voices again**.
- **Listening preferences** offers phrase-only and example-only modes, pauses, speed, pitch, repetitions, repeat one, repeat group, shuffle, quiet background sound and subtitle appearance. The ambient mixer uses the existing ambient level, capped for speech. Standard shows both lines. Focus displays the current line. List shows the full group. Audio only hides both lines.
- **Sessions & sleep** limits a session by active listening time or entries. The sleep timer uses elapsed time. A limit stops playback at an entry boundary. Both are optional.
- **Phrase options** includes favourites, bookmarks, queue and collections. Select a queued entry to play from there. Use arrows to reorder the saved queue. Editing a list changes its next playback. The current sequence remains stable. Swipe-free removal offers Undo. Recent listening can be cleared independently of resume position.

## Engineering

The editor source is `app/src/main/assets/collocation/v1.tsv`. Each entry has three tab-separated fields for its ID, phrase and statement. The importer writes the equivalent JSON and updates the audit. Before distributing this content, confirm rights with the source owner. From the project root, run the following commands to regenerate or verify the files.

```sh
python3 tools/import_collocations.py
python3 tools/import_collocations.py --check
./gradlew assembleDebug
./gradlew -PandroidHost -PmodernInsets testDebugUnitTest
./gradlew lintDebug
```

The importer uses Python 3.9+ standard libraries. The optional modern Android host suite needs JDK 21 alongside the build JDK. See [the import audit](COLLOCATION_IMPORT.md) for counts and hashes. The APK already includes both files and needs no Python runtime. The app validates all 1,000 IDs in order before seeding. Each verb has 100 entries. The database keeps the two legacy columns empty so users retain their existing saved entries and settings. Speech audio and its word ranges share a cache key that includes the text. A changed sentence gets fresh audio and timing. There is no EAT collection.

The existing Hilt listening model loads an immutable local index on first use. The Room database `collocation.db` is separate from the existing podcast schema. A transaction compares the edition, upserts changed rows with stable IDs, verifies the result and ensures the default lists exist. Membership links support favourites, bookmarks, collections and queue order. History stores one most recent timestamp per entry. Resume records keep the ordered IDs, index, phrase/example flag and repetition. Preserve IDs and add explicit Room migrations for future schema changes. DataStore keys beginning with “Words ” hold narration preferences.

The existing media service owns both ExoPlayer and the live Android speech reader. One Media3 session switches its active player between them. The speech adapter exposes transport controls with no arbitrary time seeking. Android TTS events select the active line and optional UTF-16 range. Serial checks discard stale events. Focus loss and unplug pause speech. A bounded wake lock covers speech and silent gaps. A small in-memory audio cache reuses recently spoken lines when the engine supplies compatible audio. Saved words and offline voices work without internet. There is no autoplay after restart.

## Device verification

Test on a Galaxy M36 before publishing. Check voice installation and playback offline, calls and headset disconnects, locked playback, Bluetooth remote controls and notification permission denial. Verify session stops and independent podcast resume positions across process death and restart. Test large text, TalkBack, rotation and both system navigation modes. Host tests use a controlled voice and simulated media commands. They cannot establish physical-device speech timing, installed engine quality, battery behavior or hardware routing.
