package app.calmcast.ui

import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.util.LruCache
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.*
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import kotlinx.coroutines.*

private val swatches = LruCache<String, Color>(48)

/** Reuse the cover already decoded by Coil. Store only the tint, never the image. */
internal class CoverTone(private val key: String) {
    var color by mutableStateOf(swatches.get(key))
        private set

    suspend fun sample(image: Bitmap) {
        if (color != null || key.isBlank()) return
        val tint = withContext(Dispatchers.Default) {
            val hsv = FloatArray(3)
            var best = 0f
            var hue = 0f
            for (row in 1..12) for (column in 1..12) {
                val pixel = image.getPixel(column * image.width / 13, row * image.height / 13)
                if (android.graphics.Color.alpha(pixel) < 192) continue
                android.graphics.Color.colorToHSV(pixel, hsv)
                val score = hsv[1] * (1f - kotlin.math.abs(hsv[2] - .65f))
                if (score > best) {
                    best = score
                    hue = hsv[0]
                }
            }
            Color.hsv(hue, minOf(.32f, best), .48f)
        }
        swatches.put(key, tint)
        color = tint
    }
}

@Composable
internal fun coverTone(url: String): CoverTone? {
    val p = Pref.current
    if (url.isBlank() || p["High contrast"] == "On" || p["Theme"] == "Midnight OLED") return null
    return remember(url) { CoverTone(url) }
}

@Composable
internal fun Modifier.mediaWash(base: Color, tint: Color): Modifier {
    val brush = remember(base, tint) { Brush.verticalGradient(0f to tint, .68f to base) }
    return background(brush)
}

@Composable
internal fun Art(url: String, name: String, size: Dp = 64.dp, palette: CoverTone? = null) {
    val context = LocalContext.current
    val duration = motion(Finish.artwork)
    val model = remember(url, context, duration, palette) {
        ImageRequest.Builder(context)
            .data(url)
            .allowHardware(palette == null)
            .crossfade(duration)
            .build()
    }
    val scope = rememberCoroutineScope()
    val shape = if (size > 110.dp) Finish.cover else Finish.art
    SubcomposeAsyncImage(
        model, null,
        Modifier.size(size).clip(shape).background(colors.surfaceContainerHigh)
            .border(Finish.edge, colors.onSurface.copy(alpha = Finish.edgeAlpha), shape),
        contentScale = ContentScale.Crop,
        onSuccess = { state ->
            val bitmap = (state.result.drawable as? BitmapDrawable)?.bitmap
            if (palette != null && bitmap != null && bitmap.config != Bitmap.Config.HARDWARE)
                scope.launch { palette.sample(bitmap) }
        },
        error = {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(name.initials(), color = colors.onSurfaceVariant, style = style.titleMedium)
            }
        },
    )
}
