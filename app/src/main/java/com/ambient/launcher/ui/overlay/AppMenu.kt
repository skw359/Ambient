package com.ambient.launcher.ui.overlay

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ambient.launcher.apps.AppEntry
import com.ambient.launcher.ui.components.Backdrop
import com.ambient.launcher.ui.components.glass
import com.ambient.launcher.ui.home.AppArtwork
import com.ambient.launcher.ui.theme.AmbientType

data class MenuOption(val title: String, val action: () -> Unit)

/** Contextual menu for an app (long-press select or Menu on a tile). */
@Composable
fun AppMenu(app: AppEntry, options: List<MenuOption>, backdrop: Backdrop, onDismiss: () -> Unit) {
    OptionMenu(app.label, options, backdrop, onDismiss) {
        Box(Modifier.size(40.dp)) { AppArtwork(app) }
        Spacer(Modifier.width(12.dp))
    }
}

@Composable
fun OptionMenu(
    title: String,
    options: List<MenuOption>,
    backdrop: Backdrop,
    onDismiss: () -> Unit,
    leading: @Composable () -> Unit = {},
) {
    FullScreenOverlay(onDismiss = onDismiss, scrim = Color(0x66000000)) {
        val first = remember { FocusRequester() }
        InitialFocus(first)
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(
                Modifier
                    .width(300.dp)
                    .glass(backdrop, RoundedCornerShape(20.dp), tint = Color(0xB3141418))
                    .padding(10.dp),
            ) {
                Row(Modifier.padding(start = 8.dp, top = 6.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    leading()
                    BasicText(title, style = AmbientType.cardTitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                options.forEachIndexed { i, option ->
                    ActionRow(
                        option.title,
                        modifier = if (i == 0) Modifier.focusRequester(first) else Modifier,
                        onClick = {
                            onDismiss()
                            option.action()
                        },
                    )
                }
            }
        }
    }
}
