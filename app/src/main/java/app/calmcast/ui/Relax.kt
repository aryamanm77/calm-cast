package app.calmcast.ui

import android.os.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.scale
import androidx.compose.ui.unit.*
import app.calmcast.data.*
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.delay

@Composable
fun Breathing() {
    val nav = Nav.current
    val vm = VM.current
    val p = Pref.current
    var elapsed by rememberSaveable { mutableLongStateOf(0) }
    var playing by rememberSaveable { mutableStateOf(false) }
    val done = elapsed >= 30000L
    val phase = elapsed % 10000L
    val inhale = phase < 4000
    val reduce =
        p["Reduced motion"] == "On" || !android.animation.ValueAnimator.areAnimatorsEnabled()
    LaunchedEffect(playing) {
        var previous = SystemClock.elapsedRealtime()
        while (playing && elapsed < 30000) {
            delay(if (reduce) 200 else 33)
            val now = SystemClock.elapsedRealtime()
            elapsed += now - previous
            previous = now
        }
        if (elapsed >= 30000) playing = false
    }
    LaunchedEffect(inhale, playing) {
        if (playing && !done && p["Vibration cues"] == "On")
            vm.app
                .getSystemService(Vibrator::class.java)
                .vibrate(VibrationEffect.createOneShot(45, 48))
    }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text("A quiet moment", style = style.headlineMedium)
        Empty(
            "Three gentle breaths. Inhale for four seconds, exhale for six. Stop whenever you like."
        )
        val scale =
            if (reduce || done) 1f
            else .65f + .35f * if (inhale) phase / 4000f else (10000 - phase) / 6000f
        Box(Modifier.size(218.dp), contentAlignment = Alignment.Center) {
            Box(
                Modifier.fillMaxSize()
                    .scale(scale)
                    .background(colors.primaryContainer, CircleShape)
                    .border(1.dp, colors.primary, CircleShape)
            )
            Text(
                when {
                    done -> "All done"
                    elapsed == 0L -> "Ready"
                    !playing -> "Paused"
                    inhale -> "Inhale"
                    else -> "Exhale"
                },
                style = style.headlineSmall,
            )
        }
        Spacer(Modifier.height(32.dp))
        if (!done)
            Button({ playing = !playing }) {
                Text(if (playing) "Pause" else if (elapsed > 0) "Resume" else "Start")
            }
        TextButton({ nav.popBackStack() }) { Text(if (done) "Back to listening" else "Skip") }
        if (!done && elapsed > 0)
            TextButton({
                playing = false
                elapsed = 30000
            }) {
                Text("End exercise")
            }
    }
}

@Composable
fun MoodDialog(id: String) {
    val vm = VM.current
    var mood by rememberSaveable { mutableStateOf("") }
    var note by rememberSaveable { mutableStateOf("") }
    fun close() {
        vm.sound.checkIn.value = null
    }
    CalmDialog(
        onDismissRequest = { close() },
        title = { Text("How did that feel?") },
        text = {
            Column {
                Choice(mood, listOf("Relaxed", "Tense")) { mood = it }
                OutlinedTextField(
                    note,
                    { note = it.take(320) },
                    label = { Text("Optional private note") },
                )
            }
        },
        confirmButton = {
            TextButton(
                {
                    vm.launch { vm.dao.mood(MoodEntry(System.currentTimeMillis(), id, mood, note)) }
                    close()
                },
                enabled = mood.isNotEmpty(),
            ) {
                Text("Save")
            }
        },
        dismissButton = { TextButton({ close() }) { Text("Skip") } },
    )
}

@Composable
fun MoodHistory() {
    val vm = VM.current
    val moods = watch(initial = emptyList()) { vm.dao.moods() }
    var confirm by remember { mutableStateOf(false) }
    LazyColumn(contentPadding = PaddingValues(20.dp)) {
        item { Heading("Private check-ins", true) }
        if (moods.isEmpty()) item { Empty("Your optional notes will appear here.") }
        items(moods, key = { it.time }) { m ->
            val episode by produceState<Episode?>(null, m.id) { value = vm.dao.episode(m.id) }
            Row(
                Modifier.padding(vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Small(DateFormat.getDateTimeInstance().format(Date(m.time)))
                    Text(m.mood, style = style.titleLarge)
                    Small(episode?.title.orEmpty())
                    if (m.note != "") Text(m.note)
                }
                Action(Icons.Rounded.DeleteOutline, "Delete check-in") {
                    vm.launch { vm.dao.eraseMood(m.time) }
                }
            }
            HorizontalDivider()
        }
        if (moods.isNotEmpty())
            item { TextButton({ confirm = true }) { Text("Delete all check-ins") } }
    }
    if (confirm)
        Confirm(
            "Delete all check-ins?",
            "Your notes will be erased permanently.",
            { confirm = false },
        ) {
            vm.launch { vm.dao.eraseMood(0) }
        }
}
