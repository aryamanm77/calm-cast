package app.calmcast.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.calmcast.data.*
import java.time.LocalTime

@Composable
fun Home() {
    val vm = VM.current
    val dao = vm.dao
    val nav = Nav.current
    val p = Pref.current
    val busy by vm.busy.collectAsStateWithLifecycle()
    val error by vm.syncError.collectAsStateWithLifecycle()
    val podcasts = watch(initial = emptyList()) { dao.podcasts() }
    val subs = watch(initial = emptyList()) { dao.subscriptions() }.map { it.showId }
    val progress = watch(initial = emptyList()) { dao.history() }
    val resume =
        watch(initial = emptyList()) {
            dao.browse(Filter(shelf = "Continue listening", size = 5).sql())
        }
    val forYou = watch(p, emptyList()) { dao.browse(Filter(shelf = "For you", size = 24).sql(p)) }
    val recent = watch(initial = emptyList()) { dao.browse(Filter(size = 15).sql()) }
    val hero = resume.firstOrNull() ?: forYou.firstOrNull() ?: recent.firstOrNull()
    val hour = LocalTime.now().hour
    LazyColumn(
        contentPadding = PaddingValues(horizontal = pageInset, vertical = 16.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    androidx.compose.ui.res.painterResource(app.calmcast.R.drawable.wave),
                    null,
                    Modifier.size(40.dp),
                    tint = colors.primary,
                )
                Text(
                    "CalmCast",
                    style = style.titleMedium,
                    color = colors.primary,
                    modifier = Modifier.weight(1f).padding(start = 8.dp),
                )
                Action(Symbols.ScanCode, "Scan CalmCast Code") { nav.go("scan") }
                Action(Symbols.Air, "Breathing exercise") { nav.go("breathing") }
                Action(Symbols.Refresh, "Refresh podcasts", !busy) { vm.refresh() }
            }
            Text(
                when (hour) {
                    in 5..11 -> "Good morning"
                    in 12..16 -> "Good afternoon"
                    else -> "Good evening"
                },
                Modifier.padding(top = 24.dp, bottom = 24.dp),
                style = style.headlineLarge,
                fontWeight = FontWeight.Medium,
            )
        }
        if (hero != null) {
            item { Featured(hero, progress.find { it.id == hero.id }?.position ?: 0L) }
            if (resume.size > 1) {
                item { Section("Continue listening") { nav.go("shelf/Continue listening") } }
                items(resume.drop(1).take(2)) { EpisodeRow(it) }
            }
            item {
                Section("Recommended for you") { nav.go("shelf/For you") }
                Posters(
                    forYou
                        .filter { it.id != hero.id }
                        .distinctBy { it.showId }
                        .let { unique ->
                            (unique + forYou)
                                .distinctBy { it.id }
                                .filter { it.id != hero.id }
                                .take(7)
                        },
                    subs,
                )
            }
            item { Section("Recently added") { nav.go("shelf/Recently added") } }
            items(recent.filter { it.id != hero.id }.take(3)) { EpisodeRow(it) }
            item { Section("More listening") }
            listOf(
                    "Relaxed listening" to Symbols.Spa,
                    "Something new" to Symbols.Explore,
                    "Recently played" to Symbols.History,
                )
                .forEach { (title, icon) ->
                    item {
                        val rows =
                            watch(title, emptyList()) {
                                dao.browse(Filter(shelf = title, size = 1).sql())
                            }
                        if (rows.isNotEmpty())
                            ItemAction(
                                if (title == "Something new") "Discover something new" else title,
                                icon,
                            ) {
                                nav.go("shelf/$title")
                            }
                    }
                }
            if (subs.isNotEmpty())
                item {
                    var expanded by rememberSaveable { mutableStateOf(false) }
                    ItemAction(
                        "Favourite podcasts",
                        Symbols.Podcasts,
                        if (expanded) "Hide" else "Show all",
                    ) {
                        expanded = !expanded
                    }
                    if (expanded) podcasts.filter { it.id in subs }.forEach { PodcastRow(it) }
                }
        } else
            item {
                if (busy) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Empty("Gathering podcasts from public feeds…")
                } else {
                    Empty("Your library is quiet. Connect to the internet to find a podcast.")
                    PrimaryButton({ vm.refresh() }) { Text("Try again") }
                }
            }
        item {
            if (error && !busy)
                ItemAction("Some feeds couldn’t refresh", Symbols.Refresh, "Retry") {
                    vm.refresh()
                }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun Featured(e: Episode, pos: Long) {
    val nav = Nav.current
    val vm = VM.current
    val palette = coverTone(e.art)
    val panel = colors.surfaceContainer
    val tint = tone(lerp(panel, palette?.color ?: colors.surfaceContainerHighest, .32f), Finish.artwork)
    Box(
        Modifier.fillMaxWidth().clip(Finish.panel).mediaWash(panel, tint).clickable {
            nav.listen(vm, e)
        }
    ) {
        Column(Modifier.padding(24.dp)) {
            Small(if (pos > 0) "CONTINUE LISTENING" else "START LISTENING", color = colors.primary)
            Text(
                e.title,
                Modifier.fillMaxWidth(.9f).padding(top = 14.dp),
                style = style.headlineSmall,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                fontWeight = FontWeight.Medium,
            )
            Spacer(Modifier.height(20.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Art(e.art, e.show, 46.dp, palette)
                Column(Modifier.weight(1f)) {
                    Text(
                        e.show,
                        style = style.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Small(if (pos > 0) "Resume at " + pos.time() else e.info())
                }
                PlayButton { nav.listen(vm, e) }
            }
        }
    }
}

@Composable
fun Posters(rows: List<Episode>, subs: List<String>? = null) {
    val nav = Nav.current
    val vm = VM.current
    val sheet = Sheet.current
    LazyRow(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
        items(rows, key = { it.id }) { e ->
            Column(
                Modifier.width(168.dp)
                    .combinedClickable(
                        onClick = { nav.listen(vm, e) },
                        onLongClick = { sheet(e) },
                        onLongClickLabel = "Episode options",
                    )
            ) {
                Art(e.art, e.show, 168.dp)
                Text(
                    e.title,
                    Modifier.padding(top = 12.dp),
                    style = style.titleSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Small(
                    if (subs != null) reason(e, Pref.current, e.showId in subs) else e.show,
                    Modifier.padding(top = 4.dp),
                )
            }
        }
    }
}
