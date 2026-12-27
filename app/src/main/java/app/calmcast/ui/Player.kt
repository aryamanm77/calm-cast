@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package app.calmcast.ui

import app.calmcast.codes.*

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.calmcast.audio.*
import app.calmcast.data.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

@Composable
fun PlayerScreen() {
    val vm = VM.current
    val nav = Nav.current
    val p = Pref.current
    val state by vm.sound.now.collectAsStateWithLifecycle()
    val e = state.episode
    var panel by rememberSaveable(e?.id) { mutableStateOf("") }
    val mode = p["Player mode"] ?: "Standard"
    val dim = mode == "Audio only"
    val palette = coverTone(e?.art.orEmpty())
    val base = if (dim) Finish.audioOnly else colors.background
    val tint = tone(lerp(base, if (mode == "Standard") palette?.color ?: base else base, .19f), Finish.artwork)
    val reading = !dim && p["Subtitles"] != "Off"
    Column(
        Modifier.fillMaxSize()
            .mediaWash(base, tint)
            .padding(horizontal = pageInset)
    ) {
        Row(Modifier.fillMaxWidth().swipeNowPlaying(e?.id, header = true), verticalAlignment = Alignment.CenterVertically) {
            Action(Symbols.KeyboardArrowDown, "Minimize player") { nav.popBackStack() }
            Text(
                if (mode == "Standard") "Now playing" else mode,
                Modifier.weight(1f),
                textAlign = TextAlign.Center,
                style = style.titleSmall,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Action(Symbols.MoreVert, "Player options", enabled = e != null) {
                panel = "Player options"
            }
        }
        if (e == null) {
            Empty("Opening the player…")
            return@Column
        }
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
            val playerHeight = maxHeight
            val wide = maxWidth > playerHeight && maxWidth >= 500.dp
            val controls: @Composable () -> Unit = {
                state.error?.let { Small(it, color = colors.error, lines = 3) }
                Timeline(state)
                Transport(state)
            }
            val captions: @Composable (Modifier) -> Unit = { modifier ->
                Box(modifier.testTag("Subtitle area"), contentAlignment = Alignment.Center) {
                    CaptionWindow(e, state.position)
                }
            }
            if (wide) {
                Row(
                    Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(24.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(
                        Modifier.weight(1f).verticalScroll(rememberScrollState()),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        PlayingInfo(
                            palette,
                            e,
                            mode,
                            if (reading) 52.dp else minOf(280.dp, playerHeight * .48f),
                            reading,
                        )
                        if (reading) controls()
                    }
                    if (reading)
                        captions(Modifier.weight(1.35f).fillMaxHeight().padding(vertical = 8.dp))
                    else
                        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                            controls()
                        }
                }
            } else {
                val small = playerHeight < 440.dp || LocalDensity.current.fontScale > 1.55f
                val body =
                    if (small)
                        Modifier.fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .heightIn(min = playerHeight)
                    else Modifier.fillMaxSize()
                Column(body, horizontalAlignment = Alignment.CenterHorizontally) {
                    if (reading) {
                        PlayingInfo(palette, e, mode, if (small) 44.dp else 62.dp, true)
                        val room =
                            if (small) Modifier.height(maxOf(210.dp, playerHeight - 280.dp))
                            else Modifier.weight(1f)
                        captions(room.fillMaxWidth().padding(vertical = 6.dp))
                    } else {
                        Box(
                            if (small) Modifier.fillMaxWidth()
                            else Modifier.weight(1f).verticalScroll(rememberScrollState()),
                            contentAlignment = Alignment.Center,
                        ) {
                            PlayingInfo(palette, e, mode, minOf(288.dp, playerHeight * .44f), false)
                        }
                    }
                    controls()
                    Spacer(Modifier.height(10.dp))
                }
            }
        }
    }
    if (panel.isNotEmpty() && e != null) PlayerMenu(e, state, mode, panel) { panel = it }
}

@Composable
private fun PlayingInfo(palette: CoverTone?, e: Episode, mode: String, artSize: Dp, compact: Boolean) {
    val nav = Nav.current
    val art = mode == "Standard"
    val info: @Composable () -> Unit = {
        val align = if (compact && art) TextAlign.Start else TextAlign.Center
        Text(
            e.title,
            Modifier.fillMaxWidth(),
            style = if (compact) style.titleMedium else style.titleLarge,
            fontWeight = FontWeight.Medium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = align,
            color = if (mode == "Audio only") colors.outline else colors.onSurface,
        )
        if (mode != "Audio only") {
            Spacer(Modifier.height(4.dp))
            Text(
                listOf(e.show, e.published.date()).filter { it.isNotBlank() }.joinToString("  ·  "),
                Modifier.fillMaxWidth(),
                style = style.bodyMedium,
                color = colors.primary,
                textAlign = align,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
    val link =
        Modifier.fillMaxWidth()
            .clickable(enabled = mode != "Audio only", onClickLabel = "Open podcast") {
                nav.go("show/" + e.showId)
            }
            .padding(vertical = 14.dp)
    if (compact) {
        Row(
            link,
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (art) Art(e.art, e.show, artSize, palette)
            Column(Modifier.weight(1f)) { info() }
        }
    } else
        Column(link, horizontalAlignment = Alignment.CenterHorizontally) {
            if (art) {
                Art(e.art, e.show, artSize, palette)
                Spacer(Modifier.height(24.dp))
            }
            info()
        }
}

@Composable
private fun PlayerMenu(
    e: Episode,
    state: Now,
    mode: String,
    panel: String,
    open: (String) -> Unit,
) {
    val vm = VM.current
    val p = Pref.current
    val nav = Nav.current
    val sheet = Sheet.current
    val main = "Player options"
    val close = { open("") }
    val go: (String) -> Unit = {
        close()
        nav.go(it)
    }
    CalmSheet(
        title = panel,
        onDismiss = close,
        closeLabel = "Close player options",
        onBack = if (panel == main) null else ({ open(main) }),
    ) {
        when (panel) {
            main -> {
                ItemAction("Full transcript", Symbols.Article) { go("transcript") }
                ItemAction("Subtitle settings", Symbols.Subtitles, p["Subtitles"] ?: "On") {
                    open("Subtitle settings")
                }
                ItemAction("Generate subtitles", Symbols.GraphicEq, "English") { go("model") }
                HorizontalDivider(Modifier.padding(vertical = 8.dp), color = colors.outlineVariant)
                ItemAction("Playback speed", Symbols.Timer, (p["Speed"] ?: "0.85") + "×") {
                    open("Playback speed")
                }
                ItemAction("Player mode", Symbols.Headphones, mode) { open("Player mode") }
                ItemAction("Session & sleep timers", Symbols.History) {
                    open("Session & sleep timers")
                }
                ItemAction("Ambient sound", Symbols.Air, p["Ambience"] ?: "Off") {
                    open("Ambient sound")
                }
                HorizontalDivider(Modifier.padding(vertical = 8.dp), color = colors.outlineVariant)
                ItemAction(
                    "Queue & chapters",
                    Symbols.QueueMusic,
                    detail = "Previous, next and repeat",
                ) {
                    open("Queue & chapters")
                }
                ItemAction("Share Code", Symbols.GraphicEq, "At " + state.position.time()) {
                    close()
                    vm.shareCode { vm.podcastCard(e.showId,e,state.position) }
                }
                ItemAction("Bookmark position", Symbols.BookmarkAdd, state.position.time()) {
                    vm.launch {
                        vm.dao.bookmark(Bookmark(e.id, state.position, e.title))
                        vm.message("Bookmark saved.")
                    }
                    close()
                }
                ItemAction(
                    "Episode options",
                    Symbols.MoreHoriz,
                    detail = "Download, favourite, collections and more",
                ) {
                    close()
                    sheet(e)
                }
            }
            "Player mode",
            "Playback speed" -> {
                val speed = panel == "Playback speed"
                val selected = if (speed) p["Speed"] ?: "0.85" else mode
                val options = if (speed) speeds else listOf("Standard", "Focus", "Audio only")
                options.forEach { option ->
                    Row(
                        Modifier.fillMaxWidth()
                            .selectable(
                                selected == option,
                                role = Role.RadioButton,
                                onClick = {
                                    vm.set(if (speed) "Speed" else "Player mode", option)
                                    close()
                                },
                            )
                            .heightIn(min = 52.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected == option, null)
                        Spacer(Modifier.width(16.dp))
                        Text(if (speed) option + "×" else option)
                    }
                }
            }
            "Session & sleep timers" -> TimerPanel()
            "Ambient sound" -> SoundPanel()
            "Subtitle settings" -> SubtitleOptions(close)
            "Queue & chapters" -> {
                val player = vm.sound.service?.player
                ItemAction("Queue", Symbols.QueueMusic) { go("shelf/Queue") }
                ItemAction("Previous episode", Symbols.SkipPrevious) {
                    if (player?.hasPreviousMediaItem() == true) player.seekToPreviousMediaItem()
                    else vm.sound.seek(0)
                    close()
                }
                ItemAction(
                    "Next episode",
                    Symbols.SkipNext,
                    if (player?.hasNextMediaItem() == true) "" else "End of queue",
                ) {
                    if (player?.hasNextMediaItem() == true) {
                        player.seekToNextMediaItem()
                        close()
                    } else go("shelf/Queue")
                }
                ItemAction(
                    "Repeat episode",
                    if (state.repeating) Symbols.RepeatOne else Symbols.Repeat,
                    if (state.repeating) "On" else "Off",
                ) {
                    vm.sound.repeat()
                }
                Section("Chapters")
                val chapters = watch(e.id, emptyList()) { vm.dao.chaptersFor(e.id) }
                if (chapters.isEmpty()) Empty("There are no chapter marks for this episode.")
                chapters.forEach { m ->
                    ItemAction(m.title, value = m.start.time()) {
                        vm.sound.seek(m.start)
                        close()
                    }
                }
            }
        }
    }
}

@Composable
private fun Timeline(n: Now) {
    val vm = VM.current
    var drag by remember(n.episode?.id) { mutableStateOf<Float?>(null) }
    val total = n.total.coerceAtLeast(1)
    Slider(
        drag ?: (n.position.toFloat() / total).coerceIn(0f, 1f),
        { drag = it },
        enabled = n.total > 0,
        colors = SliderDefaults.colors(
            activeTrackColor = colors.primary,
            inactiveTrackColor = colors.outlineVariant,
            thumbColor = tone(if (drag == null) colors.primary else colors.onSurface, Finish.press),
        ),
        onValueChangeFinished = {
            drag?.let { vm.sound.seek((it * total).toLong()) }
            drag = null
        },
        modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Playback position" },
    )
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 5.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        ClockText((drag?.let { (it * total).toLong() } ?: n.position).time(), drag != null)
        if (n.buffering) Small("Buffering…", color = colors.primary)
        ClockText(if (n.total > 0) n.total.time() else "–:––")
    }
}

@Composable
private fun Transport(n: Now) {
    val vm = VM.current
    val prefs = Pref.current
    val back = prefs["Back"]?.toLongOrNull() ?: 10L
    val forward = prefs["Forward"]?.toLongOrNull() ?: 30L
    Row(
        Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceEvenly,
    ) {
        Skip(back, false) { vm.sound.seek(n.position - back * 1000) }
        PlayButton(n.playing, true) { vm.sound.toggle() }
        Skip(forward, true) {
            vm.sound.seek(
                if (n.total > 0) minOf(n.total, n.position + forward * 1000)
                else n.position + forward * 1000
            )
        }
    }
}

@Composable
fun Skip(amount: Long, forward: Boolean, action: () -> Unit) {
    IconButton(action, Modifier.size(50.dp)) {
        Box(contentAlignment = Alignment.Center) {
            // Keep the original accessibility bounds inside the larger painted ring.
            Spacer(Modifier.size(33.dp).semantics {
                contentDescription = if (forward) "Forward $amount seconds" else "Back $amount seconds"
            })
            Icon(
                if (forward) Symbols.RotateRight else Symbols.RotateLeft,
                null,
                Modifier.size(Finish.skip),
            )
            Text(
                amount.toString(),
                style = style.labelSmall.copy(fontSize = 10.sp),
                modifier = Modifier.padding(top = 3.dp),
            )
        }
    }
}

@Composable
fun TimerPanel() {
    val vm = VM.current
    val t by vm.sound.timer.collectAsStateWithLifecycle()
    var length by remember { mutableStateOf("") }
    val chosen = length.ifEmpty { Pref.current["Session"] ?: "8" }
    Section("Listening session")
    Small("Minutes of playing time, starting here. Playback fades gently at the end.", lines = 4)
    Choice(chosen, sessions) { length = it }
    PrimaryButton(
        { vm.sound.session(if (t.duration > 0) 0 else chosen.toIntOrNull() ?: 0) },
        enabled = t.duration > 0 || chosen != "Unlimited",
    ) {
        Text(if (t.duration > 0) "End timer • ${t.duration/60000} min session" else "Start session")
    }
    Section("Sleep timer")
    Small(
        if (t.deadline == 0L) "Choose a delay in minutes. This timer keeps running while paused."
        else "Sleep timer is on. Choose Off to cancel.",
        lines = 4,
    )
    Choice(if (t.deadline == 0L) "Off" else "", listOf("Off", "10", "20", "30", "45", "60", "90")) {
        vm.sound.sleep(it.toIntOrNull() ?: 0)
    }
}

@Composable
fun SoundPanel() {
    val vm = VM.current
    val p = Pref.current
    Choice(p["Ambience"] ?: "Off", listOf("Off", "Brown", "Pink", "White")) {
        vm.set("Ambience", it)
    }
    listOf("Ambient volume" to 15, "Podcast volume" to 100).forEach { (label, default) ->
        var value by remember {
            mutableFloatStateOf(p[label]?.toFloatOrNull() ?: default.toFloat())
        }
        Text("$label  ·  ${value.toInt()}%", Modifier.padding(top = 14.dp))
        Slider(
            value,
            { value = it },
            valueRange = 0f..100f,
            onValueChangeFinished = { vm.set(label, value.toInt().toString()) },
            modifier = Modifier.semantics { contentDescription = label },
        )
    }
    AmbientListening()
}
