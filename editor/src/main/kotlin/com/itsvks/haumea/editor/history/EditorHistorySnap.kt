package com.itsvks.haumea.editor.history

import com.itsvks.haumea.text.BufferSnapshot
import com.itsvks.haumea.text.Cursor
import com.itsvks.haumea.text.LineEnding

internal class EditorHistorySnap(
    val snapshot: BufferSnapshot,
    val cursor: Int,
    val anchor: Int,
    val revision: Int,
    val extraCursors: List<Cursor> = emptyList(),
    val lineEnding: LineEnding = LineEnding.LF,
    val annotations: AnnotationSnap? = null,
)

