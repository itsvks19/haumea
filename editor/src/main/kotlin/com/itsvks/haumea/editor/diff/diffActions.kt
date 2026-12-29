@file:OptIn(DirectDiffStateAccess::class)

package com.itsvks.haumea.editor.diff

import com.itsvks.haumea.text.BufferSnapshot
import kotlin.math.max
import kotlin.math.min

internal fun collectDiffMatchesFromSnapshots(
    original: BufferSnapshot,
    modified: BufferSnapshot,
    ops: List<DiffRange>,
    query: String,
    matchCase: Boolean,
    maxMatches: Int = 2_000,
): List<DiffMatch> {
    if (query.isEmpty()) return emptyList()

    val originalRawMatches = original.findAll(
        query = query,
        matchCase = matchCase,
        wholeWord = false,
        useRegex = false,
        maxMatches = maxMatches
    )
    val modifiedRawMatches = modified.findAll(
        query = query,
        matchCase = matchCase,
        wholeWord = false,
        useRegex = false,
        maxMatches = maxMatches
    )

    // lines that exist strictly in Original are always included, for Equal lines, prefer Modified
    val originalChangedLines = HashSet<Int>()
    for ((val oldStart, val oldEnd, val kind) in ops) {
        if (kind == DiffOpKind.Delete || kind == DiffOpKind.Replace) {
            for (line in oldStart until oldEnd) originalChangedLines.add(line)
        }
    }

    val matches = ArrayList<DiffMatch>(min(maxMatches, (originalRawMatches.size + modifiedRawMatches.size) / 6))

    var originalIndex = 0
    while (originalIndex + 5 < originalRawMatches.size && matches.size < maxMatches) {
        val line = originalRawMatches[originalIndex + 2]
        if (line in originalChangedLines) {
            matches.add(
                DiffMatch(
                    side = DiffSide.Original,
                    line = line,
                    startColumn = originalRawMatches[originalIndex + 3],
                    endColumn = originalRawMatches[originalIndex + 5],
                ),
            )
        }
        originalIndex += 6
    }

    var modifiedIndex = 0
    while (modifiedIndex + 5 < modifiedRawMatches.size && matches.size < maxMatches) {
        val line = modifiedRawMatches[modifiedIndex + 2]
        matches.add(
            DiffMatch(
                side = DiffSide.Modified,
                line = line,
                startColumn = modifiedRawMatches[modifiedIndex + 3],
                endColumn = modifiedRawMatches[modifiedIndex + 5],
            ),
        )
        modifiedIndex += 6
    }
    matches.sortWith(
        compareBy<DiffMatch> { it.line }
            .thenBy { if (it.side == DiffSide.Original) 0 else 1 }
            .thenBy { it.startColumn },
    )
    return matches
}

internal fun DiffState.selectedRowRange(isSplit: Boolean): IntRange? {
    val rows = if (isSplit) splitRowTable else unifiedRowTable
    if (selectedStartRow < 0 || selectedEndRow < 0 || rows.isEmpty()) return null

    val start = min(selectedStartRow, selectedEndRow).coerceIn(0, rows.lastIndex)
    val end = max(selectedStartRow, selectedEndRow).coerceIn(start, rows.lastIndex)
    return start..end
}

internal fun DiffState.selectedTextImpl(isSplit: Boolean): String {
    val range = selectedRowRange(isSplit) ?: return ""
    val rows = if (isSplit) splitRowTable else unifiedRowTable

    val row = VisualRow()
    val builder = StringBuilder()
    var isFirst = true
    for (rowIndex in range) {
        if (!rows.readInto(rowIndex, row)) continue
        if (row.isHunkHeader || row.kind == DiffRowKind.Collapsed) continue

        val side = when {
            isSplit && selectionSide == DiffSide.Original -> DiffSide.Original
            isSplit && selectionSide == DiffSide.Modified -> DiffSide.Modified
            row.kind == DiffRowKind.Delete -> DiffSide.Original
            else -> DiffSide.Modified
        }

        val lineIndex = if (side == DiffSide.Original) row.oldLine else row.newLine
        if (lineIndex < 0) continue

        val buffer = if (side == DiffSide.Original) original.buffer else modified.buffer
        val lineText = buffer.lines(lineIndex, lineIndex + 1).firstOrNull() ?: continue

        if (!isFirst) builder.append('\n')
        builder.append(lineText)
        isFirst = false
    }
    return builder.toString()
}

internal fun DiffState.selectionHasChangesImpl(isSplit: Boolean): Boolean {
    val range = selectedRowRange(isSplit) ?: return false
    val rows = if (isSplit) splitRowTable else unifiedRowTable

    val row = VisualRow()
    for (rowIndex in range) {
        if (!rows.readInto(rowIndex, row)) continue
        if (!row.isHunkHeader && row.kind != DiffRowKind.Collapsed && row.hunkIndex >= 0) {
            return true
        }
    }
    return false
}

internal fun DiffState.applySelectedLinesImpl(
    isSplit: Boolean,
    acceptToOriginal: Boolean,
): Boolean {
    if (!editable) return false

    val range = selectedRowRange(isSplit) ?: return false
    val rows = if (isSplit) splitRowTable else unifiedRowTable
    val row = VisualRow()

    var oldMin = Int.MAX_VALUE
    var oldMax = -1
    var newMin = Int.MAX_VALUE
    var newMax = -1
    var hasChangedRow = false

    for (rowIndex in range) {
        if (!rows.readInto(rowIndex, row)) continue
        if (row.isHunkHeader || row.kind == DiffRowKind.Collapsed || row.hunkIndex < 0) continue

        hasChangedRow = true
        if (row.oldLine >= 0) {
            if (row.oldLine < oldMin) oldMin = row.oldLine
            if (row.oldLine > oldMax) oldMax = row.oldLine
        }
        if (row.newLine >= 0) {
            if (row.newLine < newMin) newMin = row.newLine
            if (row.newLine > newMax) newMax = row.newLine
        }
    }
    if (!hasChangedRow) return false

    val firstHunkIndex = rows.firstHunkIndexInRange(range.first, range.last)
    if (firstHunkIndex < 0) return false

    val hunk = result.hunks.getOrNull(firstHunkIndex) ?: return false

    val hasOldSelection = oldMin <= oldMax
    val hasNewSelection = newMin <= newMax

    val oldStart: Int
    val oldEnd: Int
    val newStart: Int
    val newEnd: Int
    when {
        hasOldSelection && hasNewSelection -> {
            oldStart = oldMin
            oldEnd = oldMax + 1
            newStart = newMin
            newEnd = newMax + 1
        }

        hasNewSelection -> {
            newStart = newMin
            newEnd = newMax + 1
            oldStart = (hunk.oldStart + (newStart - hunk.newStart)).coerceIn(hunk.oldStart, hunk.oldEnd)
            oldEnd = (hunk.oldStart + (newEnd - hunk.newStart)).coerceIn(oldStart, hunk.oldEnd)
        }

        else -> {
            oldStart = oldMin
            oldEnd = oldMax + 1
            newStart = (hunk.newStart + (oldStart - hunk.oldStart)).coerceIn(hunk.newStart, hunk.newEnd)
            newEnd = (hunk.newStart + (oldEnd - hunk.oldStart)).coerceIn(newStart, hunk.newEnd)
        }
    }

    val applied = applyPartialLineRange(
        oldStart = oldStart.coerceIn(0, original.lineCount),
        oldEnd = oldEnd.coerceIn(0, original.lineCount),
        newStart = newStart.coerceIn(0, modified.lineCount),
        newEnd = newEnd.coerceIn(0, modified.lineCount),
        acceptToOriginal = acceptToOriginal,
    )
    if (applied) clearSelection()

    return applied
}

internal fun DiffState.jumpToMatchImpl(match: DiffMatch, lineHeight: Float, isSplit: Boolean) {
    var expandedAny = false

    for ([operationIndex, op] in result.ops.withIndex()) {
        if (op.kind != DiffOpKind.Equal || operationIndex in expandedRanges) continue

        val containsMatch = if (match.side == DiffSide.Original) {
            match.line in op.oldStart until op.oldEnd
        } else {
            match.line in op.newStart until op.newEnd
        }

        if (containsMatch) {
            expandedRanges = expandedRanges + operationIndex
            expandedAny = true
            break
        }
    }

    if (expandedAny) {
        rebuildVisualRowsForOps()
    }

    val rows = if (isSplit) splitRowTable else unifiedRowTable
    val rowIndex = rows.indexOfLine(match.side, match.line)

    if (rowIndex >= 0) {
        val effectiveLineHeight = if (lineHeight > 0f) lineHeight else lastLineHeight

        if (effectiveLineHeight > 0f) {
            val targetScrollY = (rowIndex - 2).coerceAtLeast(0) * effectiveLineHeight

            scrollY = if (lastViewportHeight > 0f) {
                val maxScrollY = max(0f, rows.size * effectiveLineHeight - lastViewportHeight + effectiveLineHeight * 2f)
                targetScrollY.coerceIn(0f, maxScrollY)
            } else {
                targetScrollY
            }
            renderVersion++
        }
    }
}
