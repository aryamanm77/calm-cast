package app.calmcast.audio

import app.calmcast.data.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

enum class Phase {
    Coaching,
    Responding,
    Waiting,
    Idle,
    Preparing,
    Phrase,
    PhrasePause,
    Example,
    SentencePause,
    Repeating,
    Paused,
    Error,
    Finished,
}

data class Narration(
    val list: List<Collocation> = emptyList(),
    val index: Int = 0,
    val example: Boolean = false,
    val cycle: Int = 1,
    val phase: Phase = Phase.Idle,
    val highlight: IntRange? = null,
    val problem: String? = null,
    val voices: List<ReaderVoice> = emptyList(),
    val checking: Boolean = false,
    val round: Int = 1,
    val stage: Stage = Stage.Phrase,
    val training: PracticeMode = PracticeMode.Listening,
    val speed: Float = .85f,
    val sleepUntil: Long = 0L,
) {
    val item
        get() = list.getOrNull(index)

    val active
        get() =
            phase in
                setOf(
                    Phase.Preparing,
                    Phase.Coaching,
                    Phase.Responding,
                    Phase.Phrase,
                    Phase.Example,
                    Phase.PhrasePause,
                    Phase.SentencePause,
                    Phase.Repeating,
                )

    val text
        get() = if (example) item?.example else item?.phrase
}

data class SpeechOptions(
    val voice: String = "",
    val rate: Float = .85f,
    val pitch: Float = 1f,
    val phraseGap: Long = 1500,
    val sentenceGap: Long = 2000,
    val mode: String = "Both",
    val repeats: Int = 1,
    val loop: String = "Off",
    val minutes: Int = 0,
    val limit: Int = 0,
    val coach: Coaching = Coaching(),
) {
    companion object {
        fun from(p: Map<String, String>): SpeechOptions {
            fun value(key: String) = p["Words " + key]
            return SpeechOptions(
                value("Voice").orEmpty(),
                value("Speed")?.toFloatOrNull() ?: .85f,
                value("Pitch")?.toFloatOrNull() ?: 1f,
                value("Phrase pause")?.toFloatOrNull()?.let { (it * 1000).toLong() } ?: 1500L,
                value("Example pause")?.toFloatOrNull()?.let { (it * 1000).toLong() } ?: 2000L,
                value("Read") ?: "Both",
                when (val n = value("Repetitions")) {
                    "Unlimited" -> 0
                    else -> n?.toIntOrNull() ?: 1
                },
                value("Repeat") ?: "Off",
                value("Minutes")?.toIntOrNull() ?: 0,
                value("Entries")?.toIntOrNull() ?: 0,
                Coaching.from(p),
            )
        }
    }
}

interface CollocationPlaybackController {
    fun prepare(force: Boolean = false)

    fun play(rows: List<Collocation>, index: Int = 0, example: Boolean = false, cycle: Int = 1)

    fun restore(rows: List<Collocation>, saved: WordResume)

    fun repeatLine(example: Boolean)

    fun previousPractice()

    fun repeatRound()

    fun skipRound()

    fun proceed()

    fun toggle()

    fun pause()

    fun skip(delta: Int)

    fun sleep(minutes: Int)

    fun preview(word: Collocation)

    fun shuffle()

    fun close()
}

internal class CollocationReader(
    private val state: MutableStateFlow<Narration>,
    private val voice: PracticeVoice,
    private val scope: CoroutineScope,
    private val clock: () -> Long,
    private val own: () -> Unit,
    private val save: (WordResume) -> Unit,
    private val heard: (Collocation) -> Unit,
) : CollocationPlaybackController {
    private var n: Narration
        get() = state.value
        set(value) {
            state.value = value
        }

    private var options = SpeechOptions()
    private var serial = 0L
    private var initSerial = 0L
    private var wait: Job? = null
    private var setup: Job? = null
    private var timer: Job? = null
    private var elapsed = 0L
    private var since = 0L
    private var count = 0
    private var lastHeard: String? = null
    private var closed = false
    private var sample = false
    private val coach
        get() = options.coach

    private var remaining = 0L
    private var deadline = 0L
    private var sampleState: Narration? = null

    private fun resetRound(round: Int = coach.rounds.first()) {
        remaining = 0
        deadline = 0
        n =
            n.copy(
                round = round,
                stage = coach.first(round),
                training = coach.mode,
                example = coach.content(round) == Stage.Sentence,
                highlight = null,
            )
    }

    private fun go(stage: Stage) {
        n =
            n.copy(
                stage = stage,
                example =
                    when (stage) {
                        Stage.Phrase -> false
                        Stage.Sentence -> true
                        else -> n.example
                    },
                highlight = null,
            )
        line()
    }

    private fun silence(stage: Stage, millis: Long) {
        remaining = millis
        deadline = if (millis > 0) clock() + millis else 0
        val manual = millis < 0
        if (manual) {
            elapsed += clock() - since
            voice.stop()
        }
        n =
            n.copy(
                stage = stage,
                phase =
                    when {
                        manual -> Phase.Waiting
                        stage == Stage.Gap -> Phase.PhrasePause
                        else -> Phase.Responding
                    },
                highlight = null,
            )
        checkpoint()
        if (!manual)
            wait =
                scope.launch {
                    delay(millis)
                    proceed()
                }
    }

    override fun proceed() {
        if (n.stage !in listOf(Stage.Response, Stage.Gap)) return
        if (!n.active) {
            since = clock()
            n = n.copy(phase = Phase.Preparing)
            own()
        }
        invalidate()
        remaining = 0
        deadline = 0
        if (n.stage == Stage.Gap || (coach.mode == PracticeMode.Echo && !n.example))
            go(Stage.Sentence)
        else nextRound()
    }

    private fun nextRound() {
        val rounds = coach.rounds
        val expired =
            (options.minutes > 0 && elapsed + clock() - since >= options.minutes * 60000L) ||
                (n.sleepUntil > 0L && clock() >= n.sleepUntil)
        val next = if (expired) null else rounds.getOrNull(rounds.indexOf(n.round) + 1)
        if (next != null) {
            resetRound(next)
            line()
        } else advance()
    }

    override fun skipRound() {
        if (n.item == null) return
        pause()
        since = clock()
        n = n.copy(phase = Phase.Preparing)
        own()
        nextRound()
    }

    override fun previousPractice() {
        if (n.index > 0) play(n.list, n.index - 1)
    }

    override fun repeatRound() {
        if (n.item == null) return
        pause()
        resetRound(n.round)
        resume()
    }

    override fun repeatLine(example: Boolean) {
        if (n.item == null) return
        pause()
        deadline = 0
        remaining = 0
        n =
            n.copy(
                stage = if (example) Stage.Sentence else Stage.Phrase,
                example = example,
                phase = Phase.Paused,
            )
        resume()
    }

    override fun restore(rows: List<Collocation>, saved: WordResume) {
        if (saved.offset !in rows.indices) return
        if (saved.practice != coach.mode.title || !coach.enabled || saved.round !in coach.rounds) {
            play(rows, saved.offset, saved.example, saved.cycle)
            return
        }
        pause()
        resetSession()
        remaining = saved.remaining
        deadline = 0
        n =
            n.copy(
                list = rows,
                index = saved.offset,
                example = saved.example,
                cycle = saved.cycle,
                round = saved.round,
                stage = Stage.entries.find { it.name == saved.stage } ?: coach.first(saved.round),
                training = coach.mode,
                phase = Phase.Paused,
            )
        resume()
    }

    override fun preview(word: Collocation) {
        pause()
        if (n.item == null) n = n.copy(list = listOf(word), phase = Phase.Paused)
        sampleState = n
        sample = true
        resume()
    }

    fun configure(value: SpeechOptions) {
        val old = options
        options = value
        if (old.coach != value.coach && n.item != null && !sample) {
            val active = n.active
            val restart = old.coach.mode != coach.mode || n.round !in coach.rounds
            if (
                restart ||
                    old.coach.pace != coach.pace ||
                    n.stage == Stage.Response ||
                    n.stage == Stage.Cue
            ) {
                pause()
                if (restart) resetRound()
                else if (n.stage == Stage.Response || n.stage == Stage.Cue)
                    n = n.copy(stage = if (n.example) Stage.Sentence else Stage.Phrase)
                n = n.copy(phase = Phase.Paused)
                if (active) resume()
                return
            }
        }
        if (old.minutes != value.minutes || old.limit != value.limit) resetSession()
        if (
            n.active &&
                !n.checking &&
                (old.voice != value.voice ||
                    old.rate != value.rate ||
                    old.pitch != value.pitch ||
                    old.mode != value.mode)
        ) {
            invalidate()
            voice.stop()
            line()
        }
    }

    private fun resetSession() {
        elapsed = 0
        since = clock()
        count = 0
    }

    private fun invalidate() {
        serial++
        wait?.cancel()
        wait = null
    }

    private fun checkpoint() {
        if (!sample && n.item != null)
            save(
                WordResume(
                    n.list.joinToString(",") { it.id },
                    n.index,
                    n.example,
                    n.cycle,
                    round = n.round,
                    stage = n.stage.name,
                    remaining = remaining,
                    practice = n.training.title,
                )
            )
    }

    override fun prepare(force: Boolean) {
        if (closed || (!force && (n.checking || n.voices.isNotEmpty()))) return
        if (force) pause()
        setup?.cancel()
        val id = ++initSerial
        n = n.copy(checking = true, voices = emptyList(), problem = null)
        fun ready(voices: List<ReaderVoice>) {
            if (id != initSerial || closed) return
            initSerial++
            setup?.cancel()
            n = n.copy(voices = voices, checking = false)
            if (voices.isEmpty())
                fail(
                    "No English voice is ready. Install an English voice in Android settings, then retry."
                )
            else if (n.active) line()
        }
        setup =
            scope.launch {
                delay(12000)
                ready(emptyList())
            }
        voice.start(::ready, ::pause)
    }

    override fun play(rows: List<Collocation>, index: Int, example: Boolean, cycle: Int) {
        if (index !in rows.indices || closed) return
        pause()
        resetSession()
        lastHeard = null
        n =
            n.copy(
                list = rows,
                index = index,
                example = example,
                cycle = cycle,
                phase = Phase.Paused,
            )
        resetRound()
        if (!coach.enabled) n = n.copy(example = example)
        resume()
    }

    private fun resume() {
        if (n.item == null || closed) return
        if (n.phase == Phase.Finished) {
            n = n.copy(index = 0, cycle = 1, example = false)
            resetSession()
            resetRound()
        }
        since = clock()
        n = n.copy(phase = Phase.Preparing, problem = null, highlight = null)
        own()
        if (n.voices.isEmpty()) prepare() else line()
    }

    private fun line(attempt: Int = 0) {
        if (!n.active || closed) return
        if (n.voices.isEmpty()) {
            prepare()
            return
        }
        val chosen =
            if (options.voice.isEmpty()) n.voices.firstOrNull { !it.network }
            else n.voices.find { it.id == options.voice }
        if (chosen == null) {
            fail("Choose an available English voice or install one for offline listening.")
            return
        }
        if (!voice.focus()) {
            fail("Audio is busy. Tap play to try again.")
            return
        }
        val guided = coach.enabled && !sample
        if (guided && n.stage in listOf(Stage.Gap, Stage.Response)) {
            silence(n.stage, remaining)
            return
        }
        val cue = guided && n.stage in listOf(Stage.Intro, Stage.Cue)
        val example =
            if (guided) n.example
            else
                when (options.mode) {
                    "Phrase only" -> false
                    "Example only" -> true
                    else -> n.example
                }
        val speed =
            when {
                cue -> .95f
                guided -> coach.speed(n.round)
                else -> options.rate
            }
        n = n.copy(phase = Phase.Preparing, example = example, highlight = null, speed = speed)
        val text =
            if (cue) {
                if (n.stage == Stage.Intro) coach.introduction(n.round) else "Your turn."
            } else n.text ?: return
        var startedAt: Long? = null
        val id = ++serial
        checkpoint()
        fun finish(ok: Boolean) {
            if (id != serial || closed) return
            invalidate()
            if (!ok) {
                voice.stop()
                if (attempt == 0)
                    wait =
                        scope.launch {
                            delay(450)
                            line(1)
                        }
                else fail("This voice couldn’t read the text. Try another voice or speech speed.")
                return
            }
            if (sample) {
                pause()
                return
            }
            if (guided) {
                when (n.stage) {
                    Stage.Intro -> go(coach.content(n.round))
                    Stage.Cue -> silence(Stage.Response, remaining)
                    Stage.Phrase,
                    Stage.Sentence -> {
                        if (
                            !example &&
                                coach.mode != PracticeMode.Phrase &&
                                coach.mode != PracticeMode.Echo
                        )
                            silence(Stage.Gap, options.phraseGap)
                        else if (coach.mode == PracticeMode.Together)
                            silence(Stage.Response, options.sentenceGap)
                        else {
                            remaining = coach.interval(startedAt?.let { clock() - it } ?: 0)
                            if (coach.cues) go(Stage.Cue) else silence(Stage.Response, remaining)
                        }
                    }
                    else -> Unit
                }
                return
            }
            val gap = if (example) options.sentenceGap else options.phraseGap
            n =
                n.copy(
                    phase = if (example) Phase.SentencePause else Phase.PhrasePause,
                    highlight = null,
                )
            wait =
                scope.launch {
                    delay(gap)
                    if (!example && options.mode == "Both") {
                        n = n.copy(example = true)
                        line()
                    } else advance()
                }
        }
        wait =
            scope.launch {
                delay(90000)
                finish(false)
            }
        voice.speak(
            text,
            chosen.id,
            speed,
            options.pitch,
            {
                if (id == serial) {
                    startedAt = clock()
                    n =
                        n.copy(
                            phase =
                                if (cue) Phase.Coaching
                                else if (example) Phase.Example else Phase.Phrase
                        )
                    val item = n.item!!
                    if (!sample && !cue && lastHeard != item.id) {
                        heard(item)
                        lastHeard = item.id
                    }
                }
            },
            { r ->
                if (
                    id == serial &&
                        n.phase in listOf(Phase.Phrase, Phase.Example) &&
                        !r.isEmpty() &&
                        r.first >= 0 &&
                        r.last < text.length &&
                        !text[r.first].isLowSurrogate() &&
                        !text[r.last].isHighSurrogate()
                )
                    n = n.copy(highlight = r)
            },
            ::finish,
        )
    }

    private fun advance() {
        val repeat = options.loop == "One" || options.repeats == 0 || n.cycle < options.repeats
        val next = if (repeat) n.index else n.index + 1
        val end =
            next >= n.list.size && options.loop != "Group" && coach.mode != PracticeMode.Continuous
        if (!repeat) count++
        val timed =
            (options.minutes > 0 && elapsed + clock() - since >= options.minutes * 60000L) ||
                (options.limit > 0 && count >= options.limit) ||
                (n.sleepUntil != 0L && clock() >= n.sleepUntil)
        n =
            n.copy(
                index = if (end) n.index else next % n.list.size,
                example = false,
                cycle = if (repeat) n.cycle + 1 else 1,
            )
        resetRound()
        if (end || timed) {
            sleep(0)
            pause()
            resetSession()
            if (end) {
                n = n.copy(phase = Phase.Finished)
                save(WordResume(n.list.joinToString(",") { it.id }, 0, false, 1))
            }
            return
        }
        if (repeat) n = n.copy(phase = Phase.Repeating)
        line()
    }

    override fun toggle() {
        if (n.phase == Phase.Waiting) proceed() else if (n.active) pause() else resume()
    }

    override fun pause() {
        invalidate()
        if (n.active) {
            if (deadline > 0) {
                remaining = (deadline - clock()).coerceAtLeast(0)
                deadline = 0
            }
            elapsed += clock() - since
            n = n.copy(phase = Phase.Paused, highlight = null)
            checkpoint()
        }
        sampleState?.let { n = it }
        sampleState = null
        sample = false
        voice.stop()
    }

    private fun fail(message: String) {
        pause()
        n = n.copy(phase = Phase.Error, problem = message, highlight = null)
    }

    override fun skip(delta: Int) {
        if (n.item == null) return
        val next = (n.index + delta).coerceIn(0, n.list.lastIndex)
        val active = n.active
        pause()
        n = n.copy(index = next, example = false, cycle = 1, phase = Phase.Paused, problem = null)
        resetRound()
        checkpoint()
        if (active) resume()
    }

    override fun shuffle() {
        if (n.item == null) return
        n =
            n.copy(
                list = listOf(n.item!!) + n.list.filterNot { it.id == n.item!!.id }.shuffled(),
                index = 0,
            )
        checkpoint()
    }

    override fun sleep(minutes: Int) {
        timer?.cancel()
        n = n.copy(sleepUntil = if (minutes > 0) clock() + minutes * 60000L else 0L)
        if (minutes > 0)
            timer =
                scope.launch {
                    delay(minutes * 60000L)
                    if (!n.active) sleep(0)
                }
    }

    override fun close() {
        closed = true
        pause()
        setup?.cancel()
        timer?.cancel()
        voice.release()
        n = Narration()
    }
}
