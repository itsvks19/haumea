package com.itsvks.haumea.editor.internal

import androidx.core.util.isEmpty
import androidx.core.util.size
import com.itsvks.haumea.editor.EditorState
import com.itsvks.haumea.event.FoldToggled
import com.itsvks.haumea.language.fold.FoldKind
import com.itsvks.haumea.language.fold.FoldRange
import kotlin.math.max
import kotlin.math.min

internal fun EditorState.foldRangeCount(): Int = foldMap.size

internal fun EditorState.collectStickyLinesImpl(
    firstVisibleLine: Int,
    outLines: IntArray,
    outEnds: IntArray,
    probeLine: Int,
): Int {
    if (!settings.stickyLines || foldMap.isEmpty() || probeLine <= 0) return 0

    val limit = min(settings.maxStickyLines.coerceAtLeast(1), min(outLines.size, outEnds.size))
    if (limit <= 0) return 0

    var count = 0
    for (k in 0 until foldMap.size) {
        (val startLine, val endLine, val kind) = foldMap.valueAt(k)

        if (startLine >= probeLine) break
        if (kind != FoldKind.Region || endLine <= startLine) continue
        if (isFolded(startLine) || isLineHidden(startLine)) continue
        if (endLine <= firstVisibleLine) continue
        if (count > 0 && endLine > outEnds[count - 1]) continue

        if (count < limit) {
            outLines[count] = startLine
            outEnds[count] = endLine
            count++
        } else {
            break
        }
    }
    return count
}

internal fun EditorState.setFoldRangesImpl(ranges: List<FoldRange>) {
    useLspFolds = true
    foldMap.clear()

    val validStarts = HashSet<Int>()
    for (r in ranges) {
        val s = r.startLine.coerceIn(0, lineCount - 1)
        val e = r.endLine.coerceIn(s, lineCount - 1)
        if (e > s) {
            val placeholder = if (r.collapsedText == "...") {
                resolveFoldPlaceholder(
                    startLineText = buffer.line(s),
                    endLineText = buffer.line(e),
                    kind = r.kind,
                    spanLines = e - s + 1,
                )
            } else {
                r.collapsedText
            }
            foldMap.put(s, r.copy(startLine = s, endLine = e, collapsedText = placeholder))
            validStarts.add(s)
        }
    }
    collapsedStarts.retainAll(validStarts)
    rebuildHiddenRanges()
}

internal fun EditorState.clearFoldRangesImpl() {
    useLspFolds = false
    foldMap.clear()
    collapsedStarts.clear()
    if (settings.autoFoldEnabled && buffer.hasGrammar) {
        refreshAutoFolds()
    } else {
        rebuildHiddenRanges()
    }
}

internal fun EditorState.refreshAutoFolds() {
    if (!settings.autoFoldEnabled || useLspFolds || !buffer.hasGrammar) return

    val raw = buffer.foldingRanges()
    foldMap.clear()

    val validStarts = HashSet<Int>(raw.size / 3 + 1)
    var i = 0
    while (i + 2 < raw.size) {
        val s = raw[i].coerceIn(0, lineCount - 1)
        val e = raw[i + 1].coerceIn(s, lineCount - 1)
        val kind = when (raw[i + 2]) {
            1 -> FoldKind.Comment
            2 -> FoldKind.Imports
            else -> FoldKind.Region
        }
        if (e > s) {
            val placeholder = if (kind == FoldKind.Imports) "... (${e - s + 1} lines)" else "..."
            foldMap.put(s, FoldRange(s, e, kind, placeholder))
            validStarts.add(s)
        }
        i += 3
    }
    collapsedStarts.retainAll(validStarts)
    rebuildHiddenRanges()
}

private fun EditorState.ensureResolvedFoldPlaceholder(range: FoldRange): FoldRange {
    if (range.collapsedText != "..." || range.kind == FoldKind.Imports) return range

    val resolved = resolveFoldPlaceholder(
        startLineText = buffer.line(range.startLine),
        endLineText = buffer.line(range.endLine),
        kind = range.kind,
        spanLines = range.endLine - range.startLine + 1,
    )
    if (resolved == range.collapsedText) return range

    val updated = range.copy(collapsedText = resolved)
    foldMap.put(range.startLine, updated)
    return updated
}

internal fun EditorState.isLineHiddenImpl(line: Int): Boolean {
    val list = hiddenRanges
    if (list.isEmpty()) return false

    var lo = 0
    var hi = list.size - 1
    while (lo <= hi) {
        val mid = (lo + hi) ushr 1
        val r = list[mid]
        if (line < r.first) {
            hi = mid - 1
        } else if (line > r.last) {
            lo = mid + 1
        } else {
            return true
        }
    }
    return false
}

internal fun EditorState.foldLineImpl(line: Int): Boolean {
    val raw = foldMap.get(line) ?: return false

    (val startLine, val endLine) = ensureResolvedFoldPlaceholder(raw)
    if (!collapsedStarts.add(line)) return false

    rebuildHiddenRanges()

    val cur = buffer.lineOf(cursor)
    if (cur in (startLine + 1)..endLine) {
        moveCursorTo(buffer.lineStart(startLine))
    }
    emitEvent { FoldToggled(line, folded = true) }
    return true
}

internal fun EditorState.unfoldLineImpl(line: Int): Boolean {
    if (!collapsedStarts.remove(line)) return false
    rebuildHiddenRanges()
    emitEvent { FoldToggled(line, folded = false) }
    return true
}

internal fun EditorState.foldAllImpl() {
    if (foldMap.isEmpty()) return

    // only collapse top-level/outermost ranges cleanly by skipping ones already hidden
    val sortedStarts = IntArray(foldMap.size) { foldMap.keyAt(it) }
    var coveredUntil = -1
    var changed = false

    for (s in sortedStarts) {
        if (s <= coveredUntil) continue
        val raw = foldMap.get(s) ?: continue
        val r = ensureResolvedFoldPlaceholder(raw)
        if (collapsedStarts.add(s)) changed = true
        coveredUntil = r.endLine
    }

    if (changed) rebuildHiddenRanges()
}

internal fun EditorState.unfoldAllImpl() {
    if (collapsedStarts.isEmpty()) return
    collapsedStarts.clear()
    rebuildHiddenRanges()
}

internal fun EditorState.foldImportsImpl() {
    var changed = false
    for (k in 0 until foldMap.size) {
        (val startLine, val kind) = foldMap.valueAt(k)

        if (kind == FoldKind.Imports && collapsedStarts.add(startLine)) {
            changed = true
        }
    }
    if (changed) rebuildHiddenRanges()
}

internal fun EditorState.revealLineImpl(line: Int) {
    if (collapsedStarts.isEmpty() || !isLineHidden(line)) return

    var changed = false
    val iter = collapsedStarts.iterator()
    while (iter.hasNext()) {
        val s = iter.next()
        val r = foldMap.get(s)
        if (r != null && line in (r.startLine + 1)..r.endLine) {
            iter.remove()
            changed = true
        }
    }
    if (changed) rebuildHiddenRanges()
}

internal fun EditorState.rebuildHiddenRanges() {
    if (collapsedStarts.isEmpty()) {
        hiddenRanges = emptyList()
    } else {
        val raw = ArrayList<IntRange>(collapsedStarts.size)
        for (s in collapsedStarts) {
            (val startLine, val endLine) = foldMap.get(s) ?: continue

            if (endLine > startLine) {
                raw.add((startLine + 1)..endLine)
            }
        }
        raw.sortBy { it.first }
        val merged = ArrayList<IntRange>(raw.size)
        for (r in raw) {
            val last = merged.lastOrNull()
            if (last != null && r.first <= last.last + 1) {
                merged[merged.lastIndex] = last.first..max(last.last, r.last)
            } else {
                merged.add(r)
            }
        }
        hiddenRanges = merged
    }

    // preserve measured wrap heights for visible lines
    visualIndex.resetHidden(lineCount, hiddenRanges)
    if (settings.wordWrap) {
        for (k in 0 until cache.size) {
            val ln = cache.keyAt(k)
            if (ln in 0 until lineCount && !isLineHidden(ln)) {
                val vl = cache.valueAt(k).visualLines
                if (vl != 1) visualIndex.set(ln, vl)
            }
        }
    }
    applyExtraVisualHeights(lineCount)
    foldVersion++
    version++
    clampScroll()
}

internal fun mayAffectFolds(s: String): Boolean {
    for (c in s) {
        when (c) {
            '\n', '\r', '{', '}', '(', ')', '[', ']', '/', '*', '"', '\'', ';', '#' -> return true
        }
    }
    return false
}
