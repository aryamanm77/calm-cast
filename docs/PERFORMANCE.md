# Performance and measurement

## Bounded work

RSS is read sequentially. Results are committed in groups of 75. The parser holds GUID and enclosure sets for the current page, so memory consumption still grows with unique entries on a single page. Two feed imports can run concurrently. The Archive metadata response is a bounded JSON document. Episode lists fetch 40 rows at a time. Full-text indexing uses FTS4. The Home view requests small shelves. Followed shows, progress and some library ID lists are observed as whole lists, which is a future optimization for very large libraries.

The current cue window uses indexed lookups and reuses the window between cue boundaries. The full reader pages 150 lines at a time. Publisher transcripts are bounded, but the text parser still materializes a document before inserting it. Generated captions are written in short groups. The audio decoder passes 4,000 mono samples at a time to Vosk. The 41.2 MB bundled archive is unpacked only for recognition or a manual offline preparation request. The working copy uses another 71 MB. Ordinary playback does not load it.

The streaming LRU defaults to 256 MB. The selected limit is read when connecting to the playback service in a new app process. Saved files, image cache and speech assets use separate storage. Wi-Fi preload reads up to the first MiB of the next queued item when available. The player reports state approximately every 200 ms during playback. The mixer writes 1,024 mono samples per block and releases the AudioTrack after fading to silence.

## Host measurements

One run of `python3 tests/schema_test.py` using SQLite 3.53.1 and the Room schema inserted 5,000 synthetic episode records in 2,016 ms. An FTS prefix lookup, year filter, ordering and 40-row page at offset 4,960 took 35.5 ms. The test reopened the database and verified favourites, playback state and FTS maintenance. A separate JVM run parsed three real RSS files plus one VTT file in 6.519 seconds on the first run and 2.132 seconds in the final host suite. These are single runs on the shared Linux build host under load. They do not establish frame rate, latency, memory, recognition throughput or battery life on a phone.

## Device measurement plan

Use a profileable release variant on a 6 GB ARM64 handset. Measure cold and warm start, first playable audio, heap, native allocation, garbage collections, scroll frame timing and network bytes. Use Perfetto, Android Studio Profiler and Android Macrobenchmark with 10,000 episodes, an hour-long transcript and a queue change during playback. Run at least five iterations after warm-up. Repeat on cellular, Wi-Fi and airplane mode. Record thermal status, battery drain and transcription real-time factor. Collect a trace for jank, notification and focus failures before tuning buffers or database queries.
