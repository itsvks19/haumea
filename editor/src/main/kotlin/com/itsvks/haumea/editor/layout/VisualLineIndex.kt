package com.itsvks.haumea.editor.layout

import kotlin.math.max
import kotlin.math.min

/**
 * Tracks how many visual rows each document line takes (`0` for folded or hidden lines,
 * `1` for normal lines, and more than `1` for wrapped lines or lines with extra rows).
 */
internal class VisualLineIndex(initialCount: Int) {

    private var size = max(1, initialCount)
    private var uniform = true
    private var heights: IntArray? = null
    private var bit: IntArray? = null
    private var totalRows = size

    private fun ensureMaterialized() {
        if (!uniform) return
        uniform = false

        val h = heights.let { existing ->
            if (existing != null && existing.size >= size) {
                existing.fill(1, 0, size)
                existing
            } else {
                IntArray(size) { 1 }
            }
        }

        heights = h

        if (bit == null || bit!!.size < size + 1) {
            bit = IntArray(size + 1)
        }
        rebuildBit()
    }

    private fun rebuildBit() {
        val h = heights ?: return
        val b = bit ?: return
        b.fill(0, 0, size + 1)

        var total = 0
        for (i in 0 until size) {
            val v = h[i]
            total += v
            val idx = i + 1
            b[idx] += v
            val parent = idx + (idx and -idx)
            if (parent <= size) b[parent] += b[idx]
        }

        totalRows = total
    }

    /**
     * Resets all lines from `0` (inclusive) to [newSize] (exclusive) to visual height `1`.
     */
    fun resetUniform(newSize: Int) {
        size = max(1, newSize)
        uniform = true
        totalRows = size
    }

    /**
     * Resets visual heights from `0` (inclusive) to [newSize] (exclusive) while keeping merged
     * [hiddenRanges] hidden.
     */
    fun resetHidden(newSize: Int, hiddenRanges: List<IntRange>) {
        if (hiddenRanges.isEmpty()) {
            resetUniform(newSize)
            return
        }

        size = max(1, newSize)
        uniform = false

        val h = heights.let { existing ->
            if (existing != null && existing.size >= size) existing
            else IntArray(size)
        }
        h.fill(1, 0, size)

        for (r in hiddenRanges) {
            val lo = max(0, r.first)
            val hi = min(size, r.last + 1)
            if (lo < hi) h.fill(0, lo, hi)
        }
        heights = h

        if (bit == null || bit!!.size < size + 1) {
            bit = IntArray(size + 1)
        }
        rebuildBit()
    }

    fun reset(newSize: Int, hiddenPredicate: ((Int) -> Boolean)? = null) {
        if (hiddenPredicate == null) {
            resetUniform(newSize)
            return
        }
        size = max(1, newSize)

        var anyZero = false
        var h: IntArray? = null
        for (i in 0 until size) {
            if (hiddenPredicate(i)) {
                if (!anyZero) {
                    anyZero = true
                    h = heights.let { existing ->
                        if (existing != null && existing.size >= size) existing
                        else IntArray(size)
                    }
                    h.fill(1, 0, i)
                }
                h!![i] = 0
            } else if (anyZero) {
                h!![i] = 1
            }
        }

        if (!anyZero) {
            resetUniform(size)
            return
        }

        uniform = false
        heights = h
        if (bit == null || bit!!.size < size + 1) {
            bit = IntArray(size + 1)
        }
        rebuildBit()
    }

    /**
     * Clears measured wrap heights back to 1 (preserving 0 for folded/hidden lines).
     */
    fun resetWrapHeights(hiddenRanges: List<IntRange>) {
        if (uniform && hiddenRanges.isEmpty()) return

        if (hiddenRanges.isEmpty()) {
            resetUniform(size)
            return
        }

        val h = heights
        if (uniform || h == null) {
            resetHidden(size, hiddenRanges)
            return
        }

        // only rebuild if any visible line actually had height != 1
        var changed = false
        var rangeIdx = 0
        val nRanges = hiddenRanges.size

        for (i in 0 until size) {
            while (rangeIdx < nRanges && hiddenRanges[rangeIdx].last < i) rangeIdx++
            val hidden = rangeIdx < nRanges && i >= hiddenRanges[rangeIdx].first
            val target = if (hidden) 0 else 1
            if (h[i] != target) {
                h[i] = target
                changed = true
            }
        }

        if (changed) rebuildBit()
    }

    fun resetWrapHeights(hiddenPredicate: ((Int) -> Boolean)? = null) {
        if (uniform && hiddenPredicate == null) return

        if (hiddenPredicate == null) {
            resetUniform(size)
            return
        }

        if (uniform) {
            reset(size, hiddenPredicate)
            return
        }

        val h = heights ?: return
        var changed = false

        for (i in 0 until size) {
            val target = if (hiddenPredicate(i)) 0 else 1
            if (h[i] != target) {
                h[i] = target
                changed = true
            }
        }

        if (changed) rebuildBit()
    }

    fun total(): Int = totalRows

    fun heightOf(line: Int): Int {
        if (line !in 0 until size) return 0
        return if (uniform) 1 else heights!![line]
    }

    /**
     * Sets the visual row count for [line] and returns `new - old`.
     */
    fun set(line: Int, value: Int): Int {
        if (line !in 0 until size) return 0

        val v = max(0, value)
        if (uniform) {
            if (v == 1) return 0
            ensureMaterialized()
        }

        val h = heights!!
        val b = bit!!
        val old = h[line]
        val delta = v - old
        if (delta == 0) return 0

        h[line] = v
        totalRows += delta

        var idx = line + 1
        while (idx <= size) {
            b[idx] += delta
            idx += idx and -idx
        }
        return delta
    }

    /**
     * Returns the starting visual row (0-based) for [exclusiveEnd].
     */
    fun prefixSum(exclusiveEnd: Int): Int {
        val clamped = exclusiveEnd.coerceIn(0, size)
        if (uniform) return clamped

        val b = bit!!
        var idx = clamped
        var sum = 0
        while (idx > 0) {
            sum += b[idx]
            idx -= idx and -idx
        }
        return sum
    }

    /**
     * Returns the first 0-based document line whose cumulative visual row sum exceeds [row].
     */
    fun findLineAtRow(row: Int): Int {
        if (totalRows <= 0) return 0

        val target = row.coerceIn(0, totalRows - 1)
        if (uniform) return target.coerceIn(0, size - 1)

        val b = bit!!
        var idx = 0
        var bitMask = Integer.highestOneBit(size)
        var rem = target

        while (bitMask != 0) {
            val next = idx + bitMask
            if (next <= size && b[next] <= rem) {
                rem -= b[next]
                idx = next
            }
            bitMask = bitMask ushr 1
        }
        return idx.coerceIn(0, size - 1)
    }

    fun nextVisibleLine(fromExclusive: Int): Int {
        if (uniform) return if (fromExclusive + 1 < size) fromExclusive + 1 else -1

        val h = heights!!
        var i = fromExclusive + 1

        while (i < size) {
            if (h[i] > 0) return i
            i++
        }
        return -1
    }

    fun prevVisibleLine(fromExclusive: Int): Int {
        if (uniform) return if (fromExclusive - 1 >= 0) fromExclusive - 1 else -1
        val h = heights!!
        var i = fromExclusive - 1

        while (i >= 0) {
            if (h[i] > 0) return i
            i--
        }
        return -1
    }
}
