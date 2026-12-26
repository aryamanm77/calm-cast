# Architecture

A single Gradle application module keeps Hilt, Room, Compose and Media3 integration straightforward. Packages isolate rendering, storage, network and service lifetimes. The package root is `app/src/main/java/app/calmcast`.

- **CalmCast.kt** configures Hilt singletons, the image loader, on-demand WorkManager configuration, periodic refresh and the DataStore preference map.
- **MainActivity.kt** hosts a lifecycle-scoped ListeningModel. It connects a MediaController, owns UI commands and observes settings. Screens read Room flows, model state and the active session using lifecycle-aware collection.
- **data/** contains Room entities and Store, the Catalog repository, RSS and Archive parsers, directory adapters, typed search filters, recommendation SQL and timed-text handling. Feed pages are processed in transactions of up to 75 episodes. Playback progress is separate from publisher metadata so refresh does not erase personal records.
- **audio/** owns the player, mixer and worker. ListeningService owns ExoPlayer, audio focus and MediaSession. The activity binds a MediaController for lifetime and uses a process-local Sound facade for in-app commands. A separate process would require custom session commands. Other controllers receive the standard Media3 player interface.
- **ui/** contains Compose screens, four main destinations and deeper routes for the player, transcripts, shelves and settings. Material typography and system scaling are shared across themes.

## Storage

Room schema version 2 is exported under `app/schemas`. The 1→2 migration creates the Feedback table. Version 1 was a development baseline, never a shipped release. No destructive migration fallback is configured. FTS4 external-content tables index episodes and transcript segments with Room-managed triggers. Query values use bound arguments. All sort expressions come from code. The list window is normally 40 episodes. Transcript reading uses windows of 150 lines and indexed lookups around the current playback position.

DataStore is for small preferences and the current media identifier. Downloads and the extracted speech model use filesDir. BundledEnglish verifies and unpacks the packaged asset when needed. A mutex prevents deletion during recognition. The LRU streaming cache and temporary recognition audio use cacheDir. Speech drafts are written incrementally, then copied into the completed transcript in a transaction.

## Audio

ExoPlayer reads local files or a progressive HTTPS data source backed by SimpleCache. Media3 handles speech audio focus and noisy-route changes. Position is saved on pauses and transitions and about every five seconds while playing. The service chooses the smaller remaining time of an elapsed-time sleep deadline and active-play session. It reduces both gains near the end, pauses and returns the player gain to the selected level. Noise samples are generated into a mono AudioTrack with smoothed gain. Selection and seeking never rewrite the publisher’s audio.
