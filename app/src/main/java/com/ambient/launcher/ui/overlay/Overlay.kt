package com.ambient.launcher.ui.overlay

import android.view.WindowManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.ambient.launcher.ui.components.Backdrop
import com.ambient.launcher.ui.components.tvClickable
import com.ambient.launcher.ui.theme.AmbientColors
import com.ambient.launcher.ui.theme.AmbientMotion
import com.ambient.launcher.ui.theme.AmbientType
import kotlinx.coroutines.android.awaitFrame

/**
 * Full-screen overlay window (settings, all apps, menus). Using a dialog window means the home
 * screen keeps its own focus state, which is restored automatically when the overlay closes.
 * Window animations are disabled in favour of a short in-content fade.
 */
@Composable
fun FullScreenOverlay(
    onDismiss: () -> Unit,
    backdrop: Backdrop? = null,
    scrim: Color = Color(0x99080810),
    content: @Composable () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect {
            window?.apply {
                setWindowAnimations(0)
                clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
                setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT)
            }
        }
        val alpha = remember { Animatable(0f) }
        LaunchedEffect(Unit) { alpha.animateTo(1f, tween(AmbientMotion.FADE_MS)) }
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { this.alpha = alpha.value }
                .drawBehind {
                    // Blurred wallpaper behind overlays (precomputed; no live blur).
                    backdrop?.current?.backdrop?.let {
                        drawImage(
                            it, IntOffset.Zero, IntSize(it.width, it.height), IntOffset.Zero,
                            IntSize(size.width.toInt(), size.height.toInt()), filterQuality = FilterQuality.Low,
                        )
                    }
                    drawRect(scrim)
                },
        ) { content() }
    }
}

/** Requests focus once the overlay window is attached. */
@Composable
fun InitialFocus(requester: FocusRequester) {
    LaunchedEffect(requester) {
        awaitFrame()
        runCatching { requester.requestFocus() }
    }
}

/**
 * A focusable list row. Focus inverts it to a white pill with dark text, so selection reads
 * the same everywhere.
 */
@Composable
fun ActionRow(
    title: String,
    modifier: Modifier = Modifier,
    value: String? = null,
    subtitle: String? = null,
    enabled: Boolean = true,
    onFocus: () -> Unit = {},
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit = {},
) {
    var focused by remember { mutableStateOf(false) }
    val fg = if (focused) AmbientColors.onFocus else if (enabled) AmbientColors.textPrimary else AmbientColors.textTertiary
    val fg2 = if (focused) AmbientColors.onFocus.copy(alpha = 0.7f) else AmbientColors.textSecondary
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 38.dp)
            .background(if (focused) AmbientColors.focusFill else Color.Transparent, RoundedCornerShape(10.dp))
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocus()
            }
            .tvClickable(enabled = enabled, onLongClick = onLongClick, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        androidx.compose.foundation.layout.Column(Modifier.weight(1f)) {
            BasicText(title, style = AmbientType.rowTitle.copy(color = fg), maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) {
                BasicText(subtitle, style = AmbientType.rowValue.copy(color = fg2), maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        if (value != null) {
            Spacer(Modifier.width(12.dp))
            BasicText(value, style = AmbientType.rowValue.copy(color = fg2), maxLines = 1)
        }
    }
}

@Composable
fun SectionHeader(text: String, modifier: Modifier = Modifier) {
    BasicText(
        text.uppercase(),
        style = AmbientType.provider.copy(color = AmbientColors.textTertiary),
        modifier = modifier.padding(start = 14.dp, top = 14.dp, bottom = 6.dp),
    )
}

@Composable
fun InfoText(text: String, modifier: Modifier = Modifier) {
    BasicText(text, style = AmbientType.body, modifier = modifier.padding(horizontal = 14.dp, vertical = 6.dp))
}

@Composable
fun Divider() = Box(Modifier.fillMaxWidth().padding(vertical = 6.dp).height(1.dp).background(Color(0x14FFFFFF)))

@Composable
fun SmallSpacer() = Spacer(Modifier.size(8.dp))
