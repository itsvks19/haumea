package com.itsvks.haumea.text

internal const val MAX_CURSORS = 500

/**
 * Makes one cursor per line for a column (box) selection, skipping hidden lines.
 * The last cursor sits at the end corner, matching the primary cursor position.
 */
internal fun buildColumnBoxCursors(
    startLine: Int,
    startColumn: Int,
    endLine: Int,
    endColumn: Int,
    lineCount: Int,
    lineLength: (Int) -> Int,
    lineStart: (Int) -> Int,
    isLineHidden: (Int) -> Boolean = { false },
    skipShortLines: Boolean = false,
    maxCursors: Int = MAX_CURSORS,
): List<Cursor> {
    if (lineCount <= 0 || maxCursors <= 0) return emptyList()

    val sLine = startLine.coerceIn(0, lineCount - 1)
    val eLine = endLine.coerceIn(0, lineCount - 1)

    val topLine = minOf(sLine, eLine)
    val botLine = maxOf(sLine, eLine)

    val loCol = minOf(startColumn, endColumn).coerceAtLeast(0)
    val hiCol = maxOf(startColumn, endColumn).coerceAtLeast(loCol)

    val forward = endColumn >= startColumn
    val ascending = eLine >= sLine

    val out = ArrayList<Cursor>((botLine - topLine + 1).coerceAtMost(maxCursors))
    if (ascending) {
        for (line in topLine..botLine) {
            if (out.size >= maxCursors) break
            if (isLineHidden(line)) continue

            val len = lineLength(line).coerceAtLeast(0)
            if (skipShortLines && hiCol > loCol && len < loCol) continue

            val aCol = loCol.coerceIn(0, len)
            val bCol = hiCol.coerceIn(0, len)
            val lStart = lineStart(line)

            out.add(
                if (forward) {
                    Cursor(lStart + aCol, lStart + bCol)
                } else {
                    Cursor(lStart + bCol, lStart + aCol)
                }
            )
        }
    } else {
        for (line in botLine downTo topLine) {
            if (out.size >= maxCursors) break
            if (isLineHidden(line)) continue

            val len = lineLength(line).coerceAtLeast(0)
            if (skipShortLines && hiCol > loCol && len < loCol) continue

            val aCol = loCol.coerceIn(0, len)
            val bCol = hiCol.coerceIn(0, len)
            val lStart = lineStart(line)

            out.add(
                if (forward) {
                    Cursor(lStart + aCol, lStart + bCol)
                } else {
                    Cursor(lStart + bCol, lStart + aCol)
                }
            )
        }
    }
    return out
}

/**
 * Clamps all cursors to the document, sorts them, and merges overlapping ones.
 * The primary cursor is always kept, even when over the cursor cap.
 */
internal fun List<Cursor>.mergeWithPrimary(primary: Cursor, length: Int): Pair<Cursor, List<Cursor>> {
    val safeLen = length.coerceAtLeast(0)

    fun clamp(cursor: Cursor) = Cursor(
        anchor = cursor.anchor.coerceIn(0, safeLen),
        cursor = cursor.cursor.coerceIn(0, safeLen),
    )

    val p = clamp(primary)
    if (isEmpty()) return p to emptyList()

    data class Tagged(val cursor: Cursor, val isPrimary: Boolean)

    val tagged = ArrayList<Tagged>(size + 1)
    tagged.add(Tagged(p, true))
    for (i in indices) {
        tagged.add(Tagged(clamp(this[i]), false))
    }
    tagged.sortWith(compareBy({ it.cursor.start }, { it.cursor.end }, { if (it.isPrimary) 0 else 1 }))

    val merged = ArrayList<Tagged>(tagged.size)
    for (entry in tagged) {
        if (merged.isEmpty()) {
            merged.add(entry)
            continue
        }
        val lastIdx = merged.lastIndex
        (val cursor, val isPrimary) = merged[lastIdx]
        val overlaps = when {
            cursor.hasSelection && entry.cursor.hasSelection -> entry.cursor.start < cursor.end
            cursor.hasSelection && !entry.cursor.hasSelection -> entry.cursor.start in cursor.start..cursor.end
            !cursor.hasSelection && entry.cursor.hasSelection -> cursor.start in entry.cursor.start..entry.cursor.end
            else -> cursor.start == entry.cursor.start
        }

        if (overlaps) {
            val s = minOf(cursor.start, entry.cursor.start)
            val e = maxOf(cursor.end, entry.cursor.end)
            val forward = if (entry.isPrimary) {
                entry.cursor.cursor >= entry.cursor.anchor
            } else {
                cursor.cursor >= cursor.anchor
            }
            val combined = if (forward) Cursor(s, e) else Cursor(e, s)
            merged[lastIdx] = Tagged(combined, isPrimary || entry.isPrimary)
        } else {
            merged.add(entry)
        }
    }

    // cap total cursors while always keeping the primary cursor
    val limited = if (merged.size > MAX_CURSORS) {
        val out = ArrayList<Tagged>(MAX_CURSORS)
        var keptPrimary = false
        for (item in merged) {
            if (item.isPrimary) {
                out.add(item)
                keptPrimary = true
            } else if (out.size < MAX_CURSORS - (if (keptPrimary) 0 else 1)) {
                out.add(item)
            }
        }
        out
    } else merged

    var newPrimary = p
    val newExtras = ArrayList<Cursor>((limited.size - 1).coerceAtLeast(0))
    for ((val cursor, val isPrimary) in limited) {
        if (isPrimary) {
            newPrimary = cursor
        } else {
            newExtras.add(cursor)
        }
    }
    return newPrimary to newExtras
}

/**
 * Finds the next [needle] from [searchFrom], wrapping around once.
 * Occurrences overlapping [existing] cursors are skipped.
 */
internal fun findNextOccurrence(
    text: String,
    needle: String,
    searchFrom: Int,
    existing: List<Cursor>,
): Int? {
    if (needle.isEmpty() || text.length < needle.length) return null

    val start = searchFrom.coerceIn(0, text.length)

    fun conflicts(start: Int, end: Int): Boolean {
        for (i in existing.indices) {
            val c = existing[i]
            if (start < c.end && end > c.start) return true
        }
        return false
    }

    var idx = text.indexOf(needle, startIndex = start)
    while (idx >= 0) {
        if (!conflicts(idx, idx + needle.length)) return idx
        idx = text.indexOf(needle, startIndex = idx + 1)
    }
    idx = text.indexOf(needle, startIndex = 0)
    while (idx in 0 until start) {
        if (!conflicts(idx, idx + needle.length)) return idx
        idx = text.indexOf(needle, startIndex = idx + 1)
    }
    return null
}

/**
 * New caret positions after batched edits (sorted, non-overlapping).
 * [cursorOffsetAfterEach] is each caret's offset inside its edited range.
 */
internal fun remapAfterBatchedEdits(
    ascendingEdits: List<Triple<Int, Int, Int>>,
    cursorOffsetAfterEach: List<Int>,
): List<Cursor> {
    val out = ArrayList<Cursor>(ascendingEdits.size)

    var cumulativeDelta = 0
    for (i in ascendingEdits.indices) {
        val [origStart, origEnd, newLen] = ascendingEdits[i]
        val newStart = origStart + cumulativeDelta
        val caretOffset = cursorOffsetAfterEach[i].coerceIn(0, newLen)
        val newPos = newStart + caretOffset
        out.add(Cursor(newPos, newPos))
        cumulativeDelta += newLen - (origEnd - origStart)
    }
    return out
}
