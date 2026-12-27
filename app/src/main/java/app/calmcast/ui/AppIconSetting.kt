package app.calmcast.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.calmcast.CalmCast
import app.calmcast.LauncherIcon

@Composable
internal fun AppIconSetting() {
    val vm = VM.current
    val icons = (LocalContext.current.applicationContext as CalmCast).launcherIcons
    val state by icons.state.collectAsStateWithLifecycle()
    var open by rememberSaveable { mutableStateOf(false) }
    ItemAction("App icon", value = if (state.automatic) "Automatic · ${state.active.title}" else state.active.title) {
        open = true
    }
    if (!open) return
    val mode = if (state.automatic) "Automatic" else state.active.title
    var pending by rememberSaveable { mutableStateOf(mode) }
    var saving by remember { mutableStateOf(false) }
    CalmSheet("App icon", { open = false }, action = {
        TextButton(
            onClick = {
                val choice = LauncherIcon.entries.find { it.title == pending }
                saving = true
                vm.launch {
                    try {
                        icons.choose(choice)
                        open = false
                    } finally {
                        saving = false
                    }
                }
            },
            enabled = !saving && pending != mode,
        ) { Text("Apply") }
    }) {
        Column(Modifier.fillMaxWidth().selectableGroup()) {
            Row(
                Modifier.fillMaxWidth().selectable(
                    selected = pending == "Automatic",
                    role = Role.RadioButton,
                    onClick = { pending = "Automatic" },
                ).padding(vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Automatic", style = style.titleMedium)
                    Small("Rotates every 3 hours while the screen is off. Android may delay changes.", lines = 3)
                }
                RadioButton(pending == "Automatic", onClick = null)
            }
            Text("Keep one icon", style = style.titleSmall, modifier = Modifier.padding(vertical = 12.dp))
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val count = (maxWidth.value / (86f * LocalDensity.current.fontScale)).toInt().coerceIn(2, 4)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (row in LauncherIcon.entries.chunked(count)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            for (icon in row) {
                                IconTile(icon, pending == icon.title, Modifier.weight(1f)) {
                                    pending = icon.title
                                }
                            }
                            repeat(count - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }
        Small("Your home screen may take a moment to refresh.", Modifier.padding(vertical = 16.dp))
    }
}

@Composable
private fun IconTile(icon: LauncherIcon, selected: Boolean, modifier: Modifier, choose: () -> Unit) {
    val context = LocalContext.current
    val px = with(LocalDensity.current) { 60.dp.roundToPx() }
    val preview = remember(icon, context, px) {
        requireNotNull(context.getDrawable(icon.artwork)).toBitmap(px, px).asImageBitmap()
    }
    Box(
        modifier.background(tone(if (selected) colors.primaryContainer else colors.surfaceContainerHigh), Finish.tile)
            .selectable(selected, role = Role.RadioButton, onClick = choose)
            .padding(vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Image(preview, null, Modifier.size(60.dp))
            Text(icon.title, Modifier.padding(top = 6.dp), style = style.labelLarge, textAlign = TextAlign.Center)
        }
        if (selected)
            Icon(Symbols.Check, null, Modifier.align(Alignment.TopEnd).padding(end = 5.dp).size(17.dp),
                tint = colors.primary)
    }
}
