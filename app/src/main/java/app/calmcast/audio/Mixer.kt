package app.calmcast.audio

import android.media.*
import kotlin.math.*
import kotlin.random.Random
import kotlinx.coroutines.*

class Noise(private val random: Random = Random.Default) {
    private var brown = 0f
    private var b0 = 0f
    private var b1 = 0f
    private var b2 = 0f

    fun sample(kind: String): Float {
        val white = random.nextFloat() * 2 - 1
        return when (kind) {
            "Brown" -> {
                brown = (brown + 0.02f * white) / 1.02f
                (brown * 3.5f).coerceIn(-1f, 1f)
            }
            "Pink" -> {
                b0 = 0.99765f * b0 + white * 0.0990460f
                b1 = 0.963f * b1 + white * 0.2965164f
                b2 = 0.57f * b2 + white * 1.0526913f
                ((b0 + b1 + b2 + white * 0.1848f) * 0.18f).coerceIn(-1f, 1f)
            }
            else -> white * 0.45f
        }
    }
}

class Mixer(private val scope: CoroutineScope) {
    private var job: Job? = null
    @Volatile private var kind = "Brown"
    @Volatile private var gain = 0f

    fun mix(sound: String, volume: Float) {
        if (sound != "Off") kind = sound
        gain = if (sound == "Off") 0f else volume.coerceIn(0f, 1f) * 0.30f
        if (gain == 0f || job?.isActive == true) return
        job =
            scope.launch(Dispatchers.Default + CoroutineExceptionHandler { _, _ -> gain = 0f }) {
                val n = Noise()
                val buf = ShortArray(1024)
                val track =
                    AudioTrack.Builder()
                        .setAudioAttributes(
                            AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build()
                        )
                        .setAudioFormat(
                            AudioFormat.Builder()
                                .setSampleRate(44100)
                                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                                .build()
                        )
                        .setBufferSizeInBytes(
                            max(
                                8192,
                                AudioTrack.getMinBufferSize(
                                    44100,
                                    AudioFormat.CHANNEL_OUT_MONO,
                                    AudioFormat.ENCODING_PCM_16BIT,
                                ),
                            )
                        )
                        .build()
                try {
                    track.play()
                    var current = 0f
                    while (isActive && (gain > 0f || current > 0.00001f)) {
                        val target = gain
                        for (i in buf.indices) {
                            current += (target - current) * 0.00045f
                            buf[i] = (32767 * current * n.sample(kind)).toInt().toShort()
                        }
                        if (track.write(buf, 0, buf.size) < 0) break
                    }
                } finally {
                    track.release()
                }
            }
    }
}

data class GentleTimer(val duration: Long = 0, val elapsed: Long = 0, val deadline: Long = 0) {
    fun step(delta: Long, playing: Boolean) =
        if (playing && duration > 0) copy(elapsed = elapsed + delta) else this

    fun remaining(now: Long) =
        min(
            if (duration > 0) duration - elapsed else Long.MAX_VALUE,
            if (deadline > 0) deadline - now else Long.MAX_VALUE,
        )

    fun gain(now: Long, fade: Long) =
        (remaining(now).toFloat() / fade.coerceAtLeast(1)).coerceIn(0f, 1f)
}
