package com.itsvks.haumea.editor.internal.input

import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.Clipboard
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.copyText
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.cutText
import androidx.compose.ui.semantics.editableText
import androidx.compose.ui.semantics.insertTextAtCursor
import androidx.compose.ui.semantics.isEditable
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.pasteText
import androidx.compose.ui.semantics.scrollBy
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setSelection
import androidx.compose.ui.semantics.setText
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.textSelectionRange
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import com.itsvks.haumea.editor.EditorState
import com.itsvks.haumea.editor.internal.computeSemanticsWindow
import com.itsvks.haumea.editor.internal.defaultLineCommentPrefix
import com.itsvks.haumea.editor.internal.foldRangeCount
import com.itsvks.haumea.editor.internal.formatSemanticsStateDescription
import com.itsvks.haumea.editor.internal.maxScrollXPx
import com.itsvks.haumea.editor.internal.maxScrollYPxD
import com.itsvks.haumea.editor.internal.toDocumentOffset
import com.itsvks.haumea.editor.internal.toRelativeRange
import com.itsvks.haumea.event.Copy
import com.itsvks.haumea.event.Cut
import com.itsvks.haumea.event.Paste
import com.itsvks.haumea.util.getText
import com.itsvks.haumea.util.setText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.math.abs
import androidx.compose.ui.semantics.focused as semanticsFocused

internal fun Modifier.editorSemantics(
    state: EditorState,
    focused: Boolean,
    contentDescription: String?,
    focus: FocusRequester,
    clipboard: Clipboard,
    scope: CoroutineScope,
): Modifier = semantics {
    if (state.buffer.isClosed) return@semantics

    val revision = state.revision
    val foldVersion = state.foldVersion
    val diagnosticsVersion = state.diagnosticsVersion
    val docCursor = state.cursor
    val docAnchor = state.anchor
    val docLength = state.length
    val readOnly = state.readOnly
    val label = contentDescription ?: if (state.language.isPlainText) {
        "Code editor"
    } else {
        "${state.language.id} code editor"
    }
    this.contentDescription = label

    val caretLine = state.buffer.lineOf(docCursor)
    val lineStart = state.buffer.lineStart(caretLine)
    val caretColumn = (docCursor - lineStart).coerceAtLeast(0)
    val lineText = state.buffer.line(caretLine)
    val selectionLength = abs(docCursor - docAnchor)
    val foldAtLine = state.foldRangeAt(caretLine)
    val isFoldedAtLine = foldAtLine != null && state.isFolded(caretLine)
    val lineDiagnostics = state.diagnosticsOnLine(caretLine)

    this.stateDescription = formatSemanticsStateDescription(
        line = caretLine,
        column = caretColumn,
        selectionLength = selectionLength,
        extraCursorCount = state.extraCursors.size,
        readOnly = readOnly,
        foldRange = foldAtLine,
        isFolded = isFoldedAtLine,
        lineDiagnostics = lineDiagnostics,
        lineText = lineText,
    )
    this.semanticsFocused = focused
    this.isEditable = !readOnly

    val window = computeSemanticsWindow(docLength, docCursor)
    val windowText = if (window.length > 0) state.buffer.substring(window.start, window.end) else ""
    this.editableText = AnnotatedString(windowText)
    val [relAnchor, relCursor] = window.toRelativeRange(docAnchor, docCursor)
    this.textSelectionRange = TextRange(relAnchor, relCursor)

    onClick(label = "Edit code") {
        focus.requestFocus()
        true
    }

    scrollBy { x, y ->
        val maxY = state.maxScrollYPxD(state.lineHeightPx, state.viewportHeight.toFloat())
        val maxX = if (state.settings.wordWrap) {
            0f
        } else {
            state.maxScrollXPx(state.charWidthPx, state.viewportWidth - state.textStartXPx)
        }
        val oldY = state.scrollYD
        val newY = (oldY + y.toDouble()).coerceIn(0.0, maxY)
        val newX = (state.scrollX + x).coerceIn(0f, maxX)
        val moved = newY != oldY || newX != state.scrollX
        state.setScrollYD(newY)
        state.scrollX = newX
        moved
    }

    setText { newText ->
        if (state.readOnly) return@setText false
        (val start, val end) = computeSemanticsWindow(state.length, state.cursor)
        if (start == 0 && end == state.length) {
            state.setText(newText.text)
        } else {
            state.replace(start, end, newText.text)
        }
        true
    }

    insertTextAtCursor { newText ->
        if (state.readOnly) return@insertTextAtCursor false
        state.insert(newText.text)
        true
    }

    setSelection { start, end, _ ->
        val currentWindow = computeSemanticsWindow(state.length, state.cursor)
        val docStart = currentWindow.toDocumentOffset(start)
        val docEnd = currentWindow.toDocumentOffset(end)
        state.anchor = docStart
        state.moveCursorTo(docEnd, extend = docStart != docEnd)
        true
    }

    if (selectionLength > 0) {
        copyText {
            val copied = state.selectedText()
            scope.launch { clipboard.setText(copied) }
            state.anchor = state.cursor
            state.imeSync?.invoke()
            state.emitEvent { Copy(copied) }
            true
        }
        if (!readOnly) {
            cutText {
                val cut = state.selectedText()
                scope.launch { clipboard.setText(cut) }
                state.insert("")
                state.emitEvent { Cut(cut) }
                true
            }
        }
    }

    if (!readOnly) {
        pasteText {
            scope.launch {
                val pasted = clipboard.getText() ?: return@launch
                if (!state.readOnly) {
                    state.insert(pasted)
                    state.emitEvent { Paste(pasted) }
                }
            }
            true
        }
    }

    val actions = ArrayList<CustomAccessibilityAction>(14)
    if (caretLine > 0) {
        actions.add(
            CustomAccessibilityAction("Previous line") {
                state.moveVertical(-1, extend = false)
                true
            },
        )
    }
    if (caretLine < state.lineCount - 1) {
        actions.add(
            CustomAccessibilityAction("Next line") {
                state.moveVertical(1, extend = false)
                true
            },
        )
    }
    actions.add(
        CustomAccessibilityAction("Start of line") {
            val start = state.buffer.lineStart(state.buffer.lineOf(state.cursor))
            state.moveCursorTo(start, extend = false)
            true
        },
    )
    actions.add(
        CustomAccessibilityAction("End of line") {
            val line = state.buffer.lineOf(state.cursor)
            val end = state.buffer.lineStart(line) + state.buffer.line(line).length
            state.moveCursorTo(end, extend = false)
            true
        },
    )
    if (state.allDiagnostics().isNotEmpty()) {
        actions.add(CustomAccessibilityAction("Next diagnostic") { state.nextDiagnostic() != null })
        actions.add(CustomAccessibilityAction("Previous diagnostic") { state.previousDiagnostic() != null })
    }
    if (foldAtLine != null) {
        val foldLabel = if (isFoldedAtLine) "Unfold region" else "Fold region"
        actions.add(CustomAccessibilityAction(foldLabel) { state.toggleFold(caretLine) })
    }
    if (state.foldRangeCount() > 0) {
        actions.add(
            CustomAccessibilityAction("Fold all") {
                state.foldAll()
                true
            },
        )
        actions.add(
            CustomAccessibilityAction("Unfold all") {
                state.unfoldAll()
                true
            },
        )
    }
    if (!readOnly && state.canUndo) {
        actions.add(
            CustomAccessibilityAction("Undo") {
                state.undo()
                true
            },
        )
    }
    if (!readOnly && state.canRedo) {
        actions.add(
            CustomAccessibilityAction("Redo") {
                state.redo()
                true
            },
        )
    }
    actions.add(
        CustomAccessibilityAction("Select all") {
            state.selectAll()
            true
        },
    )
    if (!readOnly) {
        actions.add(
            CustomAccessibilityAction("Duplicate line") {
                state.duplicateLine()
                true
            },
        )
        actions.add(
            CustomAccessibilityAction("Delete line") {
                state.deleteLine()
                true
            },
        )
        val hasComment = (state.lineCommentPrefix ?: defaultLineCommentPrefix(state.language.id)) != null
        if (hasComment) {
            actions.add(CustomAccessibilityAction("Toggle line comment") { state.toggleLineComment() })
        }
    }
    this.customActions = actions

    // keep snapshot reads referenced so the compiler never optimizes them away
    if (revision == Int.MIN_VALUE || foldVersion == Int.MIN_VALUE || diagnosticsVersion == Int.MIN_VALUE) {
        this.stateDescription = ""
    }
}
