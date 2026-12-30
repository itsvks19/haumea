package com.itsvks.haumea.editor.internal

import androidx.core.util.isNotEmpty
import com.itsvks.haumea.editor.EditorState
import com.itsvks.haumea.editor.history.AnnotationSnap
import com.itsvks.haumea.editor.history.EditorHistorySnap
import com.itsvks.haumea.event.SelectionChanged
import com.itsvks.haumea.event.TextChanged
import com.itsvks.haumea.text.BufferSnapshot
import com.itsvks.haumea.text.Cursor
import com.itsvks.haumea.text.mergeWithPrimary
import com.itsvks.haumea.util.copySparseOrNull
import com.itsvks.haumea.util.restoreSparse

private fun EditorState.captureAnnotationsOrNull(): AnnotationSnap? {
    val hasDiags = diagnosticsByLine.isNotEmpty()
    val hasGutter = gutterMarkersByLine.isNotEmpty()
    val hasLenses = codeLensByLine.isNotEmpty()
    // Auto-folds are derived from the syntax tree and never need cloning into undo snapshots.
    val hasFolds = useLspFolds || collapsedStarts.isNotEmpty()

    if (!hasDiags && !hasGutter && !hasLenses && !hasFolds) return null

    return AnnotationSnap(
        diagnostics = copySparseOrNull(diagnosticsByLine),
        allDiagnostics = allDiagnosticsList,
        gutterMarkers = copySparseOrNull(gutterMarkersByLine),
        codeLenses = copySparseOrNull(codeLensByLine),
        folds = if (useLspFolds) copySparseOrNull(foldMap) else null,
        collapsedStarts = if (collapsedStarts.isEmpty()) null else HashSet(collapsedStarts),
        useLspFolds = useLspFolds,
    )
}

internal fun EditorState.captureSnap(snapshot: BufferSnapshot = buffer.snapshot()): EditorHistorySnap =
    EditorHistorySnap(snapshot, cursor, anchor, revision, extraCursors, lineEnding, captureAnnotationsOrNull())

private fun EditorState.restoreAnnotations(snap: AnnotationSnap?) {
    restoreSparse(diagnosticsByLine, snap?.diagnostics)
    allDiagnosticsList = snap?.allDiagnostics ?: emptyList()
    restoreSparse(gutterMarkersByLine, snap?.gutterMarkers)
    refreshGutterFlags()
    restoreSparse(codeLensByLine, snap?.codeLenses)
    useLspFolds = snap?.useLspFolds ?: false
    restoreSparse(foldMap, snap?.folds)
    rebuildRegionFoldIndex()
    collapsedStarts.clear()
    snap?.collapsedStarts?.let { collapsedStarts.addAll(it) }
}

internal fun EditorState.syncHistoryFlags() {
    canUndo = history.canUndo
    canRedo = history.canRedo
}

internal fun EditorState.recordUndo(inserted: String) {
    history.recordUndo(inserted, ::captureSnap)
    syncHistoryFlags()
}

internal fun EditorState.clearUndo() {
    history.clearAll()
    syncHistoryFlags()
}

internal fun EditorState.swapHistory(
    from: ArrayDeque<EditorHistorySnap>,
    to: ArrayDeque<EditorHistorySnap>,
): Boolean {
    val s = from.removeLastOrNull() ?: return false
    to.addLast(captureSnap())
    syncHistoryFlags()
    val oldLen = length
    val hasGrammar = buffer.hasGrammar
    val parseNow = hasGrammar && length <= EditorState.SYNC_PARSE_LIMIT
    revision = s.revision
    lineEnding = s.lineEnding
    textVersion++
    val syntaxReady = buffer.restore(s.snapshot, parseNow)
    length = buffer.length
    lineCount = buffer.lineCount
    restoreAnnotations(s.annotations)
    invalidateLayouts()
    if (hasGrammar && syntaxReady && settings.autoFoldEnabled && !useLspFolds && s.annotations?.folds == null) {
        refreshAutoFolds()
    } else if (foldRangeCount() > 0 || collapsedStarts.isNotEmpty()) {
        rebuildHiddenRanges()
    }
    resetVisualIndex(lineCount)
    val [mergedPrimary, mergedExtras] = s.extraCursors.mergeWithPrimary(
        Cursor(s.anchor, s.cursor),
        length,
    )
    cursor = mergedPrimary.cursor
    anchor = mergedPrimary.anchor
    extraCursors = mergedExtras
    clearLinkedEditing()
    revealLine(buffer.lineOf(cursor))

    history.lastEditAt = 0L
    dismissInlineCompletion()
    dismissCompletions()
    version++; touchCaret()
    if (hasGrammar && !syntaxReady) {
        scheduleAsyncParse()
    }
    if (hasEventListeners) {
        emit(TextChanged(0, oldLen, "", lineCount))
        val cLine = buffer.lineOf(cursor)
        emit(SelectionChanged(selStart, selEnd, cLine, cursor - buffer.lineStart(cLine)))
    }
    if (searchState.isActive) {
        scheduleAsyncSearch(
            query = searchState.query,
            options = searchState.options,
            selectFirst = false,
            fromOffset = cursor,
            debounceMs = 0L,
        )
    }
    scheduleVcsDiff(debounceMs = 0L)
    imeSync?.invoke()
    return true
}
