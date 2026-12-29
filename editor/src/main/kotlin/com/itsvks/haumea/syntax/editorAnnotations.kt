package com.itsvks.haumea.syntax

import android.util.SparseArray
import androidx.core.util.isEmpty
import androidx.core.util.size
import com.itsvks.haumea.language.fold.FoldRange
import com.itsvks.haumea.text.TextRange
import com.itsvks.haumea.text.search.SearchMatch
import kotlin.math.max

internal fun <T> shiftSparse(
    array: SparseArray<T>,
    editLine: Int,
    oldLastLine: Int,
    delta: Int,
    lineCount: Int,
) {
    if (array.isEmpty()) return

    val entries = ArrayList<Pair<Int, T>>(array.size)

    for (k in 0 until array.size) {
        val key = array.keyAt(k)
        val value = array.valueAt(k)

        val newKey = when {
            key <= editLine -> key
            key > oldLastLine -> key + delta
            else -> continue
        }

        if (newKey in 0 until lineCount) {
            entries.add(newKey to value)
        }
    }

    array.clear()
    for ([k, v] in entries) array.put(k, v)
}

internal fun shiftLspFolds(
    foldMap: SparseArray<FoldRange>,
    collapsedStarts: HashSet<Int>,
    editLine: Int,
    oldLastLine: Int,
    delta: Int,
) {
    val updatedFolds = ArrayList<FoldRange>(foldMap.size)
    val updatedCollapsed = HashSet<Int>()

    for (k in 0 until foldMap.size) {
        val fold = foldMap.valueAt(k)
        val newStartLine = when {
            fold.startLine <= editLine -> fold.startLine
            fold.startLine > oldLastLine -> (fold.startLine + delta).coerceAtLeast(0)
            else -> continue
        }
        val newEndLine = when {
            fold.endLine < editLine -> fold.endLine
            else -> (fold.endLine + delta).coerceAtLeast(newStartLine)
        }
        if (newEndLine > newStartLine) {
            updatedFolds.add(fold.copy(startLine = newStartLine, endLine = newEndLine))
            if (fold.startLine in collapsedStarts) {
                updatedCollapsed.add(newStartLine)
            }
        }
    }

    foldMap.clear()
    for (fold in updatedFolds) foldMap.put(fold.startLine, fold)
    collapsedStarts.clear()
    collapsedStarts.addAll(updatedCollapsed)
}

internal fun shiftCollapsedStarts(
    collapsedStarts: HashSet<Int>,
    editLine: Int,
    oldLastLine: Int,
    delta: Int,
) {
    if (collapsedStarts.isEmpty()) return
    val shifted = HashSet<Int>()
    for (s in collapsedStarts) {
        val ns = when {
            s <= editLine -> s
            s > oldLastLine -> (s + delta).coerceAtLeast(0)
            else -> continue
        }
        shifted.add(ns)
    }
    collapsedStarts.clear()
    collapsedStarts.addAll(shifted)
}

internal fun rebuildSearchMatchesByLine(
    target: SparseArray<ArrayList<SearchMatch>>,
    matches: List<SearchMatch>,
    lineCount: Int,
) {
    target.clear()
    val maxLine = max(0, lineCount - 1)

    for (match in matches) {
        val start = match.range.startLine.coerceIn(0, maxLine)
        val end = match.range.endLine.coerceIn(start, maxLine)

        for (line in start..end) {
            val existing = target.get(line)
            if (existing == null) {
                target.put(line, arrayListOf(match))
            } else {
                existing.add(match)
            }
        }
    }
}

internal fun unpackSearchMatches(flat: IntArray): List<SearchMatch> {
    val n = flat.size / 6
    if (n <= 0) return emptyList()
    val out = ArrayList<SearchMatch>(n)
    var i = 0
    repeat(n) {
        out.add(
            SearchMatch(
                range = TextRange(flat[i + 2], flat[i + 3], flat[i + 4], flat[i + 5]),
                startOffset = flat[i],
                endOffset = flat[i + 1],
            )
        )
        i += 6
    }
    return out
}
