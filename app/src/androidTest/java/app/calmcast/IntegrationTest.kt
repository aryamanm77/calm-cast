package app.calmcast

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.calmcast.data.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.*
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class IntegrationTest {
    @Test
    fun followLinksRefreshAndRetrieveCaptions() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(app, LibraryDb::class.java).build()
        var refresh = false
        var validators = 0
        fun entry(number: Int) = """
            <item><title>Episode $number</title><guid>$number</guid>
            <enclosure url="https://example.org/$number.mp3"/>
            <podcast:transcript url="https://example.org/$number.vtt" type="text/vtt"/></item>
        """
        // Intercept before transport. No DNS or public network is involved.
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val path = chain.request().url.encodedPath
            val cached = chain.request().header("If-None-Match") == "v1"
            if (cached) validators++
            val unchanged = cached && path == "/older"
            val body = when {
                unchanged -> ""
                path.endsWith("vtt") -> "WEBVTT\n\n00:00.500 --> 00:02.000\nSpoken line"
                else -> """
                    <rss xmlns:atom="urn:atom" xmlns:podcast="urn:test">
                    <channel><title>Testing</title>
                    ${if (path == "/older") entry(1) else
                        """<atom:link rel="next" href="/older"/>""" + entry(2) + if (refresh) entry(3) else ""}
                    </channel></rss>
                """
            }
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                .code(if (unchanged) 304 else 200).message("Mock")
                .header("ETag", "v1").body(body.toResponseBody()).build()
        }.build()
        try {
            val catalog = Catalog(db, client)
            val source = Listing("Test", "Studio", "", "https://example.org/feed")
            val id = catalog.index(source)
            assertEquals(2, db.store().count(id).first())
            refresh = true
            catalog.index(source)
            assertEquals(2, validators)
            assertEquals(3, db.store().count(id).first())
            val e = db.store().browse(Filter(show = id).sql()).first().first()
            assertTrue(Captions(catalog).retrieve(e))
            assertEquals("Spoken line", db.store().before(e.id, 1200).first().line)
        } finally {
            db.close()
        }
    }
}
