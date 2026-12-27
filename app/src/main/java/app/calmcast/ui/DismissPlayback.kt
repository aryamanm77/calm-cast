package app.calmcast.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlin.math.abs

/** Mini players slide sideways. Only the title row takes downward swipes in the full player. */
@Composable
internal fun Modifier.swipeNowPlaying(id: String?, header: Boolean = false): Modifier {
    val sound = VM.current.sound
    var distance by remember(id) { mutableFloatStateOf(0f) }
    var dragging by remember(id) { mutableStateOf(false) }
    val offset by animateFloatAsState(
        distance, tween(if (dragging) 0 else motion(160)), label = "Return Now Playing"
    )
    return this
        .semantics {
            customActions = listOf(CustomAccessibilityAction("Dismiss Now Playing") {
                sound.dismissNowPlaying()
                true
            })
        }
        .pointerInput(id, header) {
            fun reset() {
                distance = 0f
                dragging = false
            }
            try {
                if (header) {
                    detectVerticalDragGestures(
                        onDragStart = { dragging = true },
                        onDragCancel = ::reset,
                        onDragEnd = {
                            if (distance >= 48.dp.toPx()) sound.dismissNowPlaying()
                            reset()
                        },
                    ) { change, delta ->
                        change.consume()
                        distance = (distance + delta).coerceAtLeast(0f)
                    }
                } else {
                    detectHorizontalDragGestures(
                        onDragStart = { dragging = true },
                        onDragCancel = ::reset,
                        onDragEnd = {
                            if (abs(distance) >= minOf(size.width * .32f, 140.dp.toPx()))
                                sound.dismissNowPlaying()
                            reset()
                        },
                    ) { change, delta ->
                        change.consume()
                        distance += delta
                    }
                }
            } finally { reset() }
        }
        .graphicsLayer {
            if (header) {
                translationY = offset.coerceAtMost(48.dp.toPx()) * .25f
            } else {
                translationX = offset
                alpha = 1f - .65f * (abs(offset) / size.width.coerceAtLeast(1f)).coerceAtMost(1f)
            }
        }
}
