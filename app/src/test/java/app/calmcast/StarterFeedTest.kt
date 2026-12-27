package app.calmcast

import app.calmcast.data.*
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume
import org.junit.Test

class StarterFeedTest {
    @Test fun latestPlayableReleaseFromEachStarter() = runBlocking {
        val directory = System.getenv("CALMCAST_STARTER_DIR")
        Assume.assumeTrue(directory != null)
        for (listing in starters) {
            val feed = File(directory!!, listing.url.removePrefix("https://").replace('/', '_'))
            val show = Podcast(hash(listing.url), listing.name)
            var newest = 0L
            var count = 0
            feed.inputStream().buffered().use { stream ->
                RssReader().parse(stream, listing.url, show) { _, batch ->
                    count += batch.episodes.size
                    for (entry in batch.episodes) {
                        if (entry.audio.startsWith("https://")) newest = maxOf(newest,entry.published)
                    }
                }
            }
            assertTrue("No dated episodes in ${listing.name}", newest > 0)
            println("${listing.name} • $count playable episodes • latest ${java.time.Instant.ofEpochMilli(newest)}")
        }
    }
}
