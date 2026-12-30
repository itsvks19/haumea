package com.itsvks.haumea.editor.internal

import androidx.core.util.isEmpty
import androidx.core.util.size
import com.itsvks.haumea.editor.EditorState
import com.itsvks.haumea.event.FoldToggled
import com.itsvks.haumea.language.fold.FoldKind
import com.itsvks.haumea.language.fold.FoldRange
import kotlin.math.max
import kotlin.math.min

internal class PackedFoldSnapshot(
    val starts: IntArray,
    val ends: IntArray,
    val kinds: ByteArray,
    val regionStarts: IntArray,
    val regionEnds: IntArray,
    val regionParents: IntArray,
)

internal fun buildPackedFoldSnapshot(raw: IntArray, maxLine: Int): PackedFoldSnapshot {
    val capacity = raw.size / 3
    if (capacity == 0) {
        return PackedFoldSnapshot(
            starts = EditorState.EMPTY_INT_ARRAY,
            ends = EditorState.EMPTY_INT_ARRAY,
            kinds = EditorState.EMPTY_BYTE_ARRAY,
            regionStarts = EditorState.EMPTY_INT_ARRAY,
            regionEnds = EditorState.EMPTY_INT_ARRAY,
            regionParents = EditorState.EMPTY_INT_ARRAY,
        )
    }

    val starts = IntArray(capacity)
    val ends = IntArray(capacity)
    val kinds = ByteArray(capacity)
    var count = 0
    var regionCount = 0
    var i = 0
    while (i + 2 < raw.size) {
        val s = raw[i].coerceIn(0, maxLine)
        val e = raw[i + 1].coerceIn(s, maxLine)
        val kindByte = when (raw[i + 2]) {
            1 -> 1.toByte()
            2 -> 2.toByte()
            else -> 0.toByte()
        }
        if (e > s) {
            starts[count] = s
            ends[count] = e
            kinds[count] = kindByte
            count++
            if (kindByte == 0.toByte()) regionCount++
        }
        i += 3
    }

    val fStarts = if (count == capacity) starts else starts.copyOf(count)
    val fEnds = if (count == capacity) ends else ends.copyOf(count)
    val fKinds = if (count == capacity) kinds else kinds.copyOf(count)

    if (regionCount == 0) {
        return PackedFoldSnapshot(
            starts = fStarts,
            ends = fEnds,
            kinds = fKinds,
            regionStarts = EditorState.EMPTY_INT_ARRAY,
            regionEnds = EditorState.EMPTY_INT_ARRAY,
            regionParents = EditorState.EMPTY_INT_ARRAY,
        )
    }

    val rStarts = IntArray(regionCount)
    val rEnds = IntArray(regionCount)
    val rParents = IntArray(regionCount) { -1 }
    var stack = IntArray(min(regionCount, 64))
    var sp = 0
    var rIdx = 0
    for (k in 0 until count) {
        if (fKinds[k] != 0.toByte()) continue
        val s = fStarts[k]
        val e = fEnds[k]
        rStarts[rIdx] = s
        rEnds[rIdx] = e
        while (sp > 0 && rEnds[stack[sp - 1]] < e) sp--
        if (sp > 0) rParents[rIdx] = stack[sp - 1]
        if (sp == stack.size) stack = stack.copyOf(stack.size * 2)
        stack[sp++] = rIdx
        rIdx++
    }

    return PackedFoldSnapshot(
        starts = fStarts,
        ends = fEnds,
        kinds = fKinds,
        regionStarts = rStarts,
        regionEnds = rEnds,
        regionParents = rParents,
    )
}

internal fun EditorState.clearAutoFolds() {
    autoFoldStarts = EditorState.EMPTY_INT_ARRAY
    autoFoldEnds = EditorState.EMPTY_INT_ARRAY
    autoFoldKinds = EditorState.EMPTY_BYTE_ARRAY
    autoFoldPlaceholders.clear()
}

internal fun EditorState.foldRangeCount(): Int = if (useLspFolds) foldMap.size else autoFoldStarts.size

private fun foldKindFromByte(kind: Byte): FoldKind = when (kind.toInt()) {
    1 -> FoldKind.Comment
    2 -> FoldKind.Imports
    else -> FoldKind.Region
}

private fun EditorState.findAutoFoldIndex(line: Int): Int {
    val starts = autoFoldStarts
    var lo = 0
    var hi = starts.size - 1
    while (lo <= hi) {
        val mid = (lo + hi) ushr 1
        val v = starts[mid]
        if (v < line) lo = mid + 1
        else if (v > line) hi = mid - 1
        else return mid
    }
    return -1
}

internal fun EditorState.foldRangeAtImpl(line: Int): FoldRange? {
    if (useLspFolds) return foldMap.get(line)
    val idx = findAutoFoldIndex(line)
    if (idx < 0) return null
    val s = autoFoldStarts[idx]
    val e = autoFoldEnds[idx]
    val kind = foldKindFromByte(autoFoldKinds[idx])
    val placeholder = autoFoldPlaceholders.get(s)
        ?: if (kind == FoldKind.Imports) "... (${e - s + 1} lines)" else "..."
    return FoldRange(s, e, kind, placeholder)
}

internal fun EditorState.rebuildRegionFoldIndex() {
    if (!useLspFolds) {
        val count = autoFoldStarts.size
        var regionCount = 0
        for (k in 0 until count) {
            if (autoFoldKinds[k] == 0.toByte() && autoFoldEnds[k] > autoFoldStarts[k]) regionCount++
        }
        if (regionCount == 0) {
            regionFoldStarts = EditorState.EMPTY_INT_ARRAY
            regionFoldEnds = EditorState.EMPTY_INT_ARRAY
            regionFoldParents = EditorState.EMPTY_INT_ARRAY
            return
        }
        val starts = IntArray(regionCount)
        val ends = IntArray(regionCount)
        val parents = IntArray(regionCount) { -1 }
        var stack = IntArray(min(regionCount, 64))
        var sp = 0
        var idx = 0
        for (k in 0 until count) {
            if (autoFoldKinds[k] != 0.toByte() || autoFoldEnds[k] <= autoFoldStarts[k]) continue
            val e = autoFoldEnds[k]
            starts[idx] = autoFoldStarts[k]
            ends[idx] = e
            while (sp > 0 && ends[stack[sp - 1]] < e) sp--
            if (sp > 0) parents[idx] = stack[sp - 1]
            if (sp == stack.size) stack = stack.copyOf(stack.size * 2)
            stack[sp++] = idx
            idx++
        }
        regionFoldStarts = starts
        regionFoldEnds = ends
        regionFoldParents = parents
        return
    }
    val total = foldMap.size
    if (total == 0) {
        regionFoldStarts = EditorState.EMPTY_INT_ARRAY
        regionFoldEnds = EditorState.EMPTY_INT_ARRAY
        regionFoldParents = EditorState.EMPTY_INT_ARRAY
        return
    }

    var regionCount = 0
    for (k in 0 until total) {
        val r = foldMap.valueAt(k)
        if (r.kind == FoldKind.Region && r.endLine > r.startLine) {
            regionCount++
        }
    }
    if (regionCount == 0) {
        regionFoldStarts = EditorState.EMPTY_INT_ARRAY
        regionFoldEnds = EditorState.EMPTY_INT_ARRAY
        regionFoldParents = EditorState.EMPTY_INT_ARRAY
        return
    }

    val starts = IntArray(regionCount)
    val ends = IntArray(regionCount)
    val parents = IntArray(regionCount) { -1 }
    val stack = IntArray(min(regionCount, 64))
    var sp = 0
    var activeStack = stack
    var idx = 0

    for (k in 0 until total) {
        val r = foldMap.valueAt(k)
        if (r.kind != FoldKind.Region || r.endLine <= r.startLine) continue

        starts[idx] = r.startLine
        ends[idx] = r.endLine
        while (sp > 0 && ends[activeStack[sp - 1]] < r.endLine) {
            sp--
        }
        if (sp > 0) {
            parents[idx] = activeStack[sp - 1]
        }
        if (sp == activeStack.size) {
            activeStack = activeStack.copyOf(activeStack.size * 2)
        }
        activeStack[sp++] = idx
        idx++
    }

    regionFoldStarts = starts
    regionFoldEnds = ends
    regionFoldParents = parents
}

internal fun EditorState.collectStickyLinesImpl(
    firstVisibleLine: Int,
    outLines: IntArray,
    outEnds: IntArray,
    probeLine: Int,
): Int {
    if (!settings.stickyLines || probeLine <= 0) return 0
    val starts = regionFoldStarts
    val n = starts.size
    if (n == 0) return 0

    val limit = min(settings.maxStickyLines.coerceAtLeast(1), min(outLines.size, outEnds.size))
    if (limit <= 0) return 0

    // binary search for the last region starting strictly before probeLine
    var lo = 0
    var hi = n - 1
    var candidate = -1
    while (lo <= hi) {
        val mid = (lo + hi) ushr 1
        if (starts[mid] < probeLine) {
            candidate = mid
            lo = mid + 1
        } else {
            hi = mid - 1
        }
    }
    if (candidate < 0) return 0

    val ends = regionFoldEnds
    val parents = regionFoldParents
    var ancLines = stickyAncestorLines
    var ancEnds = stickyAncestorEnds
    var ancCount = 0

    var idx = candidate
    while (idx >= 0) {
        val s = starts[idx]
        val e = ends[idx]
        if (e > firstVisibleLine && !isFolded(s) && !isLineHidden(s)) {
            if (ancCount == ancLines.size) {
                ancLines = ancLines.copyOf(ancLines.size * 2)
                ancEnds = ancEnds.copyOf(ancEnds.size * 2)
                stickyAncestorLines = ancLines
                stickyAncestorEnds = ancEnds
            }
            ancLines[ancCount] = s
            ancEnds[ancCount] = e
            ancCount++
        }
        idx = parents[idx]
    }
    if (ancCount == 0) return 0

    // reverse so outermost enclosing region is placed first, capped at limit
    var count = 0
    for (i in ancCount - 1 downTo 0) {
        if (count >= limit) break
        outLines[count] = ancLines[i]
        outEnds[count] = ancEnds[i]
        count++
    }
    return count
}

internal fun EditorState.setFoldRangesImpl(ranges: List<FoldRange>) {
    foldJob?.cancel()
    foldJob = null
    useLspFolds = true
    clearAutoFolds()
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
    rebuildRegionFoldIndex()
    rebuildHiddenRanges()
}

internal fun EditorState.clearFoldRangesImpl() {
    useLspFolds = false
    foldMap.clear()
    clearAutoFolds()
    collapsedStarts.clear()
    rebuildRegionFoldIndex()
    if (settings.autoFoldEnabled && buffer.hasGrammar) {
        refreshAutoFolds()
    } else {
        rebuildHiddenRanges()
    }
}

internal fun EditorState.applyPackedFoldSnapshot(snapshot: PackedFoldSnapshot) {
    foldMap.clear()
    autoFoldPlaceholders.clear()
    autoFoldStarts = snapshot.starts
    autoFoldEnds = snapshot.ends
    autoFoldKinds = snapshot.kinds
    regionFoldStarts = snapshot.regionStarts
    regionFoldEnds = snapshot.regionEnds
    regionFoldParents = snapshot.regionParents

    if (collapsedStarts.isNotEmpty()) {
        val iter = collapsedStarts.iterator()
        while (iter.hasNext()) {
            if (findAutoFoldIndex(iter.next()) < 0) iter.remove()
        }
    }
    rebuildHiddenRanges()
}

internal fun EditorState.applyRawFoldRanges(raw: IntArray) {
    applyPackedFoldSnapshot(buildPackedFoldSnapshot(raw, max(0, lineCount - 1)))
}

internal fun EditorState.refreshAutoFolds() {
    if (!settings.autoFoldEnabled || useLspFolds || !buffer.hasGrammar) return
    if (length > EditorState.SYNC_PARSE_LIMIT) {
        scheduleAsyncFolds()
        return
    }
    applyRawFoldRanges(buffer.foldingRanges())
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
    if (useLspFolds) {
        foldMap.put(range.startLine, updated)
    } else {
        autoFoldPlaceholders.put(range.startLine, resolved)
    }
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
    val raw = foldRangeAtImpl(line) ?: return false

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
    if (useLspFolds) {
        if (foldMap.isEmpty()) return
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
        return
    }
    val starts = autoFoldStarts
    if (starts.isEmpty()) return
    var coveredUntil = -1
    var changed = false
    for (i in starts.indices) {
        val s = starts[i]
        if (s <= coveredUntil) continue
        val e = autoFoldEnds[i]
        val kind = foldKindFromByte(autoFoldKinds[i])
        ensureResolvedFoldPlaceholder(FoldRange(s, e, kind, if (kind == FoldKind.Imports) "... (${e - s + 1} lines)" else "..."))
        if (collapsedStarts.add(s)) changed = true
        coveredUntil = e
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
    if (useLspFolds) {
        for (k in 0 until foldMap.size) {
            (val startLine, val kind) = foldMap.valueAt(k)
            if (kind == FoldKind.Imports && collapsedStarts.add(startLine)) {
                changed = true
            }
        }
    } else {
        for (k in autoFoldStarts.indices) {
            if (autoFoldKinds[k] == 2.toByte() && collapsedStarts.add(autoFoldStarts[k])) {
                changed = true
            }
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
        val r = foldRangeAtImpl(s)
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
            (val startLine, val endLine) = foldRangeAtImpl(s) ?: continue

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
