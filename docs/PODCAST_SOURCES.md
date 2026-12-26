# Podcast sources and coverage

The app starts with public RSS addresses for BBC Learning English, Darknet Diaries, NPR Short Wave, TED Radio Hour and LINUX Unplugged. Titles, artwork, release dates and playable entries are read from the network. Starter topic and accent hints are editorial estimates. No episode list is bundled.

Explore searches indexed metadata and cached text locally. Apple uses the iTunes Search endpoint. Because offsets can be ignored, CalmCast requests up to 200 results, removes duplicate feed URLs and shows the available matches in groups of 30. Archive uses advancedsearch.php and the metadata endpoint, treating each selected Archive item as a set of public audio files. Select a result to index its published feed or item. An HTTPS URL can be pasted directly. Searches are subject to provider throttling and regional access. Directory results may include other languages.

RSS indexing visits every item and follows linked next or archive pages. Repeated page addresses and more than 500 linked pages stop a refresh. Historical coverage depends on the publisher. A feed that exposes 20 entries cannot establish that an earlier archive does not exist. Internet Archive directory results are requested in pages of 30. The app does not crawl arbitrary publisher HTML. An Archive item is distinct from a complete podcast series.

An episode key combines feed identity with GUID, falling back to a stable portion of the enclosure URL. Duplicate GUIDs and identical enclosures are collapsed within a page. Across refreshes, Room upserts matching IDs. Different feeds can legitimately reference the same recording. Refresh retains previously indexed episodes, so withdrawn URLs may fail at playback.

WorkManager requests periodic refresh roughly every 12 hours with connectivity and exponential backoff. Startup skips recently checked feeds. Android can delay tasks. Pull current metadata with Home’s refresh action. ETag and Last-Modified validators are sent when available. No new-release notifications are sent.

## Extending discovery

Implement PodcastSource.discover in data/Sources.kt. Return normalized Listing objects and register the adapter in Catalog.providers and the Explore selector. A feed-based directory can reuse the RSS importer. For a different document type, add a bounded parser and dispatch path in Catalog.index. Provide test fixtures for pagination, missing metadata, duplicates and errors. Confirm usage terms and attribution before enabling a new provider.

## Distribution

Public access does not grant redistribution rights. Review [BBC terms](https://www.bbc.co.uk/usingthebbc/terms/), [Apple search documentation](https://developer.apple.com/library/archive/documentation/AudioVideo/Conceptual/iTuneSearchAPI/), [Internet Archive terms](https://archive.org/about/terms.php) and individual publisher policies before distribution. Use offline copies and generated captions only where permitted. The project contains no repackaged episodes.
