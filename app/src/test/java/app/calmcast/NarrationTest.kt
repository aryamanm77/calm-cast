package app.calmcast

import app.calmcast.audio.*
import app.calmcast.data.*
import java.io.File
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.*
import org.junit.Test

internal class TestVoice : PracticeVoice {
    var voices =
        listOf(ReaderVoice("en_US", "American", false), ReaderVoice("en_IN", "Indian", true))
    var allowed = true
    var released = false
    val spoken = java.util.Collections.synchronizedList(mutableListOf<String>())
    var chosen = ""
    var rate = 0f
    lateinit var begin: () -> Unit
    lateinit var range: (IntRange) -> Unit
    lateinit var finish: (Boolean) -> Unit
    lateinit var lost: () -> Unit

    override fun start(ready: (List<ReaderVoice>) -> Unit, interrupted: () -> Unit) {
        lost = interrupted
        ready(voices)
    }

    override fun focus() = allowed

    override fun speak(
        text: String,
        voice: String,
        speed: Float,
        pitch: Float,
        started: () -> Unit,
        range: (IntRange) -> Unit,
        finished: (Boolean) -> Unit,
    ) {
        chosen = voice
        rate = speed
        begin = started
        this.range = range
        finish = finished
        // Publish only after the simulated TTS callbacks are ready.
        spoken.add(text)
    }

    override fun stop() {}

    override fun release() {
        released = true
    }
}

class NarrationTest {
    private val dir = File("src/main/assets/collocation")
    private val rows = decodeWords(File(dir, "v1.json").readText())
    private val n = MutableStateFlow(Narration())
    private val voice = TestVoice()
    private val saved = mutableListOf<WordResume>()
    private val history = mutableListOf<Collocation>()
    private var time = 1000L
    private var own = 0
    private val reader =
        CollocationReader(
            n,
            voice,
            CoroutineScope(Dispatchers.Unconfined + SupervisorJob()),
            { time },
            { own++ },
            { saved.add(it) },
            { history.add(it) },
        )

    // Keep the existing classic-format regression suite independent of the new default.
    @org.junit.Before fun classic() = reader.configure(SpeechOptions(mode = "Both"))

    @Test
    fun fullRoundTripAndSearch() {
        val tsv = File(dir, "v1.tsv").readLines()
        var verb = ""
        var category = ""
        val original =
            tsv.mapNotNull {
                when {
                    it.startsWith("## ") -> {
                        verb = it.substring(3)
                        null
                    }
                    it.startsWith("### ") -> {
                        category = it.substring(4)
                        null
                    }
                    '\t' in it -> listOf(verb, category) + it.split('\t')
                    else -> null
                }
            }
        assertEquals(
            original,
            rows.map { listOf(it.verb, it.category, it.id, it.phrase, it.example) },
        )
        val index = WordIndex(rows)
        assertEquals(1000, index.byId.size)
        assertEquals(99, index.categories.size)
        assertEquals(List(10) { 100 }, index.verbs.values.map { it.size })
        index.verbs.forEach { (v, group) -> assertTrue(index.search(v).containsAll(group)) }
        index.categories.forEach { (c, group) -> assertTrue(index.search(c).containsAll(group)) }
        rows.forEach {
            assertTrue(it in index.search(it.phrase))
            assertTrue(it in index.search(it.example))
        }
        assertTrue(index.search("I CAN make a choice").contains(rows.first()))
    }

    @Test
    fun shortExamplesMatchSpeechAndSubtitlesForEntireLibrary() {
        val coach = Coaching(PracticeMode.Guided, listOf(0), cues = false, response = "Manual continue")
        reader.configure(SpeechOptions(mode = "Both", coach = coach, phraseGap = 0))
        reader.play(rows)
        rows.forEachIndexed { i, row ->
            assertEquals(row, n.value.item)
            assertEquals(i, n.value.index)
            assertTrue(row.example.trim().split(Regex("\\s+")).size in 1..8)
            for (line in listOf(row.phrase, row.example)) {
                assertEquals(line, voice.spoken.last())
                voice.begin()
                assertEquals(line, n.value.text)
                voice.range(line.indices)
                assertEquals(line.indices, n.value.highlight)
                voice.finish(true)
            }
            assertEquals(Phase.Waiting, n.value.phase)
            assertEquals(row.example, n.value.text)
            assertNull(n.value.highlight)
            saved.clear()
            reader.proceed()
        }
        assertEquals(2000, voice.spoken.size)
        assertEquals(Phase.Finished, n.value.phase)
        reader.close()
    }

    @Test
    fun shorterSentenceCannotReuseOldSpeechOrTiming() {
        val previous = AudioKey("You have to make a choice between the two job offers.", "English", 1f, 1f)
        val cache = ClipCache()
        val oldClip = Clip(16000, ByteArray(100), listOf(12 to 20..25))
        cache.put(previous, oldClip)
        assertSame(oldClip, cache[previous])
        assertNull(cache[previous.copy(text = rows.first().example)])
    }

    @Test
    fun defaultGapsAndCallbacks() = runBlocking {
        reader.play(rows)
        assertEquals(Phase.Preparing, n.value.phase)
        assertTrue(history.isEmpty())
        assertEquals(.85f, voice.rate, 0f)
        voice.begin()
        assertEquals(Phase.Phrase, n.value.phase)
        voice.range(0..3)
        assertEquals(0..3, n.value.highlight)
        voice.finish(true)
        assertEquals(Phase.PhrasePause, n.value.phase)
        delay(1250)
        assertEquals(1, voice.spoken.size)
        withTimeout(3000) { while (voice.spoken.size < 2) delay(10) }
        voice.begin()
        assertEquals(Phase.Example, n.value.phase)
        assertEquals(rows[0].example, n.value.text)
        voice.finish(true)
        assertEquals(Phase.SentencePause, n.value.phase)
        delay(1700)
        assertEquals(2, voice.spoken.size)
        withTimeout(3000) { while (voice.spoken.size < 3) delay(10) }
        assertEquals(listOf(rows[0].phrase, rows[0].example, rows[1].phrase), voice.spoken)
        reader.close()
        assertTrue(voice.released)
    }

    @Test
    fun staleEventsFocusAndResume() {
        reader.play(rows, 5, true)
        voice.begin()
        val stale = voice.finish
        val range = voice.range
        voice.lost()
        assertEquals(Phase.Paused, n.value.phase)
        assertTrue(saved.last().example)
        val resume = saved.last()
        reader.play(resume.resolve(rows), resume.offset, resume.example)
        assertEquals(rows[5].example, voice.spoken.last())
        reader.skip(1)
        voice.begin()
        range(0..1)
        stale(true)
        assertNull(n.value.highlight)
        assertEquals(rows[6].phrase, n.value.text)
        reader.configure(SpeechOptions(mode = "Both", rate = 1.25f, voice = "en_IN"))
        assertEquals("en_IN", voice.chosen)
        assertEquals(1.25f, voice.rate, 0f)
        repeat(20) { reader.skip(1) }
        reader.shuffle()
        assertEquals(rows[26], n.value.item)
        assertEquals(rows.toSet(), n.value.list.toSet())
        assertEquals(n.value.list, saved.last().resolve(rows))
        reader.close()
    }

    @Test
    fun unavailableNetworkVoiceAndDeniedFocus() {
        voice.voices = emptyList()
        reader.play(rows)
        assertEquals(Phase.Error, n.value.phase)
        voice.voices = listOf(ReaderVoice("en_IN", "Network", true))
        reader.toggle()
        assertEquals(Phase.Error, n.value.phase)
        assertTrue(voice.spoken.isEmpty())
        reader.configure(SpeechOptions(voice = "en_IN"))
        voice.allowed = false
        reader.toggle()
        assertEquals(Phase.Error, n.value.phase)
        assertTrue(history.isEmpty())
        reader.close()
    }

    @Test
    fun repeatAndTimers() {
        reader.configure(SpeechOptions(mode = "Both", phraseGap = 0, sentenceGap = 0, repeats = 2, limit = 1))
        reader.play(rows)
        repeat(4) {
            voice.begin()
            voice.finish(true)
        }
        assertEquals(
            listOf(rows[0].phrase, rows[0].example, rows[0].phrase, rows[0].example),
            voice.spoken,
        )
        assertEquals(Phase.Paused, n.value.phase)
        assertEquals(1, n.value.index)
        reader.configure(
            SpeechOptions(phraseGap = 0, sentenceGap = 0, mode = "Example only", loop = "Group")
        )
        reader.play(rows, rows.lastIndex)
        voice.finish(true)
        assertEquals(rows.first().example, voice.spoken.last())
        reader.sleep(5)
        time += 300001
        voice.finish(true)
        assertEquals(Phase.Paused, n.value.phase)
        assertEquals(rows[1], n.value.item)
        reader.close()
    }

    @Test
    fun sampleAndBoundedRetry() = runBlocking {
        reader.preview(rows[0])
        voice.begin()
        voice.finish(true)
        assertEquals(Phase.Paused, n.value.phase)
        assertTrue(saved.isEmpty() && history.isEmpty())
        reader.play(rows)
        voice.finish(false)
        delay(750)
        voice.finish(false)
        assertEquals(3, voice.spoken.size)
        assertEquals(Phase.Error, n.value.phase)
        reader.close()
    }
}
