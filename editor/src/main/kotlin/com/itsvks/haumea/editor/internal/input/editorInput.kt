package com.itsvks.haumea.editor.internal.input

import android.os.Build
import android.text.InputType
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.view.inputmethod.SurroundingText
import androidx.annotation.RequiresApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusEventModifierNode
import androidx.compose.ui.focus.FocusState
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.PlatformTextInputModifierNode
import androidx.compose.ui.platform.establishTextInputSession
import com.itsvks.haumea.editor.EditorState
import com.itsvks.haumea.editor.vim.VimMode
import com.itsvks.haumea.editor.vim.toVimKey
import com.itsvks.haumea.event.KeyPressed
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.min
import androidx.compose.ui.input.key.KeyEvent as ComposeKeyEvent

internal fun Modifier.editorInput(
    state: EditorState,
    readOnly: Boolean,
): Modifier = this then EditorInputElement(state, readOnly)

private data class EditorInputElement(
    val state: EditorState,
    val readOnly: Boolean,
) : ModifierNodeElement<EditorInputNode>() {
    override fun create() = EditorInputNode(state, readOnly)

    override fun InspectorInfo.inspectableProperties() {
        name = "editorInput"
        properties["readOnly"] = readOnly
    }

    override fun update(node: EditorInputNode) {
        val stateChanged = node.state !== state
        val readOnlyChanged = node.readOnly != readOnly
        node.state = state
        node.readOnly = readOnly
        if (stateChanged || readOnlyChanged) {
            node.onInputConfigChanged(restartIfActive = stateChanged)
        }
    }
}

internal class EditorInputNode(
    var state: EditorState,
    var readOnly: Boolean,
) : Modifier.Node(),
    PlatformTextInputModifierNode,
    FocusEventModifierNode,
    CompositionLocalConsumerModifierNode {

    private var job: Job? = null
    private var isFocused: Boolean = false

    override fun onFocusEvent(focusState: FocusState) {
        isFocused = focusState.isFocused
        if (!isFocused) {
            job?.cancel()
            job = null
            return
        }
        if (readOnly || state.readOnly) {
            job?.cancel()
            job = null
            currentValueOf(LocalSoftwareKeyboardController)?.hide()
            return
        }
        startInputSession(showKeyboard = true)
    }

    internal fun onInputConfigChanged(restartIfActive: Boolean) {
        if (!isFocused) return
        if (readOnly || state.readOnly) {
            job?.cancel()
            job = null
            currentValueOf(LocalSoftwareKeyboardController)?.hide()
        } else if (restartIfActive || job == null || job?.isActive != true) {
            startInputSession(showKeyboard = false)
        }
    }

    private fun startInputSession(showKeyboard: Boolean) {
        job?.cancel()
        job = coroutineScope.launch {
            if (showKeyboard) {
                currentValueOf(LocalSoftwareKeyboardController)?.show()
            }
            establishTextInputSession {
                val editorState = state
                val inputMethodManager = view.context.getSystemService(InputMethodManager::class.java)
                editorState.imeSync = {
                    inputMethodManager.updateSelection(
                        view,
                        editorState.selStart,
                        editorState.selEnd,
                        editorState.composingStart,
                        editorState.composingEnd,
                    )
                }

                try {
                    startInputMethod { outAttrs ->
                        outAttrs.inputType = InputType.TYPE_CLASS_TEXT or
                                InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                                InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS

                        outAttrs.imeOptions = EditorInfo.IME_FLAG_NO_FULLSCREEN or
                                EditorInfo.IME_FLAG_NO_EXTRACT_UI or
                                EditorInfo.IME_ACTION_NONE

                        outAttrs.initialSelStart = editorState.selStart
                        outAttrs.initialSelEnd = editorState.selEnd

                        EditorInputConnection(view, editorState)
                    }
                } finally {
                    editorState.imeSync = null
                }
            }
        }
    }
}

internal class EditorInputConnection(
    view: View,
    private val state: EditorState,
) : BaseInputConnection(view, true) {

    override fun beginBatchEdit() = true
    override fun endBatchEdit() = true

    override fun commitText(text: CharSequence, newCursorPosition: Int): Boolean {
        val value = text.toString()
        if (state.keyInterceptors.isNotEmpty() && state.dispatchCommitTextInterceptors(value)) {
            return true
        }
        if (state.isVimEnabled) {
            if (state.vimEngine.handleCommitText(value)) return true
        }
        state.imeCommit(value, newCursorPosition, composing = false)
        return true
    }

    override fun setComposingText(text: CharSequence, newCursorPosition: Int): Boolean {
        val value = text.toString()
        if (state.isVimEnabled && state.vimEngine.mode != VimMode.Insert) {
            if (value.isNotEmpty()) state.vimEngine.handleCommitText(value)
            state.imeFinishComposing()
            return true
        }
        state.imeCommit(value, newCursorPosition, composing = true)
        return true
    }

    override fun setComposingRegion(start: Int, end: Int): Boolean {
        if (state.isVimEnabled && state.vimEngine.mode != VimMode.Insert) {
            return true
        }
        state.imeSetComposingRegion(start, end)
        return true
    }

    override fun finishComposingText(): Boolean {
        state.imeFinishComposing()
        return true
    }

    override fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean {
        val before = beforeLength.coerceAtLeast(0)
        val after = afterLength.coerceAtLeast(0)
        if (state.isVimEnabled) {
            if (state.vimEngine.handleDeleteSurrounding(before, after)) return true
        }
        state.imeDeleteSurrounding(before, after)
        return true
    }

    override fun deleteSurroundingTextInCodePoints(before: Int, after: Int): Boolean {
        val beforeCodePoints = before.coerceAtLeast(0)
        val afterCodePoints = after.coerceAtLeast(0)
        val beforeUnits = if (beforeCodePoints == 0 || state.selStart == 0) {
            0
        } else {
            val probeStart = max(0, state.selStart - beforeCodePoints * 2)
            val slice = state.buffer.substring(probeStart, state.selStart)
            countUtf16UnitsBefore(slice, beforeCodePoints)
        }
        val afterUnits = if (afterCodePoints == 0 || state.selEnd >= state.length) {
            0
        } else {
            val probeEnd = min(state.length, state.selEnd + afterCodePoints * 2)
            val slice = state.buffer.substring(state.selEnd, probeEnd)
            countUtf16UnitsAfter(slice, afterCodePoints)
        }
        return deleteSurroundingText(beforeUnits, afterUnits)
    }

    override fun setSelection(start: Int, end: Int): Boolean {
        state.anchor = start.coerceIn(0, state.length)
        state.moveCursorTo(end, extend = true)
        return true
    }

    override fun getTextBeforeCursor(n: Int, flags: Int): CharSequence {
        if (n <= 0 || state.selStart == 0) return ""
        var from = max(0, state.selStart - n)
        // avoid returning an orphaned trailing low surrogate at the start of the slice
        if (from > 0 && from < state.selStart) {
            val first = state.buffer.substring(from, from + 1)[0]
            if (first.isLowSurrogate()) from = max(0, from - 1)
        }
        return state.buffer.substring(from, state.selStart)
    }

    override fun getTextAfterCursor(n: Int, flags: Int): CharSequence {
        if (n <= 0 || state.selEnd >= state.length) return ""
        var to = min(state.length, state.selEnd + n)
        // avoid returning an orphaned leading high surrogate at the end of the slice
        if (to < state.length && to > state.selEnd) {
            val last = state.buffer.substring(to - 1, to)[0]
            if (last.isHighSurrogate()) to = min(state.length, to + 1)
        }
        return state.buffer.substring(state.selEnd, to)
    }

    override fun getSelectedText(flags: Int): CharSequence? =
        if (state.hasSelection) state.selectedText() else null

    @RequiresApi(Build.VERSION_CODES.S)
    override fun getSurroundingText(before: Int, after: Int, flags: Int): SurroundingText {
        var from = max(0, state.selStart - before.coerceAtLeast(0))
        if (from > 0 && from < state.selStart && state.buffer.substring(from, from + 1)[0].isLowSurrogate()) {
            from = max(0, from - 1)
        }
        var to = min(state.length, state.selEnd + after.coerceAtLeast(0))
        if (to < state.length && to > state.selEnd && state.buffer.substring(to - 1, to)[0].isHighSurrogate()) {
            to = min(state.length, to + 1)
        }
        return SurroundingText(state.buffer.substring(from, to), state.selStart - from, state.selEnd - from, from)
    }

    override fun getCursorCapsMode(reqModes: Int) = 0

    override fun performEditorAction(editorAction: Int): Boolean {
        if (state.isVimEnabled) {
            if (state.vimEngine.handleEditorAction()) return true
        }
        if (state.completions.isNotEmpty()) {
            state.acceptCompletion()
        } else {
            state.newline()
        }
        return true
    }

    override fun sendKeyEvent(event: KeyEvent): Boolean {
        if (state.keyInterceptors.isNotEmpty() && state.dispatchKeyInterceptors(ComposeKeyEvent(event))) {
            return true
        }
        if (event.action != KeyEvent.ACTION_DOWN) return true

        if (state.isVimEnabled) {
            val vimKey = event.toVimKey()
            if (vimKey != null && state.vimEngine.handleKey(vimKey)) return true
        }

        val shift = event.isShiftPressed
        val ctrl = event.isCtrlPressed
        if (state.hasEventListeners) {
            state.emit(KeyPressed(event.keyCode, ctrl, shift))
        }

        when (event.keyCode) {
            KeyEvent.KEYCODE_DEL -> state.deleteBackward()
            KeyEvent.KEYCODE_FORWARD_DEL -> state.deleteForward()
            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                if (state.completions.isNotEmpty()) state.acceptCompletion() else state.newline()
            }

            KeyEvent.KEYCODE_DPAD_LEFT -> {
                if (ctrl) state.moveWordHorizontal(false, shift) else state.moveHorizontal(false, shift)
            }

            KeyEvent.KEYCODE_DPAD_RIGHT -> {
                if (ctrl) state.moveWordHorizontal(true, shift) else state.moveHorizontal(true, shift)
            }

            KeyEvent.KEYCODE_DPAD_UP -> {
                if (state.completions.isNotEmpty()) state.selectPreviousCompletion() else state.moveVertical(-1, shift)
            }

            KeyEvent.KEYCODE_DPAD_DOWN -> {
                if (state.completions.isNotEmpty()) state.selectNextCompletion() else state.moveVertical(1, shift)
            }

            KeyEvent.KEYCODE_MOVE_HOME -> {
                if (ctrl) state.moveToDocumentEdge(false, shift) else state.moveToLineEdge(false, shift)
            }

            KeyEvent.KEYCODE_MOVE_END -> {
                if (ctrl) state.moveToDocumentEdge(true, shift) else state.moveToLineEdge(true, shift)
            }

            KeyEvent.KEYCODE_PAGE_UP -> state.movePage(false, shift)
            KeyEvent.KEYCODE_PAGE_DOWN -> state.movePage(true, shift)
            KeyEvent.KEYCODE_TAB -> {
                when {
                    state.isSnippetActive -> if (shift) state.previousSnippetStop() else state.nextSnippetStop()
                    shift -> state.unindentSelection()
                    state.inlineCompletion != null -> state.acceptInlineCompletion()
                    else -> state.indentSelection()
                }
            }

            KeyEvent.KEYCODE_ESCAPE -> {
                state.exitSnippet()
                state.clearLinkedEditing()
                state.dismissPopups()
            }

            else -> {
                val charCode = event.unicodeChar
                if (charCode > 0 && !ctrl) state.typeText(String(Character.toChars(charCode)))
            }
        }
        return true
    }
}

/**
 * Returns how many UTF-16 code units from the end of [slice] correspond to [codePoints] Unicode
 * code points.
 */
internal fun countUtf16UnitsBefore(slice: CharSequence, codePoints: Int): Int {
    if (codePoints <= 0 || slice.isEmpty()) return 0
    var index = slice.length
    var remaining = codePoints
    while (index > 0 && remaining > 0) {
        val codePoint = Character.codePointBefore(slice, index)
        index -= Character.charCount(codePoint)
        remaining--
    }
    return slice.length - index
}

/**
 * Returns how many UTF-16 code units from the start of [slice] correspond to [codePoints] Unicode
 * code points.
 */
internal fun countUtf16UnitsAfter(slice: CharSequence, codePoints: Int): Int {
    if (codePoints <= 0 || slice.isEmpty()) return 0
    var index = 0
    var remaining = codePoints
    while (index < slice.length && remaining > 0) {
        val codePoint = Character.codePointAt(slice, index)
        index += Character.charCount(codePoint)
        remaining--
    }
    return index
}
