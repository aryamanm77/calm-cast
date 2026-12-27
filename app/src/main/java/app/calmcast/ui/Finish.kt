package app.calmcast.ui

import android.animation.ValueAnimator
import android.os.Build
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Dimensions here describe paint and clipping. Layout constraints stay with each screen. */
internal object Finish {
    val art = RoundedCornerShape(7.dp)
    val cover = RoundedCornerShape(12.dp)
    val tile = RoundedCornerShape(10.dp)
    val panel = RoundedCornerShape(16.dp)
    val sheet = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)
    val dialog = RoundedCornerShape(20.dp)
    val shapes = Shapes(RoundedCornerShape(5.dp), art, tile, panel, dialog)
    val edge = 1.dp
    const val edgeAlpha = .11f
    const val disabled = .48f
    const val press = 85
    const val symbol = 125
    const val state = 170
    const val artwork = 240
    const val screen = 230
    const val subtitleShade = .48f
    val action = 24.dp
    val primary = 40.dp
    val play = 29.dp
    val metadata = 18.dp
    val skip = 38.dp
    val audioOnly = Color(0xFF070A08)
    // Retain Android's font metrics and the user's system font and scaling preferences.
    private val native = Typography()
    val typography = native.copy(
        bodySmall = native.bodySmall.copy(fontFeatureSettings = "tnum"),
        labelMedium = native.labelMedium.copy(fontFeatureSettings = "tnum"),
        labelSmall = native.labelSmall.copy(fontFeatureSettings = "tnum"),
    )
}

private class Tones(val canvas: Long, val panel: Long, val accent: Long)
private val charcoal = Tones(0xFF101211, 0xFF1B211D, 0xFFA3BFAE)
private val palettes = mapOf(
    "CalmCast" to charcoal,
    "Deep Charcoal" to Tones(0xFF121314, 0xFF202224, 0xFFB9C3C8),
    "Midnight OLED" to Tones(0xFF000000, 0xFF12181D, 0xFFA3C6DD),
    "Forest Calm" to Tones(0xFF0C1612, 0xFF192820, 0xFFA1C9A9),
    "Warm Sepia" to Tones(0xFF1A1612, 0xFF29231E, 0xFFDCBC96),
    "Soft Slate" to Tones(0xFF12171E, 0xFF1F2832, 0xFFA6C4DA),
    "Eye Comfort" to Tones(0xFF1B1915, 0xFF27251F, 0xFFCCBE9D),
)

@Composable
fun scheme(p: Map<String, String>): ColorScheme {
    val high = p["High contrast"] == "On"
    if (p["Dynamic colour"] == "On" && Build.VERSION.SDK_INT >= 31 && !high)
        return dynamicDarkColorScheme(LocalContext.current)
    val theme = p["Theme"]
    return remember(theme, high) { staticPalette(theme, high) }
}

internal fun staticPalette(theme: String?, high: Boolean): ColorScheme {
    val tones = palettes[theme] ?: charcoal
    val warm = theme == "Warm Sepia" || theme == "Eye Comfort"
    val bg = Color(tones.canvas)
    val surface = Color(tones.panel)
    val ink = when {
        high -> Color.White
        warm -> Color(0xFFE8DFD1)
        else -> Color(0xFFDEE4E0)
    }
    val secondaryInk = when {
        high -> Color(0xFFF1F3F1)
        warm -> Color(0xFFC3B9AB)
        else -> Color(0xFFAEB9B1)
    }
    val accent = lerp(Color(tones.accent), ink, if (high) .52f else 0f)
    val selected = lerp(surface, accent, if (high) .12f else .15f)
    val elevated = lerp(surface, ink, .047f)
    val active = lerp(surface, ink, .081f)
    val darkInk = Color(0xFF101713)
    return darkColorScheme(
        primary = accent, onPrimary = darkInk,
        primaryContainer = selected, onPrimaryContainer = ink,
        secondary = lerp(accent, secondaryInk, .55f), onSecondary = darkInk,
        secondaryContainer = selected, onSecondaryContainer = ink,
        tertiary = secondaryInk, onTertiary = darkInk,
        tertiaryContainer = elevated, onTertiaryContainer = ink,
        background = bg, onBackground = ink, surface = bg, onSurface = ink,
        surfaceDim = bg, surfaceBright = active, surfaceTint = accent,
        surfaceContainerLowest = bg, surfaceContainerLow = lerp(bg, surface, .48f),
        surfaceContainer = surface, surfaceContainerHigh = elevated,
        surfaceContainerHighest = active, surfaceVariant = active,
        onSurfaceVariant = secondaryInk, inverseSurface = ink, inverseOnSurface = bg,
        inversePrimary = Color(0xFF284D39),
        error = if (high) Color(0xFFFFD8D5) else Color(0xFFDBA6A0),
        onError = Color(0xFF291615), errorContainer = Color(0xFF452929),
        onErrorContainer = Color(0xFFFFDFDB),
        outline = if (high) secondaryInk else lerp(secondaryInk, surface, .19f),
        outlineVariant = lerp(surface, secondaryInk, if (high) .52f else .185f),
    )
}

@Composable
internal fun motion(duration: Int) =
    if (Pref.current["Reduced motion"] == "On" || !ValueAnimator.areAnimatorsEnabled()) 0
    else duration

@Composable
internal fun tone(target: Color, duration: Int = Finish.state): Color =
    animateColorAsState(target, tween(motion(duration), easing = FastOutSlowInEasing),
        label = "Surface or ink").value

/** Keep a single accessibility node while the two glyphs overlap. */
@Composable
internal fun Glyph(
    image: ImageVector,
    label: String?,
    tint: Color,
    size: Dp = Finish.action,
) {
    val ink = tone(tint, Finish.symbol)
    Crossfade(image, Modifier.size(size), tween(motion(Finish.symbol)), label = "Control state") {
        Icon(it, if (it == image) label else null, Modifier.size(size), tint = ink)
    }
}

@Composable
internal fun TransportButton(playing: Boolean, large: Boolean, click: () -> Unit) {
    val touches = remember { MutableInteractionSource() }
    val down by touches.collectIsPressedAsState()
    val fill = tone(if (down) lerp(colors.primary, colors.onPrimary, .12f) else colors.primary, Finish.press)
    FilledIconButton(
        onClick = click, modifier = Modifier.size(if (large) 74.dp else 50.dp),
        interactionSource = touches,
        colors = IconButtonDefaults.filledIconButtonColors(containerColor = fill, contentColor = colors.onPrimary),
    ) {
        Glyph(if (playing) Symbols.Pause else Symbols.PlayArrow, if (playing) "Pause" else "Play",
            colors.onPrimary, if (large) Finish.primary else Finish.play)
    }
}

@Composable
internal fun PrimaryButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit,
) {
    Button(onClick, modifier, enabled, shape = Finish.tile, content = content)
}

@Composable
internal fun SecondaryButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit,
) {
    OutlinedButton(onClick, modifier, enabled, shape = Finish.tile, content = content)
}

@Composable
internal fun fieldInk() = OutlinedTextFieldDefaults.colors(
    focusedContainerColor = colors.surfaceContainer,
    unfocusedContainerColor = colors.surfaceContainerLow,
    focusedBorderColor = colors.primary,
    unfocusedBorderColor = colors.outline,
    focusedLeadingIconColor = colors.primary,
    unfocusedLeadingIconColor = colors.onSurfaceVariant,
    cursorColor = colors.primary,
)

@Composable
internal fun ClockText(value: String, seeking: Boolean = false) {
    Text(value, style = style.bodySmall.copy(lineHeight = 18.sp, fontFeatureSettings = "tnum"),
        color = tone(if (seeking) colors.primary else colors.onSurfaceVariant, Finish.press))
}
