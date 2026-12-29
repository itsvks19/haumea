package com.itsvks.haumea.editor.snapshot

import androidx.compose.runtime.Immutable
import com.itsvks.haumea.text.Cursor
import com.itsvks.haumea.text.LineEnding
import kotlinx.serialization.Serializable

@Immutable
@Serializable
data class UndoEntrySnapshot(
    val text: String,
    val cursor: Int,
    val anchor: Int,
    val revision: Int,
    val extraCursors: List<Cursor> = emptyList(),
    val lineEnding: LineEnding = LineEnding.LF,
)
