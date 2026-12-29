package com.itsvks.haumea.editor.history

import android.os.SystemClock

internal class EditorHistoryStore(
    private val maxEntries: Int = MAX_HISTORY_ENTRIES,
    private val coalesceMs: Long = COALESCE_WINDOW_MS,
) {

    val undoStack = ArrayDeque<EditorHistorySnap>()
    val redoStack = ArrayDeque<EditorHistorySnap>()

    var lastEditAt: Long = 0L

    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val canRedo: Boolean get() = redoStack.isNotEmpty()

    fun pushForced(snap: EditorHistorySnap) {
        undoStack.addLast(snap)
        if (undoStack.size > maxEntries) undoStack.removeFirst().snapshot.free()
        lastEditAt = 0L
        clearRedo()
    }

    fun recordUndo(
        inserted: String,
        capture: () -> EditorHistorySnap,
    ) {
        val now = SystemClock.uptimeMillis()
        if (undoStack.isEmpty() || now - lastEditAt > coalesceMs || '\n' in inserted) {
            undoStack.addLast(capture())
            if (undoStack.size > maxEntries) undoStack.removeFirst().snapshot.free()
        }
        lastEditAt = now
        clearRedo()
    }

    fun clearRedo() {
        redoStack.forEach { it.snapshot.free() }
        redoStack.clear()
    }

    fun clearAll() {
        undoStack.forEach { it.snapshot.free() }
        undoStack.clear()
        clearRedo()
        lastEditAt = 0L
    }

    companion object {
        const val MAX_HISTORY_ENTRIES = 200
        const val COALESCE_WINDOW_MS = 600L
    }
}
