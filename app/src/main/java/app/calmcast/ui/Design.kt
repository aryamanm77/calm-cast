package app.calmcast.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import app.calmcast.*
import app.calmcast.data.*
import java.text.DateFormat
import java.util.*
import kotlinx.coroutines.flow.Flow

val VM = staticCompositionLocalOf<ListeningModel> { error("No view model") }
val Nav = staticCompositionLocalOf<NavHostController> { error("No navigation") }
val Pref = compositionLocalOf<Map<String, String>> { emptyMap() }
val Sheet = staticCompositionLocalOf<(Episode) -> Unit> { {} }
val colors
    @Composable get() = MaterialTheme.colorScheme
val style
    @Composable get() = MaterialTheme.typography
val pageInset: Dp
    @Composable get() {
        val width = androidx.compose.ui.platform.LocalWindowInfo.current.containerSize.width /
            androidx.compose.ui.platform.LocalDensity.current.density
        return when {
            width >= 600 -> 36.dp
            width >= 360 -> 24.dp
            else -> 16.dp
        }
    }

val themes =
    listOf(
        "CalmCast",
        "Deep Charcoal",
        "Midnight OLED",
        "Forest Calm",
        "Warm Sepia",
        "Soft Slate",
        "Eye Comfort",
    )

fun String.initials() =
    split(" ").filter { it.isNotBlank() }.take(2).joinToString("") { it.take(1) }.uppercase()

fun Long.date() =
    if (this <= 0) "" else DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(this))

fun Long.time(): String {
    val n = coerceAtLeast(0) / 1000
    return if (n >= 3600) "%d:%02d:%02d".format(n / 3600, n / 60 % 60, n % 60)
    else "%d:%02d".format(n / 60, n % 60)
}

fun Episode.info() =
    listOfNotNull(
            published.date().ifEmpty { null },
            if (duration > 0) "${maxOf(1,duration/60000)} min" else null,
            if (captions.isNotEmpty()) "CC" else null,
        )
        .joinToString("  ·  ")

fun NavHostController.go(route: String) {
    navigate(route) { launchSingleTop = true }
}

fun NavHostController.listen(vm: ListeningModel, e: Episode) {
    vm.play(e)
    go("player")
}

@Composable
fun <T> watch(key: Any? = Unit, initial: T, flow: () -> Flow<T>): T =
    remember(key) { flow() }.collectAsStateWithLifecycle(initial).value

@Composable
fun Action(
    icon: ImageVector,
    label: String,
    enabled: Boolean = true,
    tint: Color = colors.onSurface,
    onClick: () -> Unit,
) {
    IconButton(onClick, enabled = enabled, modifier = Modifier.size(48.dp)) {
        Glyph(icon, label, if (enabled) tint else colors.onSurface.copy(alpha = Finish.disabled))
    }
}

@Composable
fun PlayButton(playing: Boolean = false, large: Boolean = false, click: () -> Unit) {
    TransportButton(playing, large, click)
}

@Composable
fun Small(
    text: String,
    modifier: Modifier = Modifier,
    lines: Int = 2,
    color: Color = colors.onSurfaceVariant,
) {
    Text(
        text,
        modifier,
        style = style.bodySmall.copy(lineHeight = 18.sp),
        color = color,
        maxLines = lines,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
fun Section(title: String, onClick: (() -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth()
            .padding(top = 28.dp, bottom = 12.dp)
            .heightIn(min = 40.dp)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, Modifier.weight(1f), style = style.titleLarge, fontWeight = FontWeight.Medium)
        if (onClick != null) Icon(Symbols.ChevronRight, "See all", tint = colors.primary)
    }
}

@Composable
fun Heading(title: String, back: Boolean = false, actions: @Composable RowScope.() -> Unit = {}) {
    val nav = Nav.current
    Row(
        Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 18.dp).heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (back) Action(Symbols.ArrowBack, "Back") { nav.popBackStack() }
        Text(
            title,
            Modifier.weight(1f),
            style = if (back) style.titleLarge else style.headlineLarge,
            fontWeight = FontWeight.Medium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        actions()
    }
}

@Composable
fun ItemAction(
    label: String,
    icon: ImageVector? = null,
    value: String = "",
    detail: String = "",
    click: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth()
            .clickable(onClick = click)
            .heightIn(min = 66.dp)
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (icon != null) Icon(icon, null, Modifier.size(Finish.action), tint = colors.onSurfaceVariant)
        Column(Modifier.weight(1f)) {
            Text(label, style = style.bodyLarge)
            if (detail.isNotEmpty()) Small(detail, Modifier.padding(top = 4.dp), lines = 5)
            if (value.length > 12 || (value.isNotEmpty() && label.length > 20))
                Text(value, Modifier.padding(top = 4.dp), style = style.bodyMedium, color = colors.primary)
        }
        if (value.isNotEmpty() && value.length <= 12 && label.length <= 20)
            Text(
                value,
                style = style.bodyMedium,
                color = colors.primary,
                modifier = Modifier.widthIn(max = 144.dp),
            )
        Icon(Symbols.ChevronRight, null, Modifier.size(Finish.metadata), tint = colors.outline)
    }
}

@Composable
fun Choice(value: String, items: List<String>, select: (String) -> Unit) {
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items(items) { s ->
            FilterChip(
                s == value,
                { select(s) },
                { Text(s) },
                leadingIcon =
                    if (s == value) {
                        { Icon(Symbols.Check, null, Modifier.size(16.dp)) }
                    } else null,
            )
        }
    }
}

@Composable
fun EpisodeRow(e: Episode, extra: @Composable (RowScope.() -> Unit)? = null) {
    val vm = VM.current
    val nav = Nav.current
    val show = Sheet.current
    Row(
        Modifier.fillMaxWidth()
            .clickable(onClickLabel = "Play episode") { nav.listen(vm, e) }
            .padding(vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Art(e.art, e.show, 66.dp)
        Column(Modifier.weight(1f).padding(start = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Small(e.show, lines = 1, color = colors.primary)
            Text(
                e.title,
                style = style.titleMedium.copy(lineHeight = 23.sp),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Small(e.info(), Modifier.padding(top = 3.dp), 1)
        }
        if (extra != null) extra()
        else Action(Symbols.MoreHoriz, "Episode options") { show(e) }
    }
}

@Composable
fun PodcastRow(p: Podcast) {
    val nav = Nav.current
    Row(
        Modifier.fillMaxWidth().clickable { nav.go("show/" + p.id) }.padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Art(p.art, p.title)
        Column(Modifier.weight(1f)) {
            Text(p.title, style = style.titleMedium)
            Small(p.publisher, Modifier.padding(top = 5.dp))
        }
        Icon(Symbols.ChevronRight, null, tint = colors.outline)
    }
}

@Composable
fun Empty(text: String) {
    Text(
        text,
        Modifier.fillMaxWidth().padding(vertical = 20.dp),
        style = style.bodyLarge,
        color = colors.onSurfaceVariant,
    )
}
