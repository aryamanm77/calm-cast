package app.calmcast

import app.calmcast.audio.*
import app.calmcast.data.*
import java.io.File
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.*
import org.junit.Test

class DialogueTest {
    private val rows = decodeWords(File("src/main/assets/collocation/v1.json").readText())
    private val state = MutableStateFlow(Narration())
    private val voice = TestVoice()
    private var time = 100L
    private var saved: WordResume? = null
    private var pending = CompletableDeferred<Unit>()
    private val waits = mutableListOf<Long>()
    private val reader = CollocationReader(
        state, voice, CoroutineScope(Dispatchers.Unconfined + SupervisorJob()),
        { time }, {}, { saved = it }, {},
        { duration ->
            waits.add(duration)
            pending = CompletableDeferred()
            pending.await()
        }
    )

    private fun finish(expected: String, pauseMs: Long = 2000L) {
        assertEquals(expected, voice.spoken.last())
        assertEquals(expected, state.value.text)
        voice.begin()
        voice.range(expected.indices)
        assertEquals(expected.indices, state.value.highlight)
        time += 785
        voice.finish(true)
        assertEquals(expected, state.value.text)
        assertNull(state.value.highlight)
        assertEquals(pauseMs, waits.last())
    }

    private fun finishPhrase(row: Collocation) {
        val before = waits.size
        val spoken = voice.spoken.size
        assertEquals(row.phrase, voice.spoken.last())
        assertEquals(row.phrase, state.value.text)
        voice.begin()
        voice.range(row.phrase.indices)
        assertEquals(row.phrase.indices, state.value.highlight)
        time += 785
        voice.finish(true)
        assertEquals(before, waits.size)
        assertEquals(spoken + 1, voice.spoken.size)
        assertEquals(row.example, voice.spoken.last())
        assertEquals(row.example, state.value.text)
        assertNull(state.value.highlight)
    }

    private fun elapse() {
        time += waits.last()
        pending.complete(Unit)
    }

    @Test fun completeLibraryInOrder() {
        reader.configure(SpeechOptions.from(mapOf("Practice mode" to "Listening")))
        reader.play(rows)
        rows.forEachIndexed { i, row ->
            assertEquals(i, state.value.index)
            assertTrue(row.phrase.isNotBlank())
            assertTrue(row.question.isEmpty() && row.answer.isEmpty())
            assertFalse('?' in row.example || '?' in row.phrase)
            assertTrue(row.example.endsWith("."))
            assertTrue(row.phrase.split(" ").size in 1..8)
            assertTrue(row.example.split(" ").size in 1..8)
            finish(row.phrase)
            assertEquals(Phase.PhrasePause, state.value.phase)
            assertEquals(2*i+1, voice.spoken.size)
            elapse()
            finish(row.example)
            assertEquals(Phase.Responding, state.value.phase)
            assertEquals(2*i+2, voice.spoken.size)
            elapse()
        }
        assertEquals(2000, waits.size)
        assertEquals(Phase.Finished, state.value.phase)
        assertEquals(rows.flatMap { listOf(it.phrase, it.example) }, voice.spoken)
        reader.close()
    }

    @Test fun allPracticeModesContinueWithoutQuestions() {
        for (mode in PracticeMode.entries) {
            val c = Coaching(mode, cues = false, response = "5", pace = 1.1f)
            reader.configure(SpeechOptions(coach = c))
            reader.play(rows, 90)
            for (round in c.rounds) {
                assertEquals(round, state.value.round)
                assertEquals(90, state.value.index)
                if (mode != PracticeMode.Listening) assertEquals(1.1f, voice.rate, 0f)
                val ms = if (mode in listOf(PracticeMode.Listening, PracticeMode.Together)) 2000L else 5000L
                if (mode == PracticeMode.Guided || mode == PracticeMode.Continuous) {
                    finishPhrase(rows[90])
                } else {
                    finish(rows[90].phrase, ms)
                    elapse()
                }
                finish(rows[90].example, ms)
                elapse()
            }
            assertEquals(rows[91].phrase, voice.spoken.last())
            reader.pause()
        }
        reader.configure(SpeechOptions(coach = Coaching(PracticeMode.Continuous, listOf(0,2), false)))
        reader.play(rows, rows.lastIndex)
        for (round in listOf(0,2)) {
            assertEquals(round, state.value.round)
            finishPhrase(rows.last())
            finish(rows.last().example, 3000L)
            elapse()
        }
        assertEquals(rows.first().phrase, voice.spoken.last())
        assertEquals(0, state.value.round)
        reader.close()
    }

    @Test fun defaultGuidanceGivesFullMeasuredPauseAfterThePrompt() {
        reader.configure(SpeechOptions.from(emptyMap()))
        reader.play(rows)
        val rates = listOf(.75f, 1f, 1.1f)
        for (round in rates.indices) {
            assertEquals(round, state.value.round)
            assertEquals(0, state.value.index)
            assertEquals(rates[round], voice.rate, 0f)
            finishPhrase(rows[0])
            assertEquals(rates[round], voice.rate, 0f)
            voice.begin()
            time += 4000
            voice.finish(true)
            assertEquals("Your turn.", voice.spoken.last())
            assertEquals(round, waits.size)
            voice.begin()
            time += 700
            voice.finish(true)
            assertEquals(rows[0].example, state.value.text)
            assertEquals(round + 1, waits.size)
            assertEquals(6200L, waits.last())
            elapse()
        }
        val sequence = listOf(rows[0].phrase, rows[0].example, "Your turn.")
        assertEquals(sequence + sequence + sequence + rows[1].phrase, voice.spoken)
        assertEquals(rows[1].phrase, voice.spoken.last())
        assertEquals(0, state.value.round)
        reader.close()
    }

    @Test fun guidedLibraryRepeatsBothLinesAtThreeSpeeds() {
        reader.configure(SpeechOptions.from(mapOf("Spoken guidance" to "Off")))
        reader.play(rows)
        rows.forEachIndexed { index, word ->
            for (speed in listOf(.75f, 1f, 1.1f)) {
                assertEquals(index, state.value.index)
                assertEquals(speed, voice.rate, 0f)
                finishPhrase(word)
                assertEquals(speed, voice.rate, 0f)
                finish(word.example, 3000L)
                elapse()
            }
        }
        assertEquals(3000, waits.size)
        assertEquals(6000, voice.spoken.size)
        assertEquals(Phase.Finished, state.value.phase)
        reader.close()
    }

    @Test fun customAndManualTurnsSurvivePauseAndRestore() {
        val custom = Coaching(PracticeMode.Guided, listOf(1,2), false, "Custom", 10)
        reader.configure(SpeechOptions(coach = custom))
        reader.play(rows)
        finishPhrase(rows[0])
        finish(rows[0].example, 10000L)
        time += 2000
        reader.pause()
        val last = saved!!
        assertEquals(8000L, last.remaining)
        reader.restore(rows, last)
        assertEquals(8000L, waits.last())
        assertEquals(rows[0].example, state.value.text)
        elapse()
        assertEquals(2, state.value.round)
        finishPhrase(rows[0])
        finish(rows[0].example, 10000L)
        val stale = pending
        reader.configure(SpeechOptions(coach = custom.copy(response = "Manual continue")))
        stale.complete(Unit)
        assertEquals(Phase.Waiting, state.value.phase)
        assertEquals(-1L, saved!!.remaining)
        reader.restore(rows, saved!!)
        assertEquals(Phase.Waiting, state.value.phase)
        reader.proceed()
        assertEquals(1, state.value.round)
        finishPhrase(rows[1])
        voice.begin()
        voice.finish(true)
        assertEquals(Phase.Waiting, state.value.phase)
        assertTrue(state.value.example)
        reader.toggle()
        assertEquals(2, state.value.round)
        assertEquals(rows[1].phrase, voice.spoken.last())
        reader.close()
    }

    @Test fun interruptedPhraseTurnResumesWithStatement() {
        val guided = SpeechOptions(coach = Coaching(PracticeMode.Guided, cues = false))
        reader.configure(guided)
        for (legacy in listOf("qa:", "sq:")) {
            reader.restore(rows, WordResume("make-001,make-002", 1, true, 1, round = 1,
                stage = "Sentence", practice = legacy + "Guided Shadowing"))
            assertEquals(rows[1].phrase, voice.spoken.last())
        }
        for (stage in listOf(Stage.Gap, Stage.Cue)) {
            reader.restore(rows, WordResume("make-001", 0, false, 1, round = 1,
                stage = stage.name, remaining = -1, practice = "ps:Guided Shadowing"))
            assertEquals(rows[0].example, voice.spoken.last())
            assertEquals(1, state.value.round)
            assertTrue(waits.isEmpty())
        }
        reader.configure(SpeechOptions())
        reader.play(rows)
        finish(rows.first().phrase)
        val stale = pending
        reader.configure(guided)
        assertEquals(rows.first().example, voice.spoken.last())
        val count = voice.spoken.size
        stale.complete(Unit)
        assertEquals(count, voice.spoken.size)
        reader.close()
    }

    @Test fun realGuidedDelayRepeatsSamePairWithoutTouch() = runBlocking {
        val r = CollocationReader(state, voice, this, { System.nanoTime()/1000000 }, {}, {}, {})
        r.configure(SpeechOptions(coach = Coaching(PracticeMode.Guided, cues = false, response = "3")))
        r.play(rows.take(2))
        for (round in 0..2) {
            assertEquals(round, state.value.round)
            finishPhrase(rows[0])
            voice.begin()
            val start = System.nanoTime()
            voice.finish(true)
            delay(2200)
            assertEquals(2*round + 2, voice.spoken.size)
            withTimeout(4000) { while (voice.spoken.size < 2*round + 3) delay(10) }
            assertTrue(System.nanoTime()-start >= 2_990_000_000L)
        }
        val pair = listOf(rows[0].phrase, rows[0].example)
        assertEquals(pair + pair + pair + rows[1].phrase, voice.spoken)
        assertEquals(0, state.value.round)
        r.close()
    }

    @Test fun pauseInBothLinesAndGapsAndRestore() {
        reader.configure(SpeechOptions())
        reader.play(rows)
        reader.pause()
        reader.toggle()
        finish(rows.first().phrase)
        time += 750
        val stale = pending
        reader.pause()
        assertEquals(1250L, saved!!.remaining)
        stale.complete(Unit)
        assertEquals(Phase.Paused, state.value.phase)
        reader.restore(rows, saved!!)
        assertEquals(1250L, waits.last())
        elapse()
        voice.begin()
        voice.lost()
        assertTrue(saved!!.example)
        reader.restore(rows, saved!!)
        finish(rows.first().example)
        time += 1100
        reader.pause()
        reader.toggle()
        assertEquals(900L, waits.last())
        elapse()
        assertEquals(rows[1].phrase, voice.spoken.last())
        reader.restore(rows, WordResume("make-001", 0, true, 1, stage = "Sentence"))
        assertEquals(rows[0].phrase, voice.spoken.last())
        reader.close()
    }

    @Test fun skipRepeatsSpeedAndLocalSpeakerPreference() {
        reader.configure(SpeechOptions())
        voice.voices += ReaderVoice("second", "Other English", false)
        reader.play(rows)
        assertEquals("en_US", voice.chosen)
        val stale = voice.finish
        reader.skip(1)
        stale(true)
        assertTrue(waits.isEmpty())
        finish(rows[1].phrase)
        elapse()
        assertEquals("second", voice.chosen)
        reader.configure(SpeechOptions(rate = 1.25f))
        assertEquals(1.25f, voice.rate, 0f)
        assertEquals(rows[1].example, voice.spoken.last())
        reader.repeatLine(true)
        assertEquals(rows[1].example,voice.spoken.last())
        reader.repeatRound()
        finish(rows[1].phrase)
        val staleGap = pending
        reader.skip(-1)
        staleGap.complete(Unit)
        assertEquals(rows[0].phrase, voice.spoken.last())
        reader.configure(SpeechOptions(loop = "One"))
        finish(rows[0].phrase)
        elapse()
        finish(rows[0].example)
        elapse()
        assertEquals(rows[0].phrase, voice.spoken.last())
        reader.close()
    }

    @Test fun realDelaySingleLocalVoiceAndNoOverlap() = runBlocking {
        val r = CollocationReader(state, voice, this, { System.nanoTime()/1000000 }, {}, {}, {})
        r.configure(SpeechOptions())
        r.play(rows.take(2))
        voice.begin()
        delay(100)
        assertEquals(1, voice.spoken.size)
        repeat(2) { i ->
            val start = System.nanoTime()
            voice.finish(true)
            delay(1400)
            assertEquals(i+1, voice.spoken.size)
            withTimeout(4000) { while (voice.spoken.size < i+2) delay(10) }
            assertTrue(System.nanoTime()-start >= 1_990_000_000L)
            assertEquals("en_US", voice.chosen)
            voice.begin()
        }
        assertEquals(listOf(rows[0].phrase,rows[0].example,rows[1].phrase),voice.spoken)
        r.close()
    }
}
