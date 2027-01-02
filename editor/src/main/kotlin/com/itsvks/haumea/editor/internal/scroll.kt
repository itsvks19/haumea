package com.itsvks.haumea.editor.internal

import com.itsvks.haumea.editor.EditorState
import kotlin.math.max

internal fun EditorState.contentHeightPxD(
    lineHeight: Float = lineHeightPx,
    viewportHeightPx: Float = viewportHeight.toFloat(),
): Double = visualIndex.total().toDouble() * lineHeight.toDouble() +
    settings.extraBottomSpacePx(lineHeight, viewportHeightPx).toDouble()

internal fun EditorState.contentHeightPx(
    lineHeight: Float = lineHeightPx,
    viewportHeightPx: Float = viewportHeight.toFloat(),
): Float = contentHeightPxD(lineHeight, viewportHeightPx).toFloat()

internal fun EditorState.maxScrollYPxD(
    lineHeight: Float = lineHeightPx,
    viewportHeightPx: Float = viewportHeight.toFloat(),
): Double = (contentHeightPxD(lineHeight, viewportHeightPx) - viewportHeightPx.toDouble()).coerceAtLeast(0.0)

internal fun EditorState.maxScrollYPx(
    lineHeight: Float = lineHeightPx,
    viewportHeightPx: Float = viewportHeight.toFloat(),
): Float = maxScrollYPxD(lineHeight, viewportHeightPx).toFloat()

internal fun EditorState.contentWidthPx(
    charWidth: Float = charWidthPx,
): Float = max(maxLineWidth, maxDecorationWidth) + settings.extraRightSpacePx(charWidth)

internal fun EditorState.maxScrollXPx(
    charWidth: Float = charWidthPx,
    codeWidthPx: Float = (viewportWidth - textStartXPx),
): Float = (contentWidthPx(charWidth) - codeWidthPx).coerceAtLeast(0f)

internal fun EditorState.clampScrollImpl() {
    if (lineHeightPx <= 0f || viewportHeight <= 0) return
    val maxY = maxScrollYPxD(lineHeightPx, viewportHeight.toFloat())
    if (scrollYD > maxY) setScrollYD(maxY)
    if (settings.wordWrap) scrollX = 0f
}

internal fun EditorState.scrollToLineImpl(line: Int) {
    val target = line.coerceIn(0, max(0, lineCount - 1))
    revealLine(target)
    val curLineH = lineHeightPx.coerceAtLeast(1f)
    val maxY = maxScrollYPxD(curLineH, viewportHeight.toFloat())
    setScrollYD((visualIndex.prefixSum(target).toDouble() * curLineH.toDouble()).coerceIn(0.0, maxY))
    version++
}

internal fun EditorState.scrollToBottomImpl() {
    val curLineH = lineHeightPx.coerceAtLeast(1f)
    val maxY = maxScrollYPxD(curLineH, viewportHeight.toFloat())
    setScrollYD(maxY)
    version++
}

internal fun EditorState.setScrollPositionImpl(x: Float, y: Float) {
    scrollX = if (settings.wordWrap) 0f else x.coerceIn(0f, maxScrollXPx())
    val curLineH = lineHeightPx.coerceAtLeast(1f)
    setScrollYD(y.toDouble().coerceIn(0.0, maxScrollYPxD(curLineH, viewportHeight.toFloat())))
    version++
}

internal fun EditorState.isAtBottomImpl(thresholdPx: Float): Boolean {
    if (viewportHeight <= 0 || lineHeightPx <= 0f) return true
    val maxY = maxScrollYPxD(lineHeightPx, viewportHeight.toFloat())
    return scrollYD >= (maxY - thresholdPx.coerceAtLeast(0f).toDouble())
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
internal fun computeScrollFromThumbTopD(
    thumbTop: Float,
    viewportPx: Float,
    contentPx: Double,
    thumbSize: Float,
): Double {
    if (viewportPx <= 0f || contentPx <= viewportPx.toDouble()) return 0.0
    val maxThumbTop = (viewportPx - thumbSize).coerceAtLeast(1f).toDouble()
    val maxScroll = (contentPx - viewportPx.toDouble()).coerceAtLeast(0.0)
    return (thumbTop.toDouble().coerceIn(0.0, maxThumbTop) / maxThumbTop) * maxScroll
}

internal fun computeScrollFromThumbTop(
    thumbTop: Float,
    viewportPx: Float,
    contentPx: Float,
    thumbSize: Float,
): Float = computeScrollFromThumbTopD(thumbTop, viewportPx, contentPx.toDouble(), thumbSize).toFloat()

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
