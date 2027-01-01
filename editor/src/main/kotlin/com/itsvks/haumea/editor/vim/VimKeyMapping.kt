package com.itsvks.haumea.editor.vim

import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.ui.input.key.KeyEvent as ComposeKeyEvent

internal fun ComposeKeyEvent.toVimKey(): VimKey? = nativeKeyEvent.toVimKey()

internal fun AndroidKeyEvent.toVimKey(): VimKey? {
    if (this.action != AndroidKeyEvent.ACTION_DOWN) return null

    val ctrl = this.isCtrlPressed
    val alt = this.isAltPressed
    val shift = this.isShiftPressed

    return when (this.keyCode) {
        AndroidKeyEvent.KEYCODE_ESCAPE -> VimKey.Escape
        AndroidKeyEvent.KEYCODE_ENTER, AndroidKeyEvent.KEYCODE_NUMPAD_ENTER -> VimKey.Enter
        AndroidKeyEvent.KEYCODE_DEL -> VimKey.Backspace
        AndroidKeyEvent.KEYCODE_FORWARD_DEL -> VimKey.Delete
        AndroidKeyEvent.KEYCODE_TAB -> if (shift) VimKey.ShiftTab else VimKey.Tab
        AndroidKeyEvent.KEYCODE_DPAD_LEFT -> VimKey.Left
        AndroidKeyEvent.KEYCODE_DPAD_RIGHT -> VimKey.Right
        AndroidKeyEvent.KEYCODE_DPAD_UP -> VimKey.Up
        AndroidKeyEvent.KEYCODE_DPAD_DOWN -> VimKey.Down
        AndroidKeyEvent.KEYCODE_MOVE_HOME -> VimKey.Home
        AndroidKeyEvent.KEYCODE_MOVE_END -> VimKey.End
        AndroidKeyEvent.KEYCODE_PAGE_UP -> VimKey.PageUp
        AndroidKeyEvent.KEYCODE_PAGE_DOWN -> VimKey.PageDown

        // Ignore standalone modifier presses
        AndroidKeyEvent.KEYCODE_SHIFT_LEFT,
        AndroidKeyEvent.KEYCODE_SHIFT_RIGHT,
        AndroidKeyEvent.KEYCODE_CTRL_LEFT,
        AndroidKeyEvent.KEYCODE_CTRL_RIGHT,
        AndroidKeyEvent.KEYCODE_ALT_LEFT,
        AndroidKeyEvent.KEYCODE_ALT_RIGHT,
        AndroidKeyEvent.KEYCODE_META_LEFT,
        AndroidKeyEvent.KEYCODE_META_RIGHT,
        AndroidKeyEvent.KEYCODE_CAPS_LOCK, -> null

        else -> {
            if (ctrl) {
                val baseChar = resolveCtrlChar(this)
                if (baseChar != null) VimKey.CharKey(baseChar, ctrl = true, alt = alt) else null
            } else {
                val unicode = this.unicodeChar
                if (unicode > 0 && !Character.isISOControl(unicode)) {
                    VimKey.CharKey(unicode.toChar(), ctrl = false, alt = alt)
                } else {
                    null
                }
            }
        }
    }
}

private fun resolveCtrlChar(event: AndroidKeyEvent): Char? {
    val kc = event.keyCode
    if (kc in AndroidKeyEvent.KEYCODE_A..AndroidKeyEvent.KEYCODE_Z) {
        return ('a'.code + (kc - AndroidKeyEvent.KEYCODE_A)).toChar()
    }
    return when (kc) {
        AndroidKeyEvent.KEYCODE_LEFT_BRACKET -> '['
        AndroidKeyEvent.KEYCODE_RIGHT_BRACKET -> ']'
        AndroidKeyEvent.KEYCODE_BACKSLASH -> '\\'
        AndroidKeyEvent.KEYCODE_SLASH -> '/'
        else -> {
            val u = event.getUnicodeChar(0)
            if (u in 32..126) u.toChar().lowercaseChar() else null
        }
    }
}
