# Podcast sources and coverage

The app starts with public RSS addresses for BBC Learning English, Darknet Diaries, NPR Short Wave, TED Radio Hour and LINUX Unplugged. Titles, artwork, release dates and playable entries are read from the network. Starter topic and accent hints are editorial estimates. No episode list is bundled.

Explore searches indexed metadata and cached text locally. Apple uses the iTunes Search endpoint. Because offsets can be ignored, CalmCast requests up to 200 results, removes duplicate feed URLs and shows the available matches in groups of 30. Archive uses advancedsearch.php and the metadata endpoint, treating each selected Archive item as a set of public audio files. Select a result to index its published feed or item. An HTTPS URL can be pasted directly. Searches are subject to provider throttling and regional access. Directory results may include other languages.

RSS indexing visits every item and follows linked next or archive pages. Repeated page addresses and more than 500 linked pages stop a refresh. Historical coverage depends on the publisher. A feed that exposes 20 entries cannot establish that an earlier archive does not exist. Internet Archive directory results are requested in pages of 30. The app does not crawl arbitrary publisher HTML. An Archive item is distinct from a complete podcast series.

An episode key combines feed identity with GUID, falling back to a stable portion of the enclosure URL. Duplicate GUIDs and identical enclosures are collapsed within a page. Across refreshes, Room upserts matching IDs. Different feeds can legitimately reference the same recording. Refresh retains previously indexed episodes, so withdrawn URLs may fail at playback.

CalmCast checks its starter feeds and indexed podcasts on entry, on return to the foreground, when connectivity returns and every 15 minutes while visible. Successful checks are reused for 15 minutes per feed. Automatic checks ask caches to revalidate with available ETag and Last-Modified headers. Home and Settings offer an immediate full refresh that bypasses those validators. Feed refresh updates metadata without downloading audio.

WorkManager requests an hourly background check on connected networks, with backoff on failures. Android may delay it. Followed feeds get priority and can trigger a notification for a newly published episode when notifications are allowed. The first import does not send alerts. The app does not automatically subscribe to new shows.

## Extending discovery

Implement PodcastSource.discover in data/Sources.kt. Return normalized Listing objects and register the adapter in Catalog.providers and the Explore selector. A feed-based directory can reuse the RSS importer. For a different document type, add a bounded parser and dispatch path in Catalog.index. Provide test fixtures for pagination, missing metadata, duplicates and errors. Confirm usage terms and attribution before enabling a new provider.

## Distribution

Public access does not grant redistribution rights. Review [BBC terms](https://www.bbc.co.uk/usingthebbc/terms/), [Apple search documentation](https://developer.apple.com/library/archive/documentation/AudioVideo/Conceptual/iTuneSearchAPI/), [Internet Archive terms](https://archive.org/about/terms.php) and individual publisher policies before distribution. Use offline copies and generated captions only where permitted. The project contains no repackaged episodes.

## Verifying refresh

Run `./gradlew -PandroidHost testDebugUnitTest --tests app.calmcast.FeedUpdateTest --tests app.calmcast.IntegrationTest`. These tests use Room and controlled HTTP responses. They cover a new release, a connection failure, stale validators, ordered results, pagination and caption retrieval.

To check the current starter feeds, save each public RSS response in a test directory using the HTTPS address without the scheme and with slashes replaced by underscores. Set `CALMCAST_STARTER_DIR` to that directory and run `./gradlew testDebugUnitTest --tests app.calmcast.StarterFeedTest`. The test reads local snapshots only. It checks for playable audio URLs and dates without downloading any audio.

For device testing, follow a show with a known next release. Check the new entry in Recently added and the show page after the publisher updates its feed. Repeat after an offline interval and after locking the phone for a background check. Compare Settings → Refresh podcasts with the publisher date, and check notification permission if you expect an alert.
