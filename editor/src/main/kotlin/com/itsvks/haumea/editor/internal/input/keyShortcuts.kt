package com.itsvks.haumea.editor.internal.input

import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.Clipboard
import com.itsvks.haumea.editor.EditorState
import com.itsvks.haumea.editor.vim.VimMode
import com.itsvks.haumea.editor.vim.toVimKey
import com.itsvks.haumea.event.Copy
import com.itsvks.haumea.event.Cut
import com.itsvks.haumea.event.KeyPressed
import com.itsvks.haumea.event.Paste
import com.itsvks.haumea.util.getText
import com.itsvks.haumea.util.setText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

internal fun Modifier.editorKeyShortcuts(
    state: EditorState,
    gestureFlags: GestureFlags,
    clipboard: Clipboard,
    scope: CoroutineScope,
): Modifier = onPreviewKeyEvent { event ->
    gestureFlags.ctrlHeld = event.isCtrlPressed
    gestureFlags.altHeld = event.isAltPressed

    if (state.dispatchKeyInterceptors(event)) return@onPreviewKeyEvent true
    if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false

    if (state.isVimEnabled) {
        val vimKey = event.toVimKey()
        if (vimKey != null && state.vimEngine.handleKey(vimKey)) return@onPreviewKeyEvent true
        // In non-Insert Vim modes, do not let default editor shortcuts hijack keys
        if (state.vimEngine.mode != VimMode.Insert) return@onPreviewKeyEvent false
    }

    val shift = event.isShiftPressed
    val ctrl = event.isCtrlPressed
    val alt = event.isAltPressed

    if (state.hasEventListeners) {
        state.emit(KeyPressed(event.nativeKeyEvent.keyCode, ctrl, shift))
    }

    when {
        event.key == Key.Escape -> {
            if (state.hasMultipleCursors ||
                state.columnSelectionMode ||
                state.isSnippetActive ||
                state.isLinkedEditingActive ||
                state.completions.isNotEmpty() ||
                state.inlineCompletion != null ||
                state.hoverInfo != null ||
                state.signatureHelp != null ||
                state.codeActions.isNotEmpty() ||
                state.activeLinkMenu != null ||
                state.textMenuVisible
            ) {
                state.clearExtraCursors()
                state.setColumnSelectionMode(false)
                state.exitSnippet()
                state.clearLinkedEditing()
                state.dismissPopups()
                true
            } else {
                false
            }
        }

        state.completions.isNotEmpty() && event.key == Key.DirectionDown -> {
            state.selectNextCompletion()
            true
        }

        state.completions.isNotEmpty() && event.key == Key.DirectionUp -> {
            state.selectPreviousCompletion()
            true
        }

        state.completions.isNotEmpty() && (event.key == Key.Enter || event.key == Key.Tab) -> {
            state.acceptCompletion()
        }

        state.inlineCompletion != null && event.key == Key.Tab && !shift && !ctrl -> {
            state.acceptInlineCompletion()
        }

        ctrl && event.key == Key.Z -> {
            if (shift) state.redo() else state.undo()
            true
        }

        ctrl && event.key == Key.Y -> {
            state.redo()
            true
        }

        ctrl && event.key == Key.A -> {
            state.selectAll()
            true
        }

        ctrl && !shift && event.key == Key.W -> {
            state.expandSelection()
            true
        }

        ctrl && shift && event.key == Key.W -> {
            state.shrinkSelection()
            true
        }

        ctrl && !shift && event.key == Key.D -> {
            state.duplicateLine()
            true
        }

        ctrl && shift && event.key == Key.K -> {
            state.deleteLine()
            true
        }

        ctrl && event.key == Key.Slash -> {
            state.toggleLineComment()
            true
        }

        alt && !ctrl && !shift && event.key == Key.J -> {
            state.addNextOccurrence()
            true
        }

        alt && !ctrl && shift && event.key == Key.J -> {
            state.selectAllOccurrences()
            true
        }

        ctrl && alt && event.key == Key.DirectionUp -> {
            state.addCursorAbove()
            true
        }

        ctrl && alt && event.key == Key.DirectionDown -> {
            state.addCursorBelow()
            true
        }

        shift && alt && !ctrl && event.key == Key.DirectionUp -> {
            state.extendColumnSelectionVertically(-1)
            true
        }

        shift && alt && !ctrl && event.key == Key.DirectionDown -> {
            state.extendColumnSelectionVertically(1)
            true
        }

        alt && event.key == Key.DirectionUp -> {
            state.moveLineUp()
            true
        }

        alt && event.key == Key.DirectionDown -> {
            state.moveLineDown()
            true
        }

        ctrl && event.key == Key.C -> {
            if (state.hasSelection) {
                val copied = state.selectedText()
                scope.launch { clipboard.setText(copied) }
                state.emitEvent { Copy(copied) }
            }
            true
        }

        ctrl && event.key == Key.X -> {
            if (!state.readOnly && state.hasSelection) {
                val cut = state.selectedText()
                scope.launch { clipboard.setText(cut) }
                state.insert("")
                state.emitEvent { Cut(cut) }
            }
            true
        }

        ctrl && event.key == Key.V -> {
            if (!state.readOnly) {
                scope.launch {
                    val pasted = clipboard.getText()
                    if (pasted != null && !state.readOnly) {
                        state.insert(pasted)
                        state.emitEvent { Paste(pasted) }
                    }
                }
            }
            true
        }

        event.key == Key.DirectionLeft -> {
            if (ctrl) state.moveWordHorizontal(false, shift) else state.moveHorizontal(false, shift)
            true
        }

        event.key == Key.DirectionRight -> {
            if (ctrl && !shift && state.inlineCompletion != null) {
                state.acceptInlineCompletionWord()
            } else if (ctrl) {
                state.moveWordHorizontal(true, shift)
            } else {
                state.moveHorizontal(true, shift)
            }
            true
        }

        event.key == Key.DirectionUp -> {
            state.moveVertical(-1, shift)
            true
        }

        event.key == Key.DirectionDown -> {
            state.moveVertical(1, shift)
            true
        }

        event.key == Key.MoveHome -> {
            if (ctrl) state.moveToDocumentEdge(false, shift) else state.moveToLineEdge(false, shift)
            true
        }

        event.key == Key.MoveEnd -> {
            if (ctrl) state.moveToDocumentEdge(true, shift) else state.moveToLineEdge(true, shift)
            true
        }

        event.key == Key.PageUp -> {
            state.movePage(false, shift)
            true
        }

        event.key == Key.PageDown -> {
            state.movePage(true, shift)
            true
        }

        event.key == Key.Tab -> {
            when {
                state.isSnippetActive -> if (shift) state.previousSnippetStop() else state.nextSnippetStop()
                shift -> state.unindentSelection()
                else -> state.indentSelection()
            }
            true
        }

        else -> false
    }
}
