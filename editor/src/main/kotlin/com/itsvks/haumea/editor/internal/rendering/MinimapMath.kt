package com.itsvks.haumea.editor.internal.rendering

import com.itsvks.haumea.editor.internal.computeThumbGeometry
import kotlin.math.max
import kotlin.math.min

/**
 * Math helpers for mapping document lines onto the minimap scrollbar track.
 */
internal object MinimapMath {
    const val MIN_CHAR_ROW_PITCH_PX = 4.5f

    data class TrackLayout(
        val contentHeightPx: Float,
        val rowPitchPx: Float,
        val barHeightPx: Float,
        val step: Int,
        val sliderTop: Float,
        val sliderHeight: Float,
    )

    fun computeSampleStep(totalLines: Int, maxSampledLines: Int): Int {
        val safeTotal = totalLines.coerceAtLeast(1)
        val safeMax = maxSampledLines.coerceAtLeast(1)
        return max(1, (safeTotal + safeMax - 1) / safeMax)
    }

    /**
     * Returns `true` when rows are tall enough to render miniature characters clearly.
     */
    fun shouldDrawCharacters(renderCharacters: Boolean, rowPitchPx: Float): Boolean =
        renderCharacters && rowPitchPx >= MIN_CHAR_ROW_PITCH_PX

    /**
     * Computes row pitch, sampling step, and slider bounds so the draggable thumb matches the
     * lines currently visible in the viewport.
     */
    fun computeTrackLayout(
        totalLines: Int,
        maxSampledLines: Int,
        trackHeight: Float,
        viewportHeight: Float,
        scrollContentHeight: Float,
        scrollY: Float,
        maxRowPitchPx: Float,
        minThumbPx: Float,
    ): TrackLayout {
        val safeLines = totalLines.coerceAtLeast(1)
        val safeTrackHeight = trackHeight.coerceAtLeast(1f)
        val fittedPitch = safeTrackHeight / safeLines
        val rowPitch = min(maxRowPitchPx.coerceAtLeast(1f), fittedPitch).coerceAtLeast(0.5f)
        val contentHeight = min(safeTrackHeight, safeLines * rowPitch).coerceAtLeast(rowPitch)
        val barHeight = (rowPitch * 0.72f).coerceIn(1f, 3.5f)
        val sampleCap = min(maxSampledLines.coerceAtLeast(1), safeTrackHeight.toInt().coerceAtLeast(1))
        val step = computeSampleStep(safeLines, sampleCap)

        val geometry = computeThumbGeometry(safeTrackHeight, scrollContentHeight, scrollY, minThumbPx)
        val sliderTop: Float
        val sliderHeight: Float
        if (geometry != null) {
            val [top, height] = geometry
            sliderTop = top
            sliderHeight = height
        } else {
            val visibleFraction = if (scrollContentHeight > 0f) {
                (viewportHeight / scrollContentHeight).coerceIn(0.05f, 1f)
            } else {
                1f
            }
            sliderTop = 0f
            sliderHeight = (contentHeight * visibleFraction).coerceIn(min(minThumbPx, safeTrackHeight), safeTrackHeight)
        }

        return TrackLayout(
            contentHeightPx = contentHeight,
            rowPitchPx = rowPitch,
            barHeightPx = barHeight,
            step = step,
            sliderTop = sliderTop,
            sliderHeight = sliderHeight,
        )
    }

    /**
     * Maps a 0-based document line to its Y offset inside the minimap track.
     */
    fun lineToY(line: Int, totalLines: Int, contentHeightPx: Float): Float {
        if (totalLines <= 0) return 0f
        return (line.coerceIn(0, totalLines - 1).toFloat() / totalLines.toFloat()) * contentHeightPx
    }

    /**
     * Extracts non-whitespace column pairs (`startColumn`, `endColumn`) from [line], capped at
     * [maxColumns].
     */
    fun extractTokenRuns(
        line: String,
        maxColumns: Int = 100,
        tabWidth: Int = 4,
    ): IntArray {
        if (line.isEmpty()) return IntArray(0)
        val out = ArrayList<Int>(8)
        var column = 0
        var runStart = -1
        var runEnd = -1
        var index = 0
        while (index < line.length && column < maxColumns) {
            when (line[index]) {
                ' ', '\r' -> column++
                '\t' -> column += tabWidth
                else -> {
                    if (runStart < 0) {
                        runStart = column
                        runEnd = column + 1
                    } else if (column - runEnd <= 0) {
                        runEnd = column + 1
                    } else {
                        out.add(runStart)
                        out.add(runEnd)
                        runStart = column
                        runEnd = column + 1
                    }
                    column++
                }
            }
            index++
        }
        if (runStart in 0..<runEnd) {
            out.add(runStart)
            out.add(runEnd)
        }
        return IntArray(out.size) { out[it] }
    }
}
