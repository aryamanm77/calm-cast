package app.calmcast.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.speech.tts.*
import java.util.Locale

data class ReaderVoice(val id: String, val label: String, val network: Boolean, val locale: String = "")

internal interface PracticeVoice {
    fun start(ready: (List<ReaderVoice>) -> Unit, interrupted: () -> Unit)

    fun focus(): Boolean

    fun speak(
        text: String,
        voice: String,
        speed: Float,
        pitch: Float,
        started: () -> Unit,
        range: (IntRange) -> Unit,
        finished: (Boolean) -> Unit,
    )

    fun stop()

    fun release()
}

internal class EnglishVoice(context: Context) : PracticeVoice {
    private val app = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private val audio = app.getSystemService(AudioManager::class.java)
    private val attributes =
        AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()
    private val cache = SpeechCache(main, attributes)
    private var lostFocus: (() -> Unit)? = null
    private val request =
        AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(attributes)
            .setWillPauseWhenDucked(true)
            .setOnAudioFocusChangeListener(
                { change -> if (change < 0 && focused) lostFocus?.invoke() },
                main,
            )
            .build()
    private var focused = false
    private var speech: TextToSpeech? = null
    private var voices = emptyMap<String, Voice>()
    private var sequence = 0L
    private var generation = 0L
    private var currentId: String? = null
    private var mark: ((IntRange) -> Unit)? = null
    private var begin: (() -> Unit)? = null
    private var complete: ((Boolean) -> Unit)? = null
    private val listener =
        object : UtteranceProgressListener() {
            override fun onBeginSynthesis(
                id: String,
                sampleRateInHz: Int,
                audioFormat: Int,
                channelCount: Int,
            ) = cache.format(id, sampleRateInHz, audioFormat, channelCount)

            override fun onAudioAvailable(id: String, audio: ByteArray) = cache.audio(id, audio)

            override fun onStart(id: String) {
                main.post { if (currentId == id) begin?.invoke() }
            }

            override fun onRangeStart(id: String, start: Int, end: Int, frame: Int) {
                cache.mark(id, frame, start until end)
                main.post {
                    if (currentId == id && start >= 0 && end > start) mark?.invoke(start until end)
                }
            }

            override fun onDone(id: String) = finish(id, true)

            @Deprecated("Older Android engines")
            override fun onError(id: String) = finish(id, false)

            override fun onError(id: String, code: Int) = finish(id, false)

            override fun onStop(id: String, interrupted: Boolean) = finish(id, false)
        }

    private fun finish(id: String, ok: Boolean) {
        main.post {
            if (currentId == id) {
                cache.finish(id, ok)
                currentId = null
                val callback = complete
                complete = null
                begin = null
                mark = null
                callback?.invoke(ok)
            }
        }
    }

    override fun start(ready: (List<ReaderVoice>) -> Unit, interrupted: () -> Unit) {
        release()
        lostFocus = interrupted
        val session = ++generation
        try {
            speech =
                TextToSpeech(app) { status ->
                    main.post {
                        if (session != generation) return@post
                        val engine = speech ?: return@post
                        ready(
                            runCatching {
                                    check(status == TextToSpeech.SUCCESS)
                                    engine.setAudioAttributes(attributes)
                                    check(
                                        engine.setOnUtteranceProgressListener(listener) ==
                                            TextToSpeech.SUCCESS
                                    )
                                    val locale =
                                        Locale.getDefault().takeIf { it.language == "en" }
                                            ?: Locale.US
                                    val english =
                                        engine.voices
                                            .orEmpty()
                                            .filter {
                                                it.locale.language == "en" &&
                                                    TextToSpeech.Engine
                                                        .KEY_FEATURE_NOT_INSTALLED !in
                                                        it.features.orEmpty()
                                            }
                                            .sortedWith(
                                                compareBy<Voice>(
                                                    { it.isNetworkConnectionRequired },
                                                    { it.locale.country != locale.country },
                                                    { it.locale.country != "US" },
                                                    { -it.quality },
                                                    { it.name },
                                                )
                                            )
                                    voices = english.associateBy { it.name }
                                    english.map {
                                        ReaderVoice(
                                            it.name,
                                            it.locale.getDisplayName(Locale.ENGLISH) +
                                                " · " +
                                                it.name,
                                            it.isNetworkConnectionRequired,
                                            it.locale.toLanguageTag(),
                                        )
                                    }
                                }
                                .getOrDefault(emptyList())
                        )
                    }
                }
        } catch (_: RuntimeException) {
            ready(emptyList())
        }
    }

    override fun focus(): Boolean {
        if (!focused)
            focused =
                runCatching {
                        audio.requestAudioFocus(request) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
                    }
                    .getOrDefault(false)
        return focused
    }

    override fun speak(
        text: String,
        voice: String,
        speed: Float,
        pitch: Float,
        started: () -> Unit,
        range: (IntRange) -> Unit,
        finished: (Boolean) -> Unit,
    ) {
        val id = "collocation-" + (++sequence)
        currentId = id
        begin = started
        mark = range
        complete = finished
        val key = AudioKey(text, voice, speed, pitch)
        if (cache.play(key, started, range) { finish(id, it) }) return
        cache.capture(id, key)
        val ok =
            runCatching {
                    val engine = speech ?: return@runCatching false
                    val chosen = voices[voice] ?: return@runCatching false
                    (engine.voice?.name == voice ||
                        engine.setVoice(chosen) == TextToSpeech.SUCCESS) &&
                        engine.setSpeechRate(speed) == TextToSpeech.SUCCESS &&
                        engine.setPitch(pitch) == TextToSpeech.SUCCESS &&
                        engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, id) ==
                            TextToSpeech.SUCCESS
                }
                .getOrDefault(false)
        if (!ok) finish(id, false)
    }

    override fun stop() {
        cache.stop()
        currentId = null
        mark = null
        begin = null
        complete = null
        runCatching { speech?.stop() }
        if (focused) {
            focused = false
            audio.abandonAudioFocusRequest(request)
        }
    }

    override fun release() {
        cache.clear()
        generation++
        lostFocus = null
        stop()
        runCatching { speech?.shutdown() }
        speech = null
        voices = emptyMap()
    }
}
