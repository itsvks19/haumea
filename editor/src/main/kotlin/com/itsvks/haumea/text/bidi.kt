package com.itsvks.haumea.text

import kotlin.math.abs

/**
 * Conservative check for RTL/BiDi characters in [text] from [start] (inclusive) to [end] (exclusive).
 */
internal fun mayContainBidi(
    text: CharSequence,
    start: Int = 0,
    end: Int = text.length,
): Boolean {
    val lo = start.coerceIn(0, text.length)
    val hi = end.coerceIn(lo, text.length)

    var i = lo
    while (i < hi) {
        val code = text[i].code

        // skip for all chars below Hebrew block (U+0590) as there is no RTL blocks below U+0590
        if (code >= 0x0590) {
            when (code) {
                0x200F -> return true // Right-to-Left Mark (RLM)
                in 0x0590..0x08FF -> return true // Hebrew, Arabic, Syriac, Thaana, NKo, Samaritan, Mandaic
                in 0x202A..0x202E -> return true // LRE, RLE, PDF, LRO, RLO
                in 0x2066..0x2069 -> return true // LRI, RLI, FSI, PDI
                in 0xD800..0xDFFF -> return true // SMP surrogate pairs (may include RTL scripts)
                in 0xFB1D..0xFDFF -> return true // Hebrew & Arabic Presentation Forms-A
                in 0xFE70..0xFEFF -> return true // Arabic Presentation Forms-B
            }
        }
        i++
    }
    return false
}

internal fun mergeVisualRuns(
    runs: List<Pair<Float, Float>>,
    gapTolerance: Float = 1.5f,
): List<Pair<Float, Float>> {

    if (runs.size <= 1) {
        return if (runs.isEmpty()) emptyList()
        else {
            (val first, val second) = runs[0]
            val lo = minOf(first, second)
            val hi = maxOf(first, second)
            if (hi > lo) listOf(lo to hi) else emptyList()
        }
    }

    val normalized = ArrayList<Pair<Float, Float>>(runs.size)
    for (i in runs.indices) {
        val lo = minOf(runs[i].first, runs[i].second)
        val hi = maxOf(runs[i].first, runs[i].second)
        if (hi > lo) normalized.add(lo to hi)
    }
    if (normalized.isEmpty()) return emptyList()
    normalized.sortWith(compareBy({ it.first }, { it.second }))

    val merged = ArrayList<Pair<Float, Float>>(normalized.size)
    var currentLeft = normalized[0].first
    var currentRight = normalized[0].second
    for (i in 1 until normalized.size) {
        val nextLeft = normalized[i].first
        val nextRight = normalized[i].second
        if (nextLeft <= currentRight + gapTolerance) {
            if (nextRight > currentRight) currentRight = nextRight
        } else {
            merged.add(currentLeft to currentRight)
            currentLeft = nextLeft
            currentRight = nextRight
        }
    }
    merged.add(currentLeft to currentRight)
    return merged
}

/**
 * Nearest stop visually right ([moveRight]) or left of [currentOffset],
 * or `null` at that edge of the line. [stops] are `(offset, caretX)` on one visual line.
 */
internal fun pickVisualNeighborOffset(
    stops: List<Pair<Int, Float>>,
    currentOffset: Int,
    moveRight: Boolean,
    epsilon: Float = 0.25f,
): Int? {
    if (stops.isEmpty()) return null

    val currentX = stops.firstOrNull { it.first == currentOffset }?.second ?: return null
    var bestOffset: Int? = null
    var bestDistance = Float.POSITIVE_INFINITY

    for (i in stops.indices) {
        val off = stops[i].first
        val x = stops[i].second
        if (off == currentOffset) continue

        val delta = x - currentX
        val matchesDir = if (moveRight) delta > epsilon else delta < -epsilon
        if (!matchesDir) continue

        val distance = abs(delta)
        if (distance < bestDistance) {
            bestDistance = distance
            bestOffset = off
        }
    }
    return bestOffset
}
