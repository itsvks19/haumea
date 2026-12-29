package com.itsvks.haumea.editor.input

import androidx.compose.ui.input.key.KeyEvent
import com.itsvks.haumea.editor.EditorState

/**
 * Intercepts key and text events before built-in shortcuts and IME dispatch.
 * Register via [EditorState.addKeyInterceptor]. Return `true` from any method to consume the
 * event and skip default editor handling.
 */
interface EditorKeyInterceptor {
    /**
     * Called for hardware and IME [KeyEvent]s before built-in shortcuts (`Ctrl+...`, `Esc`,
     * arrows, `Tab`). Return `true` to consume.
     */
    fun onKeyEvent(state: EditorState, event: KeyEvent): Boolean = false

    /**
     * Called for non-composing soft-keyboard text input before it modifies the buffer, covering
     * modal input on touch keyboards that do not emit [KeyEvent]s. Return `true` to consume.
     */
    fun onCommitText(state: EditorState, text: String): Boolean = false
}
