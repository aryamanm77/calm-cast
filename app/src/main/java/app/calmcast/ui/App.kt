@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package app.calmcast.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.*
import app.calmcast.*
import app.calmcast.data.*

val tabs =
    listOf(
        "Home" to Symbols.Home,
        "Explore" to Symbols.Explore,
        "Collocation" to Symbols.Headphones,
        "Library" to Symbols.LibraryMusic,
        "Settings" to Symbols.Tune,
    )

@Composable
fun CalmApp(vm: ListeningModel) {
    val loaded by vm.settings.collectAsStateWithLifecycle()
    val prefs = loaded ?: return
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val snack = remember { SnackbarHostState() }
    var episode by remember { mutableStateOf<Episode?>(null) }
    val density = LocalDensity.current
    val scale = prefs["Text scale"]?.toFloatOrNull() ?: 1f
    val ms = if (prefs["Reduced motion"] == "On") 0 else Finish.screen
    val view = LocalView.current
    val window = androidx.activity.compose.LocalActivity.current?.window ?: return
    DisposableEffect(route, prefs["Keep awake"], prefs["Dimming"]) {
        view.keepScreenOn =
            route in listOf("player", "transcript", "wordPlayer") && prefs["Keep awake"] == "On"
        window.attributes =
            window.attributes.apply {
                screenBrightness = prefs["Dimming"]?.toFloatOrNull()?.div(100f) ?: -1f
            }
        onDispose { view.keepScreenOn = false }
    }
    LaunchedEffect(vm, nav) {
        vm.sound.dismissals.collect {
            if (nav.currentDestination?.route in listOf("player", "wordPlayer")) nav.popBackStack()
        }
    }
    LaunchedEffect(vm) { vm.messages.collect { snack.showSnackbar(it) } }
    CompositionLocalProvider(
        VM provides vm,
        Nav provides nav,
        Pref provides prefs,
        Sheet provides { episode = it },
        LocalDensity provides Density(density.density, density.fontScale * scale),
    ) {
        MaterialTheme(colorScheme = scheme(prefs), typography = Finish.typography, shapes = Finish.shapes) {
            val start = remember { if (prefs["Welcome"] == "Done") "Home" else "welcome" }
            val full = route in listOf("welcome", "player", "breathing", "transcript", "wordPlayer", "scan")
            LaunchedEffect(vm, prefs["Welcome"]) {
                if (prefs["Welcome"] == "Done") for (value in vm.codeRoutes) {
                    episode = null
                    vm.sharedCards.value = null
                    nav.openCode(value)
                }
            }
            LaunchedEffect(vm, prefs["Welcome"]) {
                if (prefs["Welcome"] == "Done") {
                    for (destination in vm.widgetRoutes) {
                        episode = null
                        nav.go(destination.route)
                    }
                }
            }
            LaunchedEffect(vm, prefs["Welcome"]) {
                if (prefs["Welcome"] == "Done") {
                    for (id in vm.alertEpisodes) {
                        vm.dao.episode(id)?.let { episode = it }
                    }
                }
            }
            SystemBarIcons(window, colors.background)
            Scaffold(
                modifier =
                    Modifier.fillMaxSize()
                        .background(colors.background)
                        .safeViewport()
                        .testTag("App viewport"),
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                snackbarHost = { SnackbarHost(snack) },
                bottomBar = {
                    if (!full)
                        Column(Modifier.background(colors.surfaceContainerLow)) {
                            val speech by vm.sound.wordsSelected.collectAsStateWithLifecycle()
                            if (speech) WordMini() else MiniPlayer()
                            NavigationBar(
                                windowInsets = WindowInsets(0, 0, 0, 0),
                                containerColor = Color.Transparent,
                                tonalElevation = 0.dp,
                            ) {
                                val width =
                                    (LocalWindowInfo.current.containerSize.width /
                                            LocalDensity.current.density)
                                        .toInt()
                                        .takeIf { it > 0 } ?: 360
                                val compact =
                                    LocalDensity.current.fontScale > 1.15f && width < 500 ||
                                        width < 310
                                tabs.forEach { (name, icon) ->
                                    val selected =
                                            route == name ||
                                                (name == "Collocation" &&
                                                    route?.startsWith("words/") == true)
                                    val symbol = when (name) {
                                        "Home" -> Symbols.HomeSelected
                                        "Explore" -> Symbols.ExploreSelected
                                        "Library" -> Symbols.LibraryMusicSelected
                                        "Collocation" -> Symbols.HeadphonesSelected
                                        else -> Symbols.TuneSelected
                                    }
                                    NavigationBarItem(
                                        selected = selected,
                                        onClick = {
                                            nav.navigate(name) {
                                                popUpTo("Home") { saveState = true }
                                                launchSingleTop = true
                                                restoreState = true
                                            }
                                        },
                                        icon = {
                                            Glyph(if (selected) symbol else icon,
                                                if (compact) name else null, LocalContentColor.current)
                                        },
                                        label =
                                            if (compact) null
                                            else
                                                ({
                                                    Text(
                                                        name,
                                                        maxLines = 1,
                                                        fontSize =
                                                            if (name == "Collocation")
                                                                (width / 35f).coerceIn(9f, 12f).sp
                                                            else 12.sp,
                                                    )
                                                }),
                                        colors =
                                            NavigationBarItemDefaults.colors(
                                                selectedIconColor = colors.primary,
                                                indicatorColor = colors.primaryContainer,
                                                unselectedIconColor = colors.onSurfaceVariant,
                                                unselectedTextColor = colors.onSurfaceVariant,
                                                selectedTextColor = colors.primary,
                                            ),
                                    )
                                }
                            }
                        }
                },
            ) { padding ->
                Box(
                    Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    NavHost(
                        nav,
                        start,
                        Modifier.widthIn(max = 960.dp).fillMaxSize(),
                        enterTransition = { fadeIn(tween(ms)) },
                        exitTransition = { fadeOut(tween(ms)) },
                    ) {
                        composable("welcome") { Welcome() }
                        composable("scan") { CodeScanner() }
                        composable("shared/{token}") { SharedContent(it.arguments!!.getString("token")!!) }
                        composable("Home") { Home() }
                        composable("Explore") { Discover() }
                        composable("Library") { Library() }
                        composable("Settings") { Settings() }
                        composable("show/{id}") { Discover(it.arguments!!.getString("id")!!) }
                        composable("shelf/{shelf}") { Shelf(it.arguments!!.getString("shelf")!!) }
                        composable("player") { PlayerScreen() }
                        composable("Collocation") { CollocationScreen() }
                        composable("words/{filter}") {
                            CollocationScreen(it.arguments!!.getString("filter")!!)
                        }
                        composable("wordPlayer") { WordPlayer() }
                        composable("breathing") { Breathing() }
                        composable("transcript") { FullTranscript() }
                        composable("moods") { MoodHistory() }
                        composable("model") { ModelManager() }
                        composable("preferences/{section}") {
                            Options(it.arguments!!.getString("section")!!)
                        }
                    }
                }
            }
            episode?.let { e ->
                CalmSheet("Episode options", onDismiss = { episode = null }) {
                    EpisodeMenu(e) { episode = null }
                }
            }
            val card by vm.sharedCards.collectAsStateWithLifecycle()
            card?.let { CodeSheet(it) { vm.sharedCards.value = null } }
            val check by vm.sound.checkIn.collectAsStateWithLifecycle()
            check?.let { MoodDialog(it) }
        }
    }
}

@Composable
fun MiniPlayer() {
    val vm = VM.current
    val nav = Nav.current
    val n by vm.sound.now.collectAsStateWithLifecycle()
    val e = n.episode ?: return
    val palette = coverTone(e.art)
    val base = colors.surfaceContainerHigh
    val panel = tone(lerp(base, palette?.color ?: base, .13f), Finish.artwork)
    Column(
        Modifier.fillMaxWidth().swipeNowPlaying(e.id).background(panel).clickable {
            nav.go("player")
        }
    ) {
        Row(
            Modifier.padding(horizontal = pageInset, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Art(e.art, e.show, 44.dp, palette)
            Column(Modifier.weight(1f)) {
                Text(
                    e.title,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = style.titleSmall,
                )
                Small(if (n.error != null) "Tap to retry" else e.show, Modifier.padding(top = 4.dp), lines = 1)
            }
            Action(
                if (n.playing) Symbols.Pause else Symbols.PlayArrow,
                if (n.playing) "Pause" else "Play",
            ) {
                vm.sound.toggle()
            }
        }
        LinearProgressIndicator(
            progress = { if (n.total > 0) n.position.toFloat() / n.total else 0f },
            modifier = Modifier.fillMaxWidth().height(2.dp),
            trackColor = colors.outlineVariant,
            gapSize = 0.dp,
            drawStopIndicator = {},
        )
    }
}

@Composable
fun Welcome() {
    val vm = VM.current
    val nav = Nav.current
    val p = Pref.current
    fun done() {
        vm.set("Welcome", "Done")
        nav.navigate("Home") { popUpTo("welcome") { inclusive = true } }
    }
    Column(
        Modifier.fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                androidx.compose.ui.res.painterResource(app.calmcast.R.drawable.wave),
                null,
                Modifier.size(54.dp),
                tint = colors.primary,
            )
            Text("CalmCast", style = style.titleLarge, modifier = Modifier.weight(1f))
            SecondaryButton({ done() }) { Text("Skip") }
        }
        Spacer(Modifier.height(30.dp))
        Text("Listen naturally.\nLearn effortlessly.", style = style.headlineLarge)
        Text(
            "Settle in with a podcast. You can change these preferences anytime.",
            Modifier.padding(vertical = 14.dp),
            color = colors.onSurfaceVariant,
        )
        PrimaryButton({ done() }, Modifier.fillMaxWidth().heightIn(min = 54.dp)) {
            Text("Start listening")
        }
        Section("Your English level")
        Choice(p["Level"] ?: "Any", listOf("Any") + levels) { vm.set("Level", it) }
        TopicChoices()
        Section("Accent")
        Choice(p["Accent"] ?: "Any", listOf("Any") + accents) { vm.set("Accent", it) }
        Section("Listening speed")
        Choice(p["Speed"] ?: "0.85", speeds) { vm.set("Speed", it) }
        Section("Appearance")
        Choice(p["Theme"] ?: "CalmCast", themes) { vm.set("Theme", it) }
        Section("Subtitles")
        Choice(p["Subtitles"] ?: "On", listOf("On", "Off")) { vm.set("Subtitles", it) }
        Spacer(Modifier.height(20.dp))
        PrimaryButton({ done() }, Modifier.fillMaxWidth()) { Text("Continue") }
    }
}

@Composable
fun TopicChoices() {
    val vm = VM.current
    val selected = Pref.current["Topics"].orEmpty().split("|").filter { it != "" }
    Section("Favourite topics")
    androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(categories.size) { i ->
            val t = categories[i]
            FilterChip(
                t in selected,
                {
                    vm.set(
                        "Topics",
                        (if (t in selected) selected - t else selected + t).joinToString("|"),
                    )
                },
                { Text(t) },
            )
        }
    }
}
