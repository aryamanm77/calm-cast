package app.calmcast.audio

import android.media.*
import android.os.Handler
import java.io.ByteArrayOutputStream

/** Service-local cache. Dropping the engine also invalidates all audio for that engine. */
internal data class AudioKey(
    val text: String,
    val voice: String,
    val rate: Float,
    val pitch: Float,
)

internal data class Clip(val hz: Int, val bytes: ByteArray, val ranges: List<Pair<Int, IntRange>>)

internal class ClipCache(private val limit: Int = 4 * 1024 * 1024) {
    private val entries = LinkedHashMap<AudioKey, Clip>(16, .75f, true)
    var size = 0
        private set

    operator fun get(key: AudioKey) = entries[key]

    fun remove(key: AudioKey) {
        size -= entries.remove(key)?.bytes?.size ?: 0
    }

    fun put(key: AudioKey, clip: Clip) {
        if (clip.bytes.size !in 2..limit || clip.bytes.size % 2 != 0) return
        remove(key)
        while (size + clip.bytes.size > limit || entries.size >= 64) remove(entries.keys.first())
        entries[key] = clip
        size += clip.bytes.size
    }

    fun clear() {
        entries.clear()
        size = 0
    }
}

internal class SpeechCache(private val handler: Handler, private val attributes: AudioAttributes) {
    private val clips = ClipCache()
    private var track: AudioTrack? = null
    private var id = ""
    private var hz = 0
    private var stream: ByteArrayOutputStream? = null
    private val ranges = mutableListOf<Pair<Int, IntRange>>()
    private var key: AudioKey? = null

    @Synchronized
    fun capture(token: String, k: AudioKey) {
        id = token
        key = k
        stream = null
        ranges.clear()
    }

    @Synchronized
    fun format(token: String, rate: Int, encoding: Int, channels: Int) {
        if (
            token == id &&
                encoding == AudioFormat.ENCODING_PCM_16BIT &&
                channels == 1 &&
                rate in 8000..48000
        ) {
            hz = rate
            stream = ByteArrayOutputStream()
        }
    }

    @Synchronized
    fun audio(token: String, data: ByteArray) {
        val out = stream ?: return
        if (id != token) return
        if (data.size > 1024 * 1024 - out.size()) stream = null else out.write(data)
    }

    @Synchronized
    fun mark(token: String, frame: Int, r: IntRange) {
        if (id == token && frame >= 0 && ranges.size < 256) ranges.add(frame to r)
    }

    @Synchronized
    fun finish(token: String, ok: Boolean) {
        if (id != token) return
        val bytes = stream?.toByteArray()
        if (ok && bytes != null && bytes.size >= hz / 10)
            clips.put(key!!, Clip(hz, bytes, ranges.toList()))
        stream = null
        id = ""
        key = null
    }

    fun play(
        k: AudioKey,
        start: () -> Unit,
        range: (IntRange) -> Unit,
        done: (Boolean) -> Unit,
    ): Boolean {
        val clip = clips[k] ?: return false
        return runCatching {
                val output =
                    AudioTrack.Builder()
                        .setAudioAttributes(attributes)
                        .setAudioFormat(
                            AudioFormat.Builder()
                                .setSampleRate(clip.hz)
                                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                                .build()
                        )
                        .setTransferMode(AudioTrack.MODE_STATIC)
                        .setBufferSizeInBytes(clip.bytes.size)
                        .build()
                track = output
                check(output.write(clip.bytes, 0, clip.bytes.size) == clip.bytes.size)
                output.play()
                var next = 0
                var begun = false
                val poll =
                    object : Runnable {
                        override fun run() {
                            if (track !== output) return
                            val head = runCatching { output.playbackHeadPosition }.getOrDefault(-1)
                            if (head > 0 && !begun) {
                                begun = true
                                start()
                            }
                            while (
                                next < clip.ranges.size && begun && clip.ranges[next].first <= head
                            ) range(clip.ranges[next++].second)
                            if (head < 0 || head >= clip.bytes.size / 2) {
                                stop()
                                if (head < 0) clips.remove(k)
                                done(head >= 0)
                            } else handler.postDelayed(this, 25)
                        }
                    }
                handler.post(poll)
                true
            }
            .getOrElse {
                stop()
                clips.remove(k)
                false
            }
    }

    @Synchronized
    fun stop() {
        stream = null
        id = ""
        key = null
        track?.release()
        track = null
    }

    fun clear() {
        stop()
        clips.clear()
    }
}
