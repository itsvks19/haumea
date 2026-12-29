package com.itsvks.haumea.editor.snapshot

import androidx.compose.runtime.Immutable
import com.itsvks.haumea.editor.EditorState
import com.itsvks.haumea.editor.settings.EditorSettings
import com.itsvks.haumea.language.Language
import com.itsvks.haumea.text.Cursor
import com.itsvks.haumea.text.LineEnding
import kotlinx.serialization.Serializable


/**
 * Serializable snapshot of an editor session for process-death recovery, tab persistence,
 * and optional persistent undo/redo history.
 *
 * Leave [text] as `null` when saving document contents separately on disk, or set
 * `includeText = true` when calling `EditorState.captureSessionSnapshot(...)` for a
 * self-contained snapshot.
 *
 * @see EditorState.captureSessionSnapshot
 * @see EditorState.restoreSessionSnapshot
 */
@Immutable
@Serializable
data class EditorSessionSnapshot(
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val languageId: String = Language.PlainText.id,
    val readOnly: Boolean = false,
    val lineEnding: LineEnding = LineEnding.LF,
    val cursor: Int = 0,
    val anchor: Int = 0,
    val extraCursors: List<Cursor> = emptyList(),
    val scrollX: Float = 0f,
    val scrollY: Float = 0f,
    val revision: Int = 0,
    val collapsedFoldLines: List<Int> = emptyList(),
    val settings: EditorSettings = EditorSettings(),
    val text: String? = null,
    val undoStack: List<UndoEntrySnapshot> = emptyList(),
    val redoStack: List<UndoEntrySnapshot> = emptyList(),
) {
    companion object {
        const val CURRENT_SCHEMA_VERSION = 1
    }
}
