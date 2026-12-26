package app.calmcast

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.NetworkType
import androidx.work.WorkManager
import app.calmcast.audio.*
import app.calmcast.data.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import okhttp3.*
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AutomaticTextTest {
    private val episode =
        Episode("auto", "p", "e", "Example", "Podcast", "Radio", "https://example.org/e.mp3")
    private val playback = MutableStateFlow(Now(episode, playing = true))
    private val calls = mutableListOf<Boolean>()
    private val app = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var db: LibraryDb
    private lateinit var captions: Captions
    private var requests = 0

    @Before
    fun setup() = runBlocking {
        db = Room.inMemoryDatabaseBuilder(app, LibraryDb::class.java).build()
        db.store().put(Podcast("p", "Podcast"))
        db.store().episodes(listOf(episode))
        val client =
            OkHttpClient.Builder()
                .addInterceptor { chain ->
                    requests++
                    val text =
                        if (chain.request().url.encodedPath == "/valid.vtt")
                            "WEBVTT\n\n00:00.100 --> 00:01.000\nHello"
                        else "no timestamps"
                    Response.Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .body(text.toResponseBody())
                        .build()
                }
                .build()
        captions = Captions(Catalog(db, client))
    }

    @After fun close() = db.close()

    private suspend fun checkText(e: Episode = episode, prefs: Map<String, String> = emptyMap()) {
        resolvePlaybackText(e, playback, { prefs }, captions) { wifi, time ->
            assertTrue(time > 0)
            calls.add(wifi)
        }
    }

    @Test
    fun missingTrackStartsOnceWhenPlayBegins() = runBlocking {
        playback.value = Now(episode)
        val job = launch { checkText() }
        withTimeout(10000) { playback.subscriptionCount.first { it > 0 } }
        assertTrue(calls.isEmpty())
        playback.value = Now(episode, playing = true)
        job.join()
        playback.value = Now(episode)
        playback.value = Now(episode, playing = true)
        assertEquals(listOf(false), calls)
    }

    @Test
    fun publisherAndStoredTracksSkipRecognition() = runBlocking {
        checkText(episode.copy(captions = "https://example.org/valid.vtt"))
        assertEquals("Hello", db.store().before(episode.id, 500).first().line)
        checkText(episode.copy(captions = "https://example.org/not-needed.vtt"))
        assertTrue(calls.isEmpty())
        assertEquals(1, requests)
    }

    @Test
    fun failedPublisherUsesWifiPolicy() = runBlocking {
        checkText(
            episode.copy(captions = "https://example.org/invalid.vtt"),
            mapOf("Wi-Fi only" to "On"),
        )
        assertEquals(listOf(true), calls)
        assertTrue(captions.searching.value.isEmpty())
    }

    @Test
    fun disabledAndManualModesDoNotGenerate() = runBlocking {
        checkText(prefs = mapOf("Player mode" to "Audio only"))
        checkText(prefs = mapOf("Subtitles" to "Off"))
        checkText(
            episode.copy(captions = "https://example.org/valid.vtt"),
            mapOf("Fetch transcripts" to "Manual"),
        )
        assertTrue(calls.isEmpty())
        assertEquals(0, requests)
    }

    @Test
    fun savedWhilePausedAndCancelledLookupSkipRecognition() = runBlocking {
        playback.value = Now(episode)
        val abandoned = launch { checkText() }
        withTimeout(10000) { playback.subscriptionCount.first { it > 0 } }
        abandoned.cancelAndJoin()
        val waiting = launch { checkText() }
        withTimeout(10000) { playback.subscriptionCount.first { it > 0 } }
        db.store().transcript(Transcript(episode.id, "Vosk", true))
        playback.value = Now(episode, playing = true)
        waiting.join()
        assertTrue(calls.isEmpty())
    }

    @Test
    fun uniqueWorkAndOfflineConstraints() = runBlocking {
        val wm = WorkManager.getInstance(app)
        val saved = app.audio("saved-auto")
        saved.writeBytes(byteArrayOf(1))
        try {
            for (id in listOf(episode.id, "saved-auto")) {
                repeat(2) { schedule(app, GENERATE, id, true, System.currentTimeMillis()) }
                val work =
                    withTimeout(15000) {
                        wm.getWorkInfosForUniqueWorkFlow(generationKey(id))
                            .first { it.isNotEmpty() }
                            .single()
                    }
                assertTrue(autoTag(id) in work.tags)
                assertEquals(
                    if (id == episode.id) NetworkType.UNMETERED else NetworkType.NOT_REQUIRED,
                    work.constraints.requiredNetworkType,
                )
            }
        } finally {
            saved.delete()
        }
        Unit
    }
}
