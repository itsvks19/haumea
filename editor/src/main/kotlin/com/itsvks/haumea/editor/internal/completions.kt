package com.itsvks.haumea.editor.internal

import com.itsvks.haumea.editor.EditorState
import com.itsvks.haumea.event.HoverRequest
import com.itsvks.haumea.language.CodeAction
import com.itsvks.haumea.language.completion.CompletionItem
import com.itsvks.haumea.language.completion.InsertTextFormat
import com.itsvks.haumea.language.hover.HoverSource
import com.itsvks.haumea.text.TextPosition

internal fun EditorState.showCompletionsImpl(items: List<CompletionItem>) {
    rawCompletions = items
    completionPrefix = if (items.isEmpty()) "" else prefixBeforeCursor()
    completions = items
    activeCompletionIndex = 0
}

internal fun EditorState.dismissCompletionsImpl() {
    if (completions.isEmpty() && rawCompletions.isEmpty()) return

    rawCompletions = emptyList()
    completionPrefix = ""
    completions = emptyList()
    activeCompletionIndex = 0
}

internal fun EditorState.acceptCompletionImpl(item: CompletionItem?): Boolean {
    (
        val insertText,
        val range = replaceRange,
        val insertTextFormat
    ) = item ?: completions.getOrNull(activeCompletionIndex) ?: return false

    acceptingCompletion = true
    try {
        val [start, end] = if (range != null) {
            val startOff = buffer.lineStart(range.startLine.coerceIn(0, lineCount - 1)) + range.startColumn
            val endOff = buffer.lineStart(range.endLine.coerceIn(0, lineCount - 1)) + range.endColumn
            startOff to endOff
        } else {
            // replace the identifier prefix immediately before the caret
            val line = buffer.lineOf(selStart)
            val lineStart = buffer.lineStart(line)
            val col = (selStart - lineStart).coerceAtLeast(0)
            val text = buffer.line(line)
            var prefixStart = col
            while (prefixStart > 0 && text[prefixStart - 1].isIdentifierChar()) prefixStart--
            (lineStart + prefixStart) to selEnd
        }
        if (insertTextFormat == InsertTextFormat.Snippet) {
            insertSnippet(insertText, start, end)
        } else {
            replace(start, end, insertText)
        }
    } finally {
        acceptingCompletion = false
    }
    dismissCompletions()
    return true
}

internal fun EditorState.requestHoverAtOffsetImpl(offset: Int, source: HoverSource) {
    if (!hasEventListeners) return
    val clamped = offset.coerceIn(0, length)
    val line = buffer.lineOf(clamped)
    val col = clamped - buffer.lineStart(line)
    val screenPos = screenPositionForDocumentOffset(clamped) ?: caretPopupAnchor
    emit(HoverRequest(TextPosition(line, col), clamped, screenPos, source))
}

internal fun EditorState.showCodeActionsImpl(actions: List<CodeAction>, showPopup: Boolean) {
    codeActions = actions
    codeActionsPopupVisible = actions.isNotEmpty() && showPopup
}

internal fun EditorState.toggleCodeActionsPopupImpl(): Boolean {
    if (codeActions.isEmpty()) {
        codeActionsPopupVisible = false
        return false
    }
    codeActionsPopupVisible = !codeActionsPopupVisible
    return codeActionsPopupVisible
}
