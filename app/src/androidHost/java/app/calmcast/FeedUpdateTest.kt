package app.calmcast

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.calmcast.data.*
import java.io.IOException
import java.util.concurrent.ConcurrentLinkedQueue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class FeedUpdateTest {
    @Test fun autoRefreshAndManualRecovery() = runBlocking(Dispatchers.IO) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, LibraryDb::class.java).build()
        val dao = db.store()
        val requests = ConcurrentLinkedQueue<Request>()
        val saved = Listing("English", "Test", "", "https://example.org/english")
        var release = 1
        var offline = false
        var stale = false
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            requests.add(request)
            val custom = request.url.toString() == saved.url
            if (custom && offline) throw IOException("offline")
            val version = if (custom) release else 1
            val previous = request.header("If-None-Match")
            val unchanged = previous != null && (previous == "v$version" || stale)
            val body = if (unchanged) "" else """
                <rss><channel><title>English</title>
                  <item><title>Episode $version</title><guid>$version</guid>
                  <pubDate>2026-01-0${version}T12:00:00Z</pubDate>
                  <enclosure url="https://example.org/$version.mp3" type="audio/mpeg"/></item>
                </channel></rss>
            """
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
                .code(if (unchanged) 304 else 200).message("Test")
                .header("ETag","v$version").body(body.toResponseBody()).build()
        }.build()
        val catalog = Catalog(db, client)
        suspend fun expire() {
            val state = requireNotNull(dao.state(saved.url))
            dao.sync(state.copy(checked = System.currentTimeMillis() - FEED_INTERVAL_MS - 500))
        }
        try {
            val id = catalog.index(saved)
            dao.subscribe(Subscription(id))
            assertTrue(catalog.refresh())
            assertEquals(starters.size + 1, requests.size)
            requests.clear()
            val before = dao.latestFollowed()
            assertEquals("Episode 1",before.single().title)
            assertTrue(catalog.refresh())
            assertTrue(requests.isEmpty())
            release = 2
            expire()
            offline = true
            assertFalse(catalog.refresh())
            assertEquals(before,dao.latestFollowed())
            offline = false
            assertTrue(catalog.refresh())
            val after = dao.latestFollowed()
            assertEquals("Episode 2",newReleases(before,after).single().title)
            assertEquals("Episode 2", dao.browse(Filter(show=id).sql()).first().first().title)
            assertEquals(2,requests.size)
            assertTrue(requests.all { it.header("If-None-Match") == "v1" })
            release = 3
            stale = true
            expire()
            assertTrue(catalog.refresh())
            assertEquals(after, dao.latestFollowed())
            requests.clear()
            assertTrue(catalog.refresh(force = true))
            assertTrue(requests.all { it.header("Cache-Control") == "no-cache" && it.header("If-None-Match")==null })
            assertEquals("Episode 3",dao.latestFollowed().single().title)
            assertEquals(3,dao.count(id).first())
            assertTrue(feedDue(System.currentTimeMillis()+3600000L, System.currentTimeMillis()))
            assertFalse(feedDue(10L, FEED_INTERVAL_MS+9L))
            assertTrue(feedDue(10L, FEED_INTERVAL_MS+10L))
        } finally {
            db.close()
        }
    }
}
