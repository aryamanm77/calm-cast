package app.calmcast.ui

import android.content.Intent
import android.os.Build
import android.provider.Settings as AndroidSettings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.calmcast.BuildConfig
import app.calmcast.data.*
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.*

@Composable
fun Settings() {
    val nav = Nav.current
    val vm = VM.current
    val last = watch<Long?>(initial = null) { vm.dao.lastSync() }
    Column(
        Modifier.fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = pageInset, vertical = 12.dp)
    ) {
        val context = LocalContext.current
        Heading("Settings")
        listOf(
                "Appearance" to Icons.Rounded.Palette,
                "Playback" to Icons.Rounded.Headphones,
                "Subtitles" to Icons.Rounded.Subtitles,
                "Network & storage" to Icons.Rounded.Storage,
                "Preferences" to Icons.Rounded.Tune,
                "Privacy" to Icons.Rounded.Lock,
                "About" to Icons.Rounded.Info,
            )
            .forEach { (section, icon) ->
                if (section == "Network & storage") Section("App & data")
                ItemAction(section, icon) { nav.go("preferences/$section") }
            }
        ItemAction(
            "Notifications",
            Icons.Rounded.Notifications,
            detail = "Manage in Android settings",
        ) {
            val intent =
                Intent(AndroidSettings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(AndroidSettings.EXTRA_APP_PACKAGE, context.packageName)
            try {
                context.startActivity(intent)
            } catch (_: android.content.ActivityNotFoundException) {
                context.startActivity(
                    Intent(
                        AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        android.net.Uri.parse("package:" + context.packageName),
                    )
                )
            }
        }
        HorizontalDivider(Modifier.padding(vertical = 14.dp))
        ItemAction("Breathing exercise", Icons.Rounded.Air) { nav.go("breathing") }
        ItemAction(
            "Refresh podcasts",
            Icons.Rounded.Refresh,
            detail =
                last?.let { "Last check • " + DateFormat.getDateTimeInstance().format(Date(it)) }
                    ?: "Checks periodically when connected",
        ) {
            vm.refresh()
        }
        Small("CalmCast  ·  " + BuildConfig.VERSION_NAME, Modifier.padding(vertical = 24.dp))
    }
}

@Composable
fun Pick(key: String, options: List<String>, default: String, label: String = key) {
    val vm = VM.current
    val setting = Pref.current[key] ?: default
    var open by remember { mutableStateOf(false) }
    ItemAction(label, value = setting) { open = true }
    if (open)
        CalmDialog(
            onDismissRequest = { open = false },
            title = { Text(label) },
            text = {
                Column {
                    options.forEach { s ->
                        Row(
                            Modifier.fillMaxWidth()
                                .clickable {
                                    vm.set(key, s)
                                    open = false
                                }
                                .heightIn(min = 48.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(s == setting, null)
                            Spacer(Modifier.width(14.dp))
                            Text(s)
                        }
                    }
                }
            },
            confirmButton = { TextButton({ open = false }) { Text("Cancel") } },
        )
}

@Composable
fun Toggle(key: String, default: Boolean = false) {
    val vm = VM.current
    val checked = Pref.current[key]?.let { it == "On" } ?: default
    Row(
        Modifier.fillMaxWidth()
            .toggleable(checked, role = Role.Switch) { vm.set(key, if (it) "On" else "Off") }
            .heightIn(min = 64.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(key, Modifier.weight(1f))
        Switch(checked, null)
    }
}

@Composable
fun SubtitleOptions(beforeModel: () -> Unit = {}) {
    val nav = Nav.current
    Toggle("Subtitles", true)
    Pick("Reading", listOf("Single sentence", "Context", "Full transcript"), "Context")
    Pick("Subtitle size", listOf("Small", "Medium", "Large", "Extra large"), "Medium")
    Pick("Alignment", listOf("Centre", "Left"), "Centre")
    Pick("Line spacing", listOf("1.2", "1.42", "1.6", "1.8"), "1.42")
    Pick("Subtitle background", listOf("Clear", "Panel", "Dark"), "Clear")
    Toggle("Word highlighting")
    Toggle("Keep awake")
    Pick("Fetch transcripts", listOf("Automatic", "Manual"), "Automatic")
    Small(
        "Automatic checks publisher subtitles first, then generates missing subtitles on this device. Streaming may require a second audio download.",
        lines = 6,
    )
    ItemAction("On-device subtitles", Icons.Rounded.GraphicEq) {
        beforeModel()
        nav.go("model")
    }
}

@Composable
fun Confirm(title: String, body: String, close: () -> Unit, action: () -> Unit) {
    CalmDialog(
        onDismissRequest = close,
        title = { Text(title) },
        text = { Text(body) },
        confirmButton = {
            TextButton({
                action()
                close()
            }) {
                Text("Confirm", color = colors.error)
            }
        },
        dismissButton = { TextButton(close) { Text("Cancel") } },
    )
}

@Composable
fun Options(section: String) {
    val vm = VM.current
    val nav = Nav.current
    var confirm by remember { mutableStateOf("") }
    val export =
        rememberLauncherForActivityResult(
            ActivityResultContracts.CreateDocument("application/json")
        ) { uri ->
            uri?.let { vm.export(it) }
        }
    Column(
        Modifier.fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = pageInset, vertical = 12.dp)
    ) {
        Heading(section, true)
        when (section) {
            "Appearance" -> {
                Pick("Theme", themes, "CalmCast")
                Small("Eye Comfort uses warm, muted tones. Dynamic colour overrides the palette.")
                Pick("Text scale", listOf("0.9", "1.0", "1.1", "1.2", "1.3"), "1.0")
                Toggle("High contrast")
                Toggle("Reduced motion")
                if (Build.VERSION.SDK_INT >= 31) Toggle("Dynamic colour")
                Pick(
                    "Dimming",
                    listOf("System", "15", "25", "40", "60", "80"),
                    "System",
                    "Screen brightness (%)",
                )
            }
            "Playback" -> {
                Pick("Speed", speeds, "0.85", "Default speed")
                Pick("Back", listOf("5", "10", "15", "30", "60"), "10", "Skip back (seconds)")
                Pick("Forward", listOf("10", "15", "30", "45", "60"), "30", "Skip ahead (seconds)")
                Pick("Session", sessions, "8", "Session (minutes)")
                Pick("Fade", listOf("5", "10", "15", "20", "30"), "15", "Fade (seconds)")
                Toggle("Autoplay", true)
                Toggle("Skip silence")
                Toggle("Resume", true)
                Toggle("Vibration cues")
                Section("Sound mixer")
                SoundPanel()
            }
            "Subtitles" -> SubtitleOptions()
            "Network & storage" -> {
                var bytes by remember { mutableLongStateOf(0) }
                LaunchedEffect(Unit) { bytes = withContext(Dispatchers.IO) { vm.streams.usage() } }
                Pick("Cache", listOf("64", "128", "256", "512", "1024"), "256", "Cache limit (MB)")
                Small("New limits apply after restarting the app.")
                Toggle("Wi-Fi only")
                Small(
                    "Restricts episode downloads and temporary audio for subtitles to unmetered connections. Streaming can use cellular data.",
                    lines = 4,
                )
                Toggle("Wi-Fi preload")
                ItemAction("Clear streaming cache", value = "${bytes/1048576} MB") {
                    vm.launch {
                        withContext(Dispatchers.IO) { vm.streams.clear() }
                        bytes = vm.streams.usage()
                    }
                }
                val downloads by vm.downloads.collectAsStateWithLifecycle()
                ItemAction(
                    "Manage downloads",
                    value = "${downloads.sumOf{it.bytes}/1048576} MB",
                ) {
                    nav.go("shelf/Downloads")
                }
            }
            "Preferences" -> {
                Toggle("Personalization", true)
                Small(
                    "Recommendations use your selections and listening library. Mood notes are always excluded.",
                    lines = 4,
                )
                Pick("Level", listOf("Any") + levels, "Any")
                Pick("Accent", listOf("Any") + accents, "Any")
                Toggle("Prefer slower speech")
                Toggle("Prefer shorter episodes")
                Toggle("Prefer subtitles")
                TopicChoices()
                ItemAction("Reset recommendations") {
                    vm.launch {
                        vm.prefs.reset()
                        vm.dao.resetFeedback()
                        vm.message("Recommendation preferences reset.")
                    }
                }
            }
            "Privacy" -> {
                Toggle("Listening history", true)
                ItemAction("Clear playback history") { confirm = "Clear playback history" }
                Toggle("Mood tracking")
                ItemAction("Private check-ins", Icons.Rounded.Spa) { nav.go("moods") }
                ItemAction("Clear recent searches") {
                    vm.launch {
                        vm.dao.eraseSearch("")
                        vm.message("Recent searches cleared.")
                    }
                }
                ItemAction(
                    "Export personal data",
                    Icons.Rounded.SaveAlt,
                    detail = "Includes local mood notes and search history in a readable JSON file.",
                ) {
                    export.launch("CalmCast.json")
                }
                ItemAction("Delete all local data", Icons.Rounded.DeleteOutline) {
                    confirm = "Delete all local data"
                }
                Section("Privacy policy")
                Privacy()
            }
            "About" -> {
                Text("CalmCast " + BuildConfig.VERSION_NAME, style = style.headlineMedium)
                Text("Listen naturally. Learn effortlessly.", color = colors.primary)
                Section("Podcast sources")
                Text(
                    "Public RSS feeds, Apple Podcasts search and Internet Archive. Episodes, artwork and publisher transcripts belong to their respective creators. Availability varies by region and publisher."
                )
                Section("Privacy policy")
                Privacy()
                Section("Open source licences")
                Text(
                    "Built with Kotlin, AndroidX, Compose, Room, Media3, WorkManager, Hilt, Coil, Retrofit, OkHttp, Vosk and JNA. Podcast audio is streamed from its source."
                )
                val app = vm.app
                val notices = remember {
                    app.assets.open("NOTICE.txt").bufferedReader().use { it.readText() }
                }
                Text(notices, Modifier.padding(top = 14.dp), style = style.bodySmall)
            }
        }
    }
    if (confirm != "")
        Confirm(
            "$confirm?",
            "This can’t be undone. " +
                if (confirm.startsWith("Delete"))
                    "The app will close and erase your library, files, notes and settings."
                else "Saved playback positions will be removed.",
            { confirm = "" },
        ) {
            if (section == "Privacy" && confirm.startsWith("Delete")) vm.clear()
            else vm.launch { vm.dao.forget("") }
        }
}

@Composable
fun Privacy() {
    Text(
        "No account, advertising or analytics. Your library, listening history, preferences and check-ins stay in app storage unless you export them. Public directories receive the searches you send. Podcast and artwork hosts receive requests and your network address. Local transcription uses episode audio only. Delete your data in Privacy.",
        color = colors.onSurfaceVariant,
    )
}
