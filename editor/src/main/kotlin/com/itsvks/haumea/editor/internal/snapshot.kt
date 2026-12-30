package com.itsvks.haumea.editor.internal

import com.itsvks.haumea.editor.EditorState
import com.itsvks.haumea.editor.history.EditorHistorySnap
import com.itsvks.haumea.editor.snapshot.EditorSessionSnapshot
import com.itsvks.haumea.editor.snapshot.UndoEntrySnapshot
import com.itsvks.haumea.event.TextChanged
import com.itsvks.haumea.language.Language
import com.itsvks.haumea.text.Buffer
import com.itsvks.haumea.text.BufferSnapshot

private const val DEFAULT_MAX_UNDO_ENTRIES = 20
private const val DEFAULT_MAX_UNDO_BYTES = 512 * 1024

internal fun serializeHistoryStack(
    stack: ArrayDeque<EditorHistorySnap>,
    maxEntries: Int,
    maxBytes: Int,
    readSnapshotText: (BufferSnapshot) -> String,
): List<UndoEntrySnapshot> {
    if (stack.isEmpty() || maxEntries <= 0 || maxBytes <= 0) return emptyList()
    val collected = ArrayList<UndoEntrySnapshot>(minOf(stack.size, maxEntries))
    var totalChars = 0

    // walk newest-first so we preserve the most recent edits when capped by count/bytes
    for (i in stack.lastIndex downTo 0) {
        if (collected.size >= maxEntries) break
        val entry = stack[i]
        val text = readSnapshotText(entry.snapshot)
        if (collected.isNotEmpty() && totalChars + text.length > maxBytes) break
        if (totalChars + text.length > maxBytes) break

        totalChars += text.length
        collected.add(
            UndoEntrySnapshot(
                text = text,
                cursor = entry.cursor,
                anchor = entry.anchor,
                revision = entry.revision,
                extraCursors = entry.extraCursors,
                lineEnding = entry.lineEnding,
            ),
        )
    }
    collected.reverse()
    return collected
}

private fun readBufferSnapshotUtf8(snapshot: BufferSnapshot): String {
    if (!snapshot.isValid) return ""

    val out = StringBuilder()
    var byteOff = 0L
    val chunkSize = 64 * 1024
    while (true) {
        val chunk = snapshot.readChunk(byteOff, chunkSize)
        if (chunk.isEmpty()) break
        out.append(String(chunk, Charsets.UTF_8))
        byteOff += chunk.size
    }

    return out.toString()
}

private fun buildHistorySnap(
    entry: UndoEntrySnapshot,
    language: Language,
): EditorHistorySnap {
    val temp = Buffer(entry.text, language, parseNow = false)
    val snap = temp.use { temp ->
        temp.snapshot()
    }

    return EditorHistorySnap(
        snapshot = snap,
        cursor = entry.cursor.coerceIn(0, entry.text.length),
        anchor = entry.anchor.coerceIn(0, entry.text.length),
        revision = entry.revision,
        extraCursors = entry.extraCursors,
        lineEnding = entry.lineEnding,
    )
}

internal fun EditorState.captureSessionSnapshotImpl(
    includeText: Boolean,
    maxUndoEntries: Int,
    maxUndoBytes: Int,
): EditorSessionSnapshot {
    val undoBudget = maxUndoBytes.coerceAtLeast(0)
    val undoList = serializeHistoryStack(history.undoStack, maxUndoEntries, undoBudget, ::readBufferSnapshotUtf8)
    val remainingBytes = (undoBudget - undoList.sumOf { it.text.length }).coerceAtLeast(0)
    val redoList = serializeHistoryStack(history.redoStack, maxUndoEntries, remainingBytes, ::readBufferSnapshotUtf8)
    val collapsed = if (collapsedStarts.isEmpty()) emptyList() else collapsedStarts.sorted()
    val docText = if (includeText) buffer.substring(0, length) else null

    return EditorSessionSnapshot(
        languageId = language.id,
        readOnly = readOnly,
        lineEnding = lineEnding,
        cursor = cursor,
        anchor = anchor,
        extraCursors = extraCursors,
        scrollX = scrollX,
        scrollY = scrollY,
        revision = revision,
        collapsedFoldLines = collapsed,
        settings = settings,
        text = docText,
        undoStack = undoList,
        redoStack = redoList,
    )
}

internal fun EditorState.restoreSessionSnapshotImpl(
    snapshot: EditorSessionSnapshot,
    restoreSettings: Boolean,
    restoreHistory: Boolean,
) {
    if (closed) return

    val targetLang = Language(snapshot.languageId)
    if (restoreSettings) {
        updateSettings(snapshot.settings)
    }
    if (snapshot.text != null) {
        val oldLen = length
        cancelActiveParse()
        foldJob?.cancel()
        foldJob = null
        val newBuf = Buffer(
            text = snapshot.text,
            language = targetLang,
            parseNow = !targetLang.isPlainText && snapshot.text.length <= EditorState.SYNC_PARSE_LIMIT
        )
        val oldBuf = buffer
        buffer = newBuf
        oldBuf.close()
        language = targetLang
        length = buffer.length
        lineCount = buffer.lineCount
        textVersion++
        invalidateLayouts()
        if (buffer.hasGrammar && snapshot.text.length > EditorState.SYNC_PARSE_LIMIT) {
            scheduleAsyncParse()
        } else if (buffer.hasGrammar && settings.autoFoldEnabled && !useLspFolds) {
            refreshAutoFolds()
        }
        if (hasEventListeners) {
            emit(TextChanged(0, oldLen, snapshot.text, lineCount))
        }
    } else if (language != targetLang) {
        setLanguage(targetLang)
    }

    readOnly = snapshot.readOnly
    lineEnding = snapshot.lineEnding
    revision = snapshot.revision

    if (restoreHistory) {
        clearUndo()
        for (entry in snapshot.undoStack) {
            history.undoStack.addLast(buildHistorySnap(entry, language))
        }
        for (entry in snapshot.redoStack) {
            history.redoStack.addLast(buildHistorySnap(entry, language))
        }
        syncHistoryFlags()
    }

    collapsedStarts.clear()
    for (ln in snapshot.collapsedFoldLines) {
        if (ln in 0 until lineCount && foldRangeAt(ln) != null) {
            collapsedStarts.add(ln)
        }
    }
    rebuildHiddenRanges()
    resetVisualIndex(lineCount)

    cursor = snapshot.cursor.coerceIn(0, length)
    anchor = snapshot.anchor.coerceIn(0, length)
    extraCursors = snapshot.extraCursors.map {
        it.copy(
            anchor = it.anchor.coerceIn(0, length),
            cursor = it.cursor.coerceIn(0, length),
        )
    }
    scrollX = snapshot.scrollX.coerceAtLeast(0f)
    setScrollYD(snapshot.scrollY.toDouble().coerceAtLeast(0.0))
    clampScroll()
    version++
    touchCaret()
    imeSync?.invoke()
}

internal const val SESSION_DEFAULT_MAX_UNDO_ENTRIES = DEFAULT_MAX_UNDO_ENTRIES
internal const val SESSION_DEFAULT_MAX_UNDO_BYTES = DEFAULT_MAX_UNDO_BYTES
