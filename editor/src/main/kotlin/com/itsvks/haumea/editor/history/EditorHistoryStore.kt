package com.itsvks.haumea.editor.history

import android.os.SystemClock

internal class EditorHistoryStore(
    private val maxEntries: Int = MAX_HISTORY_ENTRIES,
    private val coalesceMs: Long = COALESCE_WINDOW_MS,
) {

    val undoStack = ArrayDeque<EditorHistorySnap>()
    val redoStack = ArrayDeque<EditorHistorySnap>()

    var lastEditAt: Long = 0L
    private var groupDepth: Int = 0
    private var groupSnapshotTaken: Boolean = false

    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val canRedo: Boolean get() = redoStack.isNotEmpty()

    fun beginGroup() {
        if (groupDepth == 0) {
            groupSnapshotTaken = false
        }
        groupDepth++
    }

    fun endGroup() {
        if (groupDepth > 0) {
            groupDepth--
            if (groupDepth == 0) {
                groupSnapshotTaken = false
                lastEditAt = 0L
            }
        }
    }

    fun pushForced(snap: EditorHistorySnap) {
        undoStack.addLast(snap)
        if (undoStack.size > maxEntries) undoStack.removeFirst().snapshot.free()
        lastEditAt = 0L
        if (groupDepth > 0) groupSnapshotTaken = true
        clearRedo()
    }

    fun recordUndo(
        inserted: String,
        capture: () -> EditorHistorySnap,
    ) {
        if (groupDepth > 0) {
            if (!groupSnapshotTaken) {
                undoStack.addLast(capture())
                if (undoStack.size > maxEntries) undoStack.removeFirst().snapshot.free()
                groupSnapshotTaken = true
            }
            lastEditAt = 0L
            clearRedo()
            return
        }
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
        groupDepth = 0
        groupSnapshotTaken = false
    }

    companion object {
        const val MAX_HISTORY_ENTRIES = 200
        const val COALESCE_WINDOW_MS = 600L
    }
}
