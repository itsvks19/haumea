package com.itsvks.haumea.editor.diff

import com.itsvks.haumea.editor.EditorState
import com.itsvks.haumea.text.TextEdit
import com.itsvks.haumea.text.TextRange
import kotlin.math.max
import kotlin.math.min

internal fun unpackDiffResult(flat: IntArray): DiffResult {
    if (flat.size < 2) return DiffResult.Empty

    val opCount = flat[0].coerceAtLeast(0)
    val spanCount = flat[1].coerceAtLeast(0)
    val opsStart = 2
    val spansStart = opsStart + opCount * 5

    if (flat.size < spansStart + spanCount * 4) return DiffResult.Empty

    val ops = ArrayList<DiffRange>(opCount)
    val hunks = ArrayList<DiffRange>()
    var additions = 0
    var deletions = 0

    for (index in 0 until opCount) {
        val base = opsStart + index * 5
        val kind = when (flat[base]) {
            1 -> DiffOpKind.Delete
            2 -> DiffOpKind.Insert
            3 -> DiffOpKind.Replace
            else -> DiffOpKind.Equal
        }
        val op = DiffRange(
            oldStart = flat[base + 1],
            oldEnd = flat[base + 2],
            newStart = flat[base + 3],
            newEnd = flat[base + 4],
            kind = kind,
        )

        ops.add(op)
        if (op.isChange) {
            hunks.add(op)
            additions += op.newCount
            deletions += op.oldCount
        }
    }

    val spans = ArrayList<DiffInlineSpan>(spanCount)

    for (index in 0 until spanCount) {
        val base = spansStart + index * 4
        val side = if (flat[base] == 0) DiffSide.Original else DiffSide.Modified
        spans.add(
            DiffInlineSpan(
                side = side,
                line = flat[base + 1],
                startColumn = flat[base + 2],
                endColumn = flat[base + 3],
            ),
        )
    }
    return DiffResult(
        ops = ops,
        hunks = hunks,
        inlineSpans = spans,
        additions = additions,
        deletions = deletions,
    )
}

internal fun buildUnifiedRows(
    result: DiffResult,
    oldLines: List<String>,
    newLines: List<String>,
    contextLines: Int,
    collapseUnchanged: Boolean,
    expandedRanges: Set<Int>,
): List<DiffUnifiedRow> {
    if (result.ops.isEmpty()) return emptyList()

    val rows = ArrayList<DiffUnifiedRow>()
    val context = contextLines.coerceAtLeast(0)
    var hunkIndex = 0

    for ([index, op] in result.ops.withIndex()) {
        when (op.kind) {
            DiffOpKind.Equal -> {
                val lineCount = op.oldCount
                val canCollapse = collapseUnchanged &&
                        !result.isIdentical &&
                        index !in expandedRanges

                val lead = if (index == 0) 0 else context
                val trail = if (index == result.ops.lastIndex) 0 else context

                if (canCollapse && lineCount > lead + trail + 1) {
                    for (offset in 0 until lead) {
                        val oldLine = op.oldStart + offset
                        val newLine = op.newStart + offset

                        rows.add(
                            DiffUnifiedRow(
                                kind = DiffRowKind.Equal,
                                oldLine = oldLine,
                                newLine = newLine,
                                text = newLines.getOrElse(newLine) { oldLines.getOrElse(oldLine) { "" } },
                            ),
                        )
                    }

                    rows.add(
                        DiffUnifiedRow(
                            kind = DiffRowKind.Collapsed,
                            oldLine = op.oldStart + lead,
                            newLine = op.newStart + lead,
                            text = "",
                            collapsedRangeIndex = index,
                            collapsedCount = lineCount - lead - trail,
                        ),
                    )

                    for (offset in (lineCount - trail) until lineCount) {
                        val oldLine = op.oldStart + offset
                        val newLine = op.newStart + offset

                        rows.add(
                            DiffUnifiedRow(
                                kind = DiffRowKind.Equal,
                                oldLine = oldLine,
                                newLine = newLine,
                                text = newLines.getOrElse(newLine) { oldLines.getOrElse(oldLine) { "" } },
                            ),
                        )
                    }
                } else {
                    for (offset in 0 until lineCount) {
                        val oldLine = op.oldStart + offset
                        val newLine = op.newStart + offset

                        rows.add(
                            DiffUnifiedRow(
                                kind = DiffRowKind.Equal,
                                oldLine = oldLine,
                                newLine = newLine,
                                text = newLines.getOrElse(newLine) { oldLines.getOrElse(oldLine) { "" } },
                            ),
                        )
                    }
                }
            }

            DiffOpKind.Delete -> {
                val currentHunk = hunkIndex++

                for (oldLine in op.oldStart until op.oldEnd) {
                    rows.add(
                        DiffUnifiedRow(
                            kind = DiffRowKind.Delete,
                            oldLine = oldLine,
                            newLine = -1,
                            text = oldLines.getOrElse(oldLine) { "" },
                            hunkIndex = currentHunk,
                        ),
                    )
                }
            }

            DiffOpKind.Insert -> {
                val currentHunk = hunkIndex++

                for (newLine in op.newStart until op.newEnd) {
                    rows.add(
                        DiffUnifiedRow(
                            kind = DiffRowKind.Insert,
                            oldLine = -1,
                            newLine = newLine,
                            text = newLines.getOrElse(newLine) { "" },
                            hunkIndex = currentHunk,
                        ),
                    )
                }
            }

            DiffOpKind.Replace -> {
                val currentHunk = hunkIndex++
                for (oldLine in op.oldStart until op.oldEnd) {
                    rows.add(
                        DiffUnifiedRow(
                            kind = DiffRowKind.Delete,
                            oldLine = oldLine,
                            newLine = -1,
                            text = oldLines.getOrElse(oldLine) { "" },
                            hunkIndex = currentHunk,
                        ),
                    )
                }

                for (newLine in op.newStart until op.newEnd) {
                    rows.add(
                        DiffUnifiedRow(
                            kind = DiffRowKind.Insert,
                            oldLine = -1,
                            newLine = newLine,
                            text = newLines.getOrElse(newLine) { "" },
                            hunkIndex = currentHunk,
                        ),
                    )
                }
            }
        }
    }

    return rows
}

internal fun buildSplitRows(
    result: DiffResult,
    oldLines: List<String>,
    newLines: List<String>,
    contextLines: Int,
    collapseUnchanged: Boolean,
    expandedRanges: Set<Int>,
): List<DiffSplitRow> {

    if (result.ops.isEmpty()) return emptyList()

    val rows = ArrayList<DiffSplitRow>()
    val context = contextLines.coerceAtLeast(0)
    var hunkIndex = 0

    for ([index, op] in result.ops.withIndex()) {
        when (op.kind) {
            DiffOpKind.Equal -> {
                val lineCount = op.oldCount
                val canCollapse = collapseUnchanged &&
                        !result.isIdentical &&
                        index !in expandedRanges

                val lead = if (index == 0) 0 else context
                val trail = if (index == result.ops.lastIndex) 0 else context

                if (canCollapse && lineCount > lead + trail + 1) {
                    for (offset in 0 until lead) {
                        val oldLine = op.oldStart + offset
                        val newLine = op.newStart + offset

                        val text = newLines.getOrElse(newLine) { oldLines.getOrElse(oldLine) { "" } }
                        rows.add(
                            DiffSplitRow(
                                kind = DiffRowKind.Equal,
                                oldLine = oldLine,
                                newLine = newLine,
                                oldText = oldLines.getOrElse(oldLine) { text },
                                newText = text,
                                oldKind = DiffRowKind.Equal,
                                newKind = DiffRowKind.Equal,
                            ),
                        )
                    }

                    rows.add(
                        DiffSplitRow(
                            kind = DiffRowKind.Collapsed,
                            oldLine = op.oldStart + lead,
                            newLine = op.newStart + lead,
                            oldText = "",
                            newText = "",
                            oldKind = DiffRowKind.Collapsed,
                            newKind = DiffRowKind.Collapsed,
                            collapsedRangeIndex = index,
                            collapsedCount = lineCount - lead - trail,
                        ),
                    )

                    for (offset in (lineCount - trail) until lineCount) {
                        val oldLine = op.oldStart + offset
                        val newLine = op.newStart + offset

                        val text = newLines.getOrElse(newLine) { oldLines.getOrElse(oldLine) { "" } }

                        rows.add(
                            DiffSplitRow(
                                kind = DiffRowKind.Equal,
                                oldLine = oldLine,
                                newLine = newLine,
                                oldText = oldLines.getOrElse(oldLine) { text },
                                newText = text,
                                oldKind = DiffRowKind.Equal,
                                newKind = DiffRowKind.Equal,
                            ),
                        )
                    }
                } else {
                    for (offset in 0 until lineCount) {
                        val oldLine = op.oldStart + offset
                        val newLine = op.newStart + offset

                        val text = newLines.getOrElse(newLine) { oldLines.getOrElse(oldLine) { "" } }

                        rows.add(
                            DiffSplitRow(
                                kind = DiffRowKind.Equal,
                                oldLine = oldLine,
                                newLine = newLine,
                                oldText = oldLines.getOrElse(oldLine) { text },
                                newText = text,
                                oldKind = DiffRowKind.Equal,
                                newKind = DiffRowKind.Equal,
                            ),
                        )
                    }
                }
            }

            DiffOpKind.Delete -> {
                val currentHunk = hunkIndex++
                for (oldLine in op.oldStart until op.oldEnd) {
                    rows.add(
                        DiffSplitRow(
                            kind = DiffRowKind.Delete,
                            oldLine = oldLine,
                            newLine = -1,
                            oldText = oldLines.getOrElse(oldLine) { "" },
                            newText = "",
                            oldKind = DiffRowKind.Delete,
                            newKind = DiffRowKind.Empty,
                            hunkIndex = currentHunk,
                        ),
                    )
                }
            }

            DiffOpKind.Insert -> {
                val currentHunk = hunkIndex++

                for (newLine in op.newStart until op.newEnd) {
                    rows.add(
                        DiffSplitRow(
                            kind = DiffRowKind.Insert,
                            oldLine = -1,
                            newLine = newLine,
                            oldText = "",
                            newText = newLines.getOrElse(newLine) { "" },
                            oldKind = DiffRowKind.Empty,
                            newKind = DiffRowKind.Insert,
                            hunkIndex = currentHunk,
                        ),
                    )
                }
            }

            DiffOpKind.Replace -> {
                val currentHunk = hunkIndex++
                val pairCount = max(op.oldCount, op.newCount)

                for (offset in 0 until pairCount) {
                    val hasOld = offset < op.oldCount
                    val hasNew = offset < op.newCount
                    val oldLine = if (hasOld) op.oldStart + offset else -1
                    val newLine = if (hasNew) op.newStart + offset else -1

                    rows.add(
                        DiffSplitRow(
                            kind = if (hasOld && hasNew) DiffRowKind.Equal else if (hasOld) DiffRowKind.Delete else DiffRowKind.Insert,
                            oldLine = oldLine,
                            newLine = newLine,
                            oldText = if (hasOld) oldLines.getOrElse(oldLine) { "" } else "",
                            newText = if (hasNew) newLines.getOrElse(newLine) { "" } else "",
                            oldKind = if (hasOld) DiffRowKind.Delete else DiffRowKind.Empty,
                            newKind = if (hasNew) DiffRowKind.Insert else DiffRowKind.Empty,
                            hunkIndex = currentHunk,
                        ),
                    )
                }
            }
        }
    }

    return rows
}

internal fun computeLineBlockEdit(
    source: EditorState,
    sourceStart: Int,
    sourceEnd: Int,
    target: EditorState,
    targetStart: Int,
    targetEnd: Int,
): TextEdit {
    val replacementLines = if (sourceEnd > sourceStart) {
        source.buffer.lines(sourceStart, min(sourceEnd, source.lineCount))
    } else {
        emptyList()
    }

    val separator = target.lineEnding.separator
    val maxLine = max(0, target.lineCount - 1)
    val hasTargetRange = targetEnd > targetStart

    return if (hasTargetRange) {
        val startLine = targetStart.coerceIn(0, maxLine)
        val endLine = targetEnd.coerceAtMost(target.lineCount)

        if (replacementLines.isEmpty()) {
            if (endLine < target.lineCount) {
                TextEdit(range = TextRange(startLine, 0, endLine, 0), newText = "")
            } else if (startLine > 0) {
                val previousLineLength = target.buffer.line(startLine - 1).length
                val lastLineLength = target.buffer.line(maxLine).length
                TextEdit(range = TextRange(startLine - 1, previousLineLength, maxLine, lastLineLength), newText = "")
            } else {
                val lastLineLength = target.buffer.line(maxLine).length
                TextEdit(range = TextRange(0, 0, maxLine, lastLineLength), newText = "")
            }
        } else {
            val endLineIndex = (endLine - 1).coerceIn(startLine, maxLine)
            val endLineLength = target.buffer.line(endLineIndex).length

            TextEdit(
                range = TextRange(startLine, 0, endLineIndex, endLineLength),
                newText = replacementLines.joinToString(separator)
            )
        }
    } else {
        if (replacementLines.isEmpty()) {
            return TextEdit(
                range = TextRange(0, 0, 0, 0),
                newText = ""
            )
        }

        val block = replacementLines.joinToString(separator)

        if (targetStart <= 0) {
            if (target.length == 0) {
                TextEdit(range = TextRange(0, 0, 0, 0), newText = block)
            } else {
                TextEdit(range = TextRange(0, 0, 0, 0), newText = "$block$separator")
            }
        } else if (targetStart >= target.lineCount) {
            val lastLineLength = target.buffer.line(maxLine).length
            TextEdit(range = TextRange(maxLine, lastLineLength, maxLine, lastLineLength), newText = "$separator$block")
        } else {
            TextEdit(range = TextRange(targetStart, 0, targetStart, 0), newText = "$block$separator")
        }
    }
}
