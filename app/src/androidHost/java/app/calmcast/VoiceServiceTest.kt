package app.calmcast

import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import app.calmcast.audio.ListeningService
import app.calmcast.audio.Phase
import app.calmcast.data.decodeWords
import java.util.Locale
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowTextToSpeech

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30, 36])
class VoiceServiceTest {
    @Test
    fun serviceHandsOffAndShutsDown() {
        // Android grants the app its own signature permission at install. API 30's shadow
        // package manager skips that step. Require the actual manifest declaration first.
        val app = androidx.test.core.app.ApplicationProvider.getApplicationContext<CalmCast>()
        if (android.os.Build.VERSION.SDK_INT < 33) {
            val internal = app.packageName + ".DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION"
            val info =
                app.packageManager.getPackageInfo(
                    app.packageName,
                    android.content.pm.PackageManager.GET_PERMISSIONS,
                )
            assertTrue(internal in info.requestedPermissions.orEmpty())
            shadowOf(app).grantPermissions(internal)
        }
        // The Compose walkthrough also exercises Manual continue in this test process.
        kotlinx.coroutines.runBlocking {
            app.prefs.set("Practice mode", "Guided Shadowing")
            app.prefs.set("Response time", "Automatic")
            app.prefs.set("Spoken guidance", "On")
        }
        val controller = Robolectric.buildService(ListeningService::class.java).create()
        val service = controller.get()
        val rows =
            service.assets.open("collocation/v1.json").bufferedReader().use {
                decodeWords(it.readText())
            }
        val sound = service.sound
        ShadowTextToSpeech.addVoice(Voice("en_US_local", Locale.US, 300, 200, false, emptySet()))
        try {
            service.reader.play(rows)
            val tts = shadowOf(ShadowTextToSpeech.getLastTextToSpeechInstance())
            tts.onInitListener.onInit(TextToSpeech.SUCCESS)
            shadowOf(Looper.getMainLooper()).idle()
            assertTrue(sound.wordsSelected.value)
            assertFalse(service.player.playWhenReady)
            assertEquals(rows.first().example, sound.narration.value.text)
            assertEquals("Your turn.", tts.lastSpokenText)
            assertEquals(Phase.Responding, sound.narration.value.phase)
            service.usePodcast()
            assertTrue(tts.isStopped)
            assertFalse(sound.wordsSelected.value)
            assertEquals(Phase.Paused, sound.narration.value.phase)
            service.reader.toggle()
            assertTrue(sound.wordsSelected.value)
            sound.dismissNowPlaying()
            shadowOf(Looper.getMainLooper()).idle()
            assertTrue(tts.isStopped)
            assertFalse(sound.wordsSelected.value)
            assertNull(sound.now.value.episode)
            assertEquals(Phase.Paused, sound.narration.value.phase)
            assertEquals(rows.first(), sound.narration.value.item)
            service.reader.toggle()
            assertTrue(sound.wordsSelected.value)
        } finally {
            controller.destroy()
        }
        assertNull(sound.service)
        assertTrue(shadowOf(ShadowTextToSpeech.getLastTextToSpeechInstance()).isShutdown)
    }
}
