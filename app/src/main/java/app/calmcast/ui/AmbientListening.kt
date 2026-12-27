package app.calmcast.ui

import android.content.*
import android.media.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.Lifecycle
import app.calmcast.audio.Mixer

/** A foreground, panel-scoped listening mode, independent of the podcast timeline. */
@Composable
fun AmbientListening() {
    val vm = VM.current
    val p = Pref.current
    val sound = p["Ambience"] ?: "Off"
    val volume = (p["Ambient volume"]?.toFloatOrNull() ?: 15f) / 100f
    val manager = remember { vm.app.getSystemService(AudioManager::class.java) }
    val scope = rememberCoroutineScope()
    val mixer = remember { Mixer(scope) }
    var active by remember { mutableStateOf(false) }
    val request = remember {
        AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build())
            .setOnAudioFocusChangeListener { change -> if (change < 0) active = false }
            .build()
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { active = false }
    LaunchedEffect(sound, volume, active) {
        if (sound == "Off") active = false
        mixer.mix(sound, if (active) volume else 0f)
    }
    if (active) {
        DisposableEffect(Unit) {
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) { active = false }
            }
            ContextCompat.registerReceiver(vm.app, receiver,
                IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY), ContextCompat.RECEIVER_NOT_EXPORTED)
            onDispose {
                vm.app.unregisterReceiver(receiver)
                manager.abandonAudioFocusRequest(request)
                mixer.mix("Off", 0f)
            }
        }
    }
    SecondaryButton({
        if (active) active = false
        else {
            vm.sound.service?.reader?.pause()
            vm.sound.service?.player?.pause()
            active = manager.requestAudioFocus(request) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
            if (!active) vm.message("Another app is using the audio output.")
        }
    }, enabled = sound != "Off") { Text(if (active) "Stop ambience" else "Listen to ambience alone") }
    Small("Choose a sound above. Ambience alone pauses the podcast and stops when you leave the mixer.", lines = 4)
}
