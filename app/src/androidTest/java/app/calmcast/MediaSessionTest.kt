package app.calmcast

import android.os.Build
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.calmcast.audio.audio
import app.calmcast.data.Episode
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.TimeUnit
import org.junit.*
import org.junit.runner.RunWith

/** Hardware-backed playback check. The fixture is a short, silent PCM file, never shipped. */
@RunWith(AndroidJUnit4::class)
class MediaSessionTest {
    @get:Rule(order = 0) val framework = FrameworkRule(true)
    @get:Rule(order = 1) val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun controllerPausesAndSeeksSavedFile() {
        Assume.assumeFalse(Build.FINGERPRINT.contains("robolectric", ignoreCase = true))
        val vm = compose.runOnUiThread {
            ViewModelProvider(compose.activity)[ListeningModel::class.java]
        }
        val controller = vm.controller.get(45, TimeUnit.SECONDS)
        val episode = Episode("media-test", "test", "fixture", "PCM fixture", "Test", "Test",
            "https://example.invalid/test.wav", duration = 30000)
        val file = vm.app.audio(episode.id)
        val data = 30 * 16000 * 2
        val wav = ByteBuffer.allocate(44 + data).order(ByteOrder.LITTLE_ENDIAN)
        wav.put("RIFF".toByteArray()).putInt(data + 36).put("WAVEfmt ".toByteArray())
            .putInt(16).putShort(1).putShort(1).putInt(16000).putInt(32000)
            .putShort(2).putShort(16).put("data".toByteArray()).putInt(data)
        file.writeBytes(wav.array())
        try {
            compose.runOnUiThread { vm.play(episode, 0) }
            compose.waitUntil(45000) { vm.sound.now.value.playing && vm.sound.now.value.position > 0 }
            compose.runOnUiThread {
                Assert.assertEquals(episode.id, controller.currentMediaItem?.mediaId)
                controller.pause()
                controller.seekTo(10000)
            }
            compose.waitUntil(15000) {
                val state = vm.sound.now.value
                !state.playing && state.position in 9800..10200
            }
        } finally {
            compose.runOnUiThread { controller.stop() }
            file.delete()
        }
    }
}
