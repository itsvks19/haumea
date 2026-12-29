package com.itsvks.haumea.editor.internal.rendering

import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.ResolvedTextDirection
import com.itsvks.haumea.editor.layout.CachedLine
import com.itsvks.haumea.text.mayContainBidi
import com.itsvks.haumea.text.mergeVisualRuns
import kotlin.math.max
import kotlin.math.min

/**
 * Calls [block] for each contiguous horizontal piece between [displayStart] (inclusive) and
 * [displayEnd] (exclusive), splitting across wrapped rows and mixed LTR/RTL runs.
 *
 * Offsets are display offsets (after inlay hints), and `left`/`right` are unscaled X coordinates
 * relative to the start of the line text (always `left < right`).
 */
internal inline fun TextLayoutResult.forEachVisualSegment(
    displayStart: Int,
    displayEnd: Int,
    block: (visualLine: Int, left: Float, right: Float) -> Unit,
) {
    val text = layoutInput.text
    val maxOffset = text.length
    val start = displayStart.coerceIn(0, maxOffset)
    val end = displayEnd.coerceIn(start, maxOffset)
    if (start >= end) return

    val firstVisualLine = getLineForOffset(start)
    val lastVisualLine = getLineForOffset((end - 1).coerceAtLeast(start))
    val scanStart = getLineStart(firstVisualLine)
    val scanEnd = getLineEnd(lastVisualLine, visibleEnd = true).coerceAtLeast(end)
    val hasBidi = mayContainBidi(text, scanStart, scanEnd)

    for (visualLine in firstVisualLine..lastVisualLine) {
        val lineStartOffset = getLineStart(visualLine)
        val lineEndOffset = getLineEnd(visualLine, visibleEnd = true).coerceAtLeast(lineStartOffset)
        val segmentStart = if (visualLine == firstVisualLine) start else lineStartOffset
        val segmentEnd = if (visualLine == lastVisualLine) end else lineEndOffset
        if (segmentStart >= segmentEnd) continue

        if (!hasBidi && getParagraphDirection(segmentStart) == ResolvedTextDirection.Ltr) {
            val left = getHorizontalPosition(segmentStart, true)
            val right = if (segmentEnd >= lineEndOffset) {
                getLineRight(visualLine)
            } else {
                getHorizontalPosition(segmentEnd, true)
            }
            if (right > left) block(visualLine, left, right)
        } else {
            val rawRuns = ArrayList<Pair<Float, Float>>(segmentEnd - segmentStart)

            var index = segmentStart
            while (index < segmentEnd) {
                if (text[index].isLowSurrogate() && index > segmentStart) {
                    index++
                    continue
                }
                val box = getBoundingBox(index)
                val left = min(box.left, box.right)
                val right = max(box.left, box.right)
                if (right > left) rawRuns.add(left to right)
                index++
            }

            for ([left, right] in mergeVisualRuns(rawRuns)) {
                block(visualLine, left, right)
            }
        }
    }
}

/**
 * Calls [block] for each contiguous horizontal piece between [displayStart] (inclusive) and
 * [displayEnd] (exclusive). Uses [charWidth] directly when this line has no [layout].
 */
internal inline fun CachedLine.forEachSegment(
    displayStart: Int,
    displayEnd: Int,
    charWidth: Float,
    block: (visualLine: Int, left: Float, right: Float) -> Unit,
) {
    val lineLayout = layout
    if (lineLayout == null) {
        val maxOffset = text.length
        val start = displayStart.coerceIn(0, maxOffset)
        val end = displayEnd.coerceIn(start, maxOffset)
        if (start < end) block(0, start * charWidth, end * charWidth)
        return
    }
    lineLayout.forEachVisualSegment(displayStart, displayEnd, block)
}
