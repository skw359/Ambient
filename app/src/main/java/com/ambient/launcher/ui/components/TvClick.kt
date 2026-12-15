package com.ambient.launcher.ui.components

import android.view.KeyEvent as NativeKeyEvent
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.focusable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics

private fun isSelect(code: Int) = code == NativeKeyEvent.KEYCODE_DPAD_CENTER ||
    code == NativeKeyEvent.KEYCODE_ENTER || code == NativeKeyEvent.KEYCODE_NUMPAD_ENTER ||
    code == NativeKeyEvent.KEYCODE_BUTTON_A

/**
 * Focusable + remote "select" handling for TV:
 *  - a short press fires [onClick] on key-up;
 *  - holding select (or pressing the Menu key) fires [onLongClick] once;
 *  - a key-up whose key-down was delivered elsewhere (e.g. the press that opened this screen) is
 *    ignored, so actions never trigger by accident after a focus change.
 */
fun Modifier.tvClickable(
    enabled: Boolean = true,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
): Modifier = composed {
    val state = remember { BooleanArray(2) } // [0] = down received here, [1] = long press fired
    this
        .semantics {
            role = Role.Button
            onClick { onClick(); true }
            if (onLongClick != null) onLongClick { onLongClick(); true }
        }
        .onKeyEvent { event ->
            val native = event.nativeKeyEvent
            if (!enabled) return@onKeyEvent false
            if (native.keyCode == NativeKeyEvent.KEYCODE_MENU && onLongClick != null) {
                if (event.type == KeyEventType.KeyUp) onLongClick()
                return@onKeyEvent true
            }
            if (!isSelect(native.keyCode)) return@onKeyEvent false
            when (event.type) {
                KeyEventType.KeyDown -> {
                    if (native.repeatCount == 0) {
                        state[0] = true
                        state[1] = false
                    } else if (state[0] && !state[1] && onLongClick != null) {
                        state[1] = true
                        onLongClick()
                    }
                    true
                }
                KeyEventType.KeyUp -> {
                    val fire = state[0] && !state[1]
                    state[0] = false
                    state[1] = false
                    if (fire) onClick()
                    true
                }
                else -> false
            }
        }
        .pointerInput(enabled) {
            if (enabled) detectTapGestures(onLongPress = { onLongClick?.invoke() }, onTap = { onClick() })
        }
        .focusable(enabled)
}
