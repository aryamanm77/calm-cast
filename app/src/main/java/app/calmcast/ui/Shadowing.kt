package app.calmcast.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.calmcast.audio.*
import app.calmcast.data.*

internal const val SHADOW = "Shadowing Practice"

@Composable
internal fun PracticeOptions() {
    val vm = VM.current
    val p = Pref.current
    val coaching = Coaching.from(p)
    var custom by rememberSaveable { mutableStateOf(false) }
    Pick("Practice mode", PracticeMode.entries.map { it.title }, "Listening", "Practice mode")
    if (coaching.enabled) {
        Text(
            when (coaching.mode) {
                PracticeMode.Together ->
                    "Speak along with the voice. The next line follows without a response cue."
                PracticeMode.Echo -> "Repeat the phrase, then repeat the example."
                PracticeMode.Continuous ->
                    "Repeat each round aloud. Your group starts again after the last entry."
                PracticeMode.Guided ->
                    "Listen to the phrase and example. Repeat the example in each selected round."
                else -> "Listen, then repeat aloud during your turn."
            },
            style = style.bodyMedium,
            color = colors.onSurfaceVariant,
        )
        if (coaching.mode in listOf(PracticeMode.Guided, PracticeMode.Continuous)) {
            Section("Speaking rounds")
            roundNames.forEachIndexed { i, title ->
                val on = i in coaching.rounds
                Row(
                    Modifier.fillMaxWidth()
                        .clickable {
                            if (on && coaching.rounds.size == 1)
                                vm.message("Keep one round selected or choose Listening.")
                            else vm.set("Round $i", if (on) "Off" else "On")
                        }
                        .heightIn(min = 56.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(title, Modifier.weight(1f))
                    Small(listOf("0.75×", "1.0×", "1.10×")[i], Modifier.padding(end = 12.dp))
                    Checkbox(on, null)
                }
            }
        }
        Toggle("Spoken guidance", true)
        if (coaching.mode != PracticeMode.Together) {
            Pick(
                "Response time",
                listOf("Automatic", "3", "5", "8", "10", "15", "Custom", "Manual continue"),
                "Automatic",
                "Response time (s)",
            )
            if (coaching.response == "Custom")
                ItemAction("Custom seconds", value = coaching.custom.toString()) { custom = true }
            if (coaching.response == "Automatic")
                Small("Longer lines give you more time to speak.", lines = 3)
        }
        Pick(
            "Practice speed",
            listOf(
                "By round",
                "0.50",
                "0.65",
                "0.75",
                "0.85",
                "0.90",
                "1.0",
                "1.10",
                "1.25",
                "1.50",
                "2.0",
            ),
            "By round",
            "Practice speed",
        )
    }
    Section("Player")
    Pick("Studio", listOf("Off", "Warm studio", "Still studio"), "Off", "Background")
    if (p["Studio"] in listOf("Warm studio", "Still studio"))
        Pick("Studio dim", listOf("35", "50", "65", "80", "90"), "65", "Dimming (%)")
    Toggle("Sentence context")
    Toggle("Distraction-free view")
    if (custom) {
        var value by rememberSaveable { mutableStateOf(coaching.custom.toString()) }
        CalmDialog(
            { custom = false },
            { Text("Response time") },
            {
                OutlinedTextField(
                    value,
                    { value = it.filter(Char::isDigit).take(3) },
                    label = { Text("Seconds (1–120)") },
                    singleLine = true,
                )
            },
            {
                TextButton(
                    {
                        vm.set("Custom seconds", value)
                        custom = false
                    },
                    enabled = (value.toIntOrNull() ?: 0) in 1..120,
                ) {
                    Text("Save")
                }
            },
            { TextButton({ custom = false }) { Text("Cancel") } },
        )
    }
}

@Composable
internal fun PracticeStart(index: WordIndex, open: () -> Unit) {
    val vm = VM.current
    val nav = Nav.current
    val n by vm.sound.narration.collectAsStateWithLifecycle()
    val resume = watch(vm.words.dao, null as WordResume?) { vm.words.dao.resume() }
    val saved = remember(resume) { resume?.resolve(index.rows).orEmpty() }
    val rows = if (n.item != null) n.list else saved
    val at = if (n.item != null) n.index else resume?.offset ?: 0
    val config = Coaching.from(Pref.current)
    Surface(color = colors.surfaceContainerHigh, shape = RoundedCornerShape(18.dp)) {
        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ItemAction(
                config.mode.title,
                Icons.Rounded.Headphones,
                detail = "Rounds, response time and studio",
            ) {
                open()
            }
            rows.getOrNull(at)?.let { word ->
                ItemAction("Resume practice", Icons.Rounded.PlayArrow, detail = word.phrase) {
                    vm.controlWords {
                        if (n.item != null) {
                            if (!n.active && n.phase != Phase.Waiting) toggle()
                        } else restore(rows, resume!!)
                        nav.go("wordPlayer")
                    }
                }
            }
            rows.getOrNull(at - 1)?.let { previous ->
                ItemAction(
                    "Practise previous collocation",
                    Icons.Rounded.SkipPrevious,
                    detail = previous.phrase,
                ) {
                    vm.controlWords {
                        play(rows, at - 1)
                        nav.go("wordPlayer")
                    }
                }
            }
            Button(
                {
                    vm.controlWords {
                        play(index.rows)
                        nav.go("wordPlayer")
                    }
                },
                Modifier.fillMaxWidth().heightIn(min = 60.dp),
            ) {
                Text("Play all 990")
            }
        }
    }
}

@Composable
internal fun RoundBar(n: Narration, open: () -> Unit) {
    val vm = VM.current
    val message =
        when {
            n.phase == Phase.Finished -> "Finished"
            n.phase == Phase.Paused -> "Paused"
            n.phase == Phase.Waiting ||
                n.phase == Phase.Responding && n.training != PracticeMode.Together -> "Your turn"
            n.training == PracticeMode.Together -> "Speak along"
            n.round > 0 && n.training in listOf(PracticeMode.Guided, PracticeMode.Continuous) ->
                "Listen again"
            else -> "Listen"
        }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 60.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).clickable(onClick = open)) {
            Text(message, color = colors.primary, style = style.titleMedium)
            Small(roundNames[n.round], lines = 1)
        }
        if (n.phase == Phase.Waiting || n.phase == Phase.Responding)
            TextButton({ vm.controlWords { proceed() } }) { Text("Continue") }
        Action(Icons.Rounded.MoreHoriz, "Practice controls", onClick = open)
    }
}

@Composable
internal fun RoundControls(n: Narration, dismiss: () -> Unit) {
    val vm = VM.current
    fun act(action: CollocationPlaybackController.() -> Unit) {
        vm.controlWords(action)
        dismiss()
    }
    if (n.index > 0)
        ItemAction(
            "Practise previous collocation",
            Icons.Rounded.SkipPrevious,
            detail = n.list[n.index - 1].phrase,
        ) {
            act { previousPractice() }
        }
    ItemAction("Repeat phrase", Icons.Rounded.Replay) { act { repeatLine(false) } }
    ItemAction("Repeat sentence", Icons.Rounded.Replay) { act { repeatLine(true) } }
    ItemAction("Repeat round", Icons.Rounded.RepeatOne) { act { repeatRound() } }
    ItemAction("Skip round", Icons.Rounded.SkipNext) { act { skipRound() } }
    ItemAction("Stop practice", Icons.Rounded.Close) {
        act { pause() }
        vm.sound.service?.usePodcast()
    }
    PracticeOptions()
}
