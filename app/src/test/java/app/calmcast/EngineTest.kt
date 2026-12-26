package app.calmcast

import app.calmcast.audio.*
import app.calmcast.data.*
import java.io.File
import kotlin.random.Random
import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.*
import org.junit.Assert.*
import org.junit.Test

class EngineTest {
    private val url = "https://example.org/feed"
    private val seed = Podcast("series", "English")
    private val xml =
        """<rss xmlns:itunes="urn:test" xmlns:podcast="urn:podcast" xmlns:atom="urn:a"><channel>
        <title>Natural &amp; Slow</title><itunes:author>Studio</itunes:author><atom:link rel="next" href="/two"/>
        <item><title>First</title><guid>1</guid><pubDate>Wed, 02 Oct 2002 13:00:00 GMT</pubDate>
        <enclosure url="https://example.org/one.mp3" type="audio/mpeg"/>
        <podcast:transcript type="text/vtt" url="https://example.org/a.vtt"/>
        <itunes:duration>1:02:03</itunes:duration></item>
        <item><title>Repeated</title><guid>1</guid><enclosure url="https://example.org/copy"/></item>
        <item><title>Missing</title></item></channel></rss>"""

    private suspend fun parse(value: String): Pair<Page, List<Episode>> {
        val entries = mutableListOf<Episode>()
        return RssReader().parse(value.byteInputStream(), url, seed) { _, b ->
            entries += b.episodes
        } to entries
    }

    @Test
    fun rssAndMetadata() = runBlocking {
        val (page, entries) = parse(xml)
        assertEquals("Natural & Slow", page.podcast.title)
        assertEquals("Studio", page.podcast.publisher)
        assertEquals("https://example.org/two", page.next)
        assertEquals(3723000L, entries.first().duration)
        assertTrue(entries.first().published > 0)
        assertTrue(entries.first().captions.endsWith(".vtt"))
    }

    @Test
    fun deduplicationAndIncrementalRefresh() = runBlocking {
        val old = parse(xml).second
        val updated =
            parse(
                    xml.replace(
                        "</channel>",
                        "<item><title>New</title><guid>2</guid><enclosure url='https://example.org/new'/></item></channel>",
                    )
                )
                .second
        assertEquals(1, old.size)
        assertEquals(2, updated.size)
        assertEquals(old.first().id, updated.first().id)
    }

    @Test
    fun noDocumentTypes() = runBlocking {
        val doc = """<!DOCTYPE rss [<!ENTITY x SYSTEM "file:///invalid">]>""" + xml
        assertTrue(runCatching { parse(doc) }.isFailure)
    }

    @Test
    fun archiveMetadata() {
        val doc =
            json
                .parseToJsonElement(
                    """{"metadata":{"identifier":"spoken","title":"Talk"},"files":[{"name":"voice 1.mp3","length":"15.4"},{"name":"voice 1.ogg","original":"voice 1.mp3"},{"name":"voice 1.vtt"},{"private":"true","name":"hidden.mp3"}]}"""
                )
                .jsonObject
        val e = ArchiveReader.read(doc).second.episodes.single()
        assertEquals(15400L, e.duration)
        assertTrue(e.audio.contains("%20"))
        assertTrue(e.captions.endsWith(".vtt"))
    }

    @Test
    fun pagesStopAtEndAndRejectCycles() = runBlocking {
        val visited = mutableListOf<String>()
        pages("1") {
            visited.add(it)
            if (it == "3") null else (it.toInt() + 1).toString()
        }
        assertEquals(listOf("1", "2", "3"), visited)
        assertTrue(runCatching { pages("1") { it } }.isFailure)
    }

    @Test
    fun timingUsesPositionWithGaps() {
        val cues =
            TimedText.parse(
                "a",
                "WEBVTT\n\n00:00:01.000 --> 00:00:02.000\nHello\nworld\n\n00:03.000 --> 00:04.200\nNext",
            )
        assertNull(cues.at(999))
        assertEquals("Hello world", cues.at(1000)?.line)
        assertNull(cues.at(2000))
        assertEquals("Next", cues.at(3300)?.line)
        assertEquals("Hello world", cues.at(1001)?.line)
    }

    @Test
    fun srtAndJson() {
        assertEquals(
            62500L,
            TimedText.parse("a", "1\r\n00:01:02,500 --> 00:01:04,000\r\nHello").single().start,
        )
        assertEquals(
            2350L,
            TimedText.parse("a", """{"segments":[{"startTime":1,"endTime":2.35,"body":"there"}]}""")
                .single()
                .end,
        )
        assertTrue(TimedText.parse("a", "No timing").isEmpty())
    }

    @Test
    fun timerAndFade() {
        val timer = GentleTimer(480000).step(465000, true).step(90000, false)
        assertEquals(15000L, timer.remaining(900000))
        assertEquals(.5f, timer.step(7500, true).gain(0, 15000), .001f)
        assertEquals(0f, timer.step(15000, true).gain(0, 15000), .001f)
        assertEquals(200L, timer.copy(deadline = 1200).remaining(1000))
    }

    @Test
    fun boundedNoise() {
        val mixer = Noise(Random(11))
        for (s in listOf("White", "Pink", "Brown")) {
            val values = List(5000) { mixer.sample(s) }
            assertTrue(values.all { it in -1f..1f })
            assertTrue(values.distinct().size > 500)
        }
    }

    @Test
    fun sanitizationAndFiltering() {
        assertEquals("John* OR* space*", tokens("John' OR **space!"))
        val query =
            Filter(text = "we're", topic = "Science", year = "2020", duration = "Under 10 min")
                .sql()
        assertEquals(7, query.argCount)
        assertFalse(query.sql.contains("Science"))
        assertEquals("", secure("javascript:x"))
        assertEquals("", secure("https://me:p@example.org/"))
        assertEquals("https://example.org/x", secure("/x", url))
    }

    @Test
    fun recommendationSettings() {
        val e = Episode("id", "show", "x", "Title", "Garden", "Me", url, topics = "Nature")
        assertTrue(reason(e, mapOf("Topics" to "Nature"), false).contains("topics"))
        assertTrue(reason(e, emptyMap(), true).contains("follow"))
        assertFalse(
            Filter(shelf = "For you")
                .sql(mapOf("Personalization" to "Off"))
                .sql
                .contains("Subscription")
        )
    }

    @Test
    fun mockedFeedAndTranscript() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody(xml))
            server.enqueue(MockResponse().setBody("00:00.500 --> 00:02.200\nNow"))
            server.start()
            val client = OkHttpClient()
            fun load(path: String) =
                client.newCall(Request.Builder().url(server.url(path)).build()).execute().use {
                    it.body!!.string()
                }
            val e = parse(load("/feed")).second.single()
            val rows = TimedText.parse(e.id, load("/captions"))
            assertEquals("Now", rows.at(600)?.line)
            assertEquals(2, server.requestCount)
        }
    }

    @Test
    fun suppliedPublicFeedSmoke() = runBlocking {
        val root = System.getenv("CALMCAST_SMOKE_DIR")
        org.junit.Assume.assumeTrue(root != null)
        val folder = File(root!!)
        for (name in
            listOf(
                "podcasts.files.bbci.co.uk_p02pc9tn.rss",
                "feeds.megaphone.fm_darknetdiaries",
                "feeds.simplecast.com_JGE3yC0V",
            )) {
            var count = 0
            File(folder, name).inputStream().use {
                RssReader().parse(it, url, seed) { _, b ->
                    assertTrue(b.episodes.size <= 75)
                    count += b.episodes.size
                }
            }
            println("$name • $count indexed")
            assertTrue(count > 100)
        }
        val cues =
            TimedText.parse(
                "real",
                File(folder, "feeds.megaphone.fm_darknetdiaries.vtt").readText(),
            )
        println("Timed cues • ${cues.size}")
        assertTrue(cues.size > 100)
    }
}
