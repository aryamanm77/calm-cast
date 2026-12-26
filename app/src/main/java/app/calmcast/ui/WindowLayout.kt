@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package app.calmcast.ui

import android.view.Window
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.*
import androidx.core.view.WindowCompat

// safeDrawing includes status, caption and navigation bars, cutouts and the IME.
// Read it in the window that owns the layout. Padding is consumed only once per edge.
internal fun Modifier.safeViewport() = safeDrawingPadding().clipToBounds()

internal fun darkIcons(background: Color) = background.luminance() > 0.179f

@Composable
internal fun SystemBarIcons(window: Window, background: Color) {
    val dark = darkIcons(background)
    SideEffect {
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = dark
            isAppearanceLightNavigationBars = dark
        }
    }
}

@Composable
private fun OverlayBars(background: Color) {
    val window = (LocalView.current.parent as? DialogWindowProvider)?.window ?: return
    SystemBarIcons(window, background)
}

/** Inset the drag anchors themselves, including Material's built-in handle. */
@Composable
fun CalmSheet(
    title: String,
    onDismiss: () -> Unit,
    closeLabel: String = "Close " + title.lowercase(),
    onBack: (() -> Unit)? = null,
    action: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scrim = BottomSheetDefaults.ScrimColor
    val barColor = scrim.compositeOver(colors.background)
    val dark = darkIcons(barColor)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        // This outer viewport spans the available height. Inside it, wrapContentHeight
        // lets a short sheet keep its natural height and its bottom-aligned anchors.
        modifier =
            Modifier.safeDrawingPadding()
                .fillMaxHeight()
                .clipToBounds()
                .wrapContentHeight(Alignment.Top),
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
        properties =
            ModalBottomSheetProperties(
                isAppearanceLightStatusBars = dark,
                isAppearanceLightNavigationBars = dark,
            ),
        containerColor = colors.surfaceContainer,
        scrimColor = scrim,
        dragHandle = { BottomSheetDefaults.DragHandle(Modifier.testTag("Sheet handle")) },
    ) {
        OverlayBars(barColor)
        Row(
            Modifier.fillMaxWidth().testTag("Sheet header").padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (onBack != null)
                Action(Icons.Rounded.ArrowBack, "Back to player options", onClick = onBack)
            Text(
                title,
                Modifier.weight(1f).padding(start = 6.dp).semantics { heading() },
                style = style.titleLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            action?.invoke()
            Action(Icons.Rounded.Close, closeLabel, onClick = onDismiss)
        }
        HorizontalDivider(
            Modifier.padding(horizontal = 22.dp, vertical = 6.dp),
            color = colors.outlineVariant,
        )
        key(title) {
            Column(
                Modifier.weight(1f, fill = false)
                    .fillMaxWidth()
                    .testTag("Sheet body")
                    .clipToBounds()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 22.dp)
                    .padding(bottom = 22.dp),
                content = content,
            )
        }
    }
}

/** Dialogs own another Android window. Keep the scrim full size and inset the card. */
@Composable
fun CalmDialog(
    onDismissRequest: () -> Unit,
    title: @Composable () -> Unit,
    text: @Composable () -> Unit,
    confirmButton: @Composable () -> Unit,
    dismissButton: (@Composable () -> Unit)? = null,
) {
    Dialog(
        onDismissRequest = onDismissRequest,
        properties =
            DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        val dim = window?.attributes?.dimAmount ?: 0f
        OverlayBars(Color.Black.copy(alpha = dim).compositeOver(colors.background))
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            val dismiss by rememberUpdatedState(onDismissRequest)
            Box(Modifier.matchParentSize().pointerInput(Unit) { detectTapGestures { dismiss() } })
            BoxWithConstraints(
                Modifier.fillMaxSize().safeViewport().padding(horizontal = 24.dp, vertical = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                val compact = maxHeight < 280.dp * LocalDensity.current.fontScale
                Surface(
                    Modifier.widthIn(max = 560.dp).fillMaxWidth().testTag("Dialog card"),
                    shape = AlertDialogDefaults.shape,
                    color = AlertDialogDefaults.containerColor,
                ) {
                    // When the keyboard or large type leaves little height, allow the actions
                    // to scroll into view too, rather than squeezing the input to zero height.
                    val scroll = Modifier.verticalScroll(rememberScrollState())
                    Column((if (compact) scroll else Modifier).padding(24.dp)) {
                        ProvideTextStyle(style.headlineSmall, title)
                        Spacer(Modifier.height(16.dp))
                        val body =
                            if (compact) Modifier
                            else Modifier.weight(1f, false).clipToBounds().then(scroll)
                        Box(body) {
                            CompositionLocalProvider(
                                LocalContentColor provides colors.onSurfaceVariant
                            ) {
                                ProvideTextStyle(style.bodyMedium, text)
                            }
                        }
                        Spacer(Modifier.height(20.dp))
                        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            dismissButton?.invoke()
                            confirmButton()
                        }
                    }
                }
            }
        }
    }
}
