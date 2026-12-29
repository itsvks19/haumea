package com.itsvks.haumea.editor.internal

import com.itsvks.haumea.editor.EditorState
import kotlin.math.max

internal fun EditorState.contentHeightPx(
    lineHeight: Float = lineHeightPx,
    viewportHeightPx: Float = viewportHeight.toFloat(),
): Float = visualIndex.total() * lineHeight + settings.extraBottomSpacePx(lineHeight, viewportHeightPx)

internal fun EditorState.maxScrollYPx(
    lineHeight: Float = lineHeightPx,
    viewportHeightPx: Float = viewportHeight.toFloat(),
): Float = (contentHeightPx(lineHeight, viewportHeightPx) - viewportHeightPx).coerceAtLeast(0f)

internal fun EditorState.contentWidthPx(
    charWidth: Float = charWidthPx,
): Float = max(maxLineWidth, maxDecorationWidth) + settings.extraRightSpacePx(charWidth)

internal fun EditorState.maxScrollXPx(
    charWidth: Float = charWidthPx,
    codeWidthPx: Float = (viewportWidth - textStartXPx),
): Float = (contentWidthPx(charWidth) - codeWidthPx).coerceAtLeast(0f)

internal fun EditorState.clampScrollImpl() {
    if (lineHeightPx <= 0f || viewportHeight <= 0) return
    val maxY = maxScrollYPx(lineHeightPx, viewportHeight.toFloat())
    if (scrollY > maxY) scrollY = maxY
    if (settings.wordWrap) scrollX = 0f
}

internal fun EditorState.scrollToLineImpl(line: Int) {
    val target = line.coerceIn(0, max(0, lineCount - 1))
    revealLine(target)
    val curLineH = lineHeightPx.coerceAtLeast(1f)
    val maxY = maxScrollYPx(curLineH, viewportHeight.toFloat())
    scrollY = (visualIndex.prefixSum(target) * curLineH).coerceIn(0f, maxY)
    version++
}

/**
 * Computes `(thumbTopPx, thumbSizePx)` for a scrollbar track, or null when content fits
 * within the viewport.
 */
internal fun computeThumbGeometry(
    viewportPx: Float,
    contentPx: Float,
    scrollPx: Float,
    minThumbPx: Float,
): Pair<Float, Float>? {
    if (viewportPx <= 0f || contentPx <= viewportPx + 1f) return null

    val thumbSize = (viewportPx * (viewportPx / contentPx))
        .coerceIn(minThumbPx.coerceAtMost(viewportPx), viewportPx)

    val maxScroll = (contentPx - viewportPx).coerceAtLeast(1f)
    val maxThumbTop = (viewportPx - thumbSize).coerceAtLeast(0f)
    val thumbTop = (scrollPx.coerceIn(0f, maxScroll) / maxScroll) * maxThumbTop

    return thumbTop to thumbSize
}

/**
 * Maps a dragged scrollbar thumb top position back to the document scroll offset.
 */
internal fun computeScrollFromThumbTop(
    thumbTop: Float,
    viewportPx: Float,
    contentPx: Float,
    thumbSize: Float,
): Float {
    if (viewportPx <= 0f || contentPx <= viewportPx) return 0f
    val maxThumbTop = (viewportPx - thumbSize).coerceAtLeast(1f)
    val maxScroll = (contentPx - viewportPx).coerceAtLeast(0f)
    return (thumbTop.coerceIn(0f, maxThumbTop) / maxThumbTop) * maxScroll
}

internal fun computeEdgeAutoScrollDelta(
    posPx: Float,
    edgeStartPx: Float,
    edgeEndPx: Float,
    zonePx: Float,
    maxSpeedPx: Float,
): Float {
    if (zonePx <= 0f || edgeEndPx <= edgeStartPx) return 0f

    return when {
        posPx < edgeStartPx + zonePx -> {
            val factor = ((edgeStartPx + zonePx - posPx) / zonePx).coerceIn(0f, 1.5f)
            -factor * maxSpeedPx
        }

        posPx > edgeEndPx - zonePx -> {
            val factor = ((posPx - (edgeEndPx - zonePx)) / zonePx).coerceIn(0f, 1.5f)
            factor * maxSpeedPx
        }

        else -> 0f
    }
}
