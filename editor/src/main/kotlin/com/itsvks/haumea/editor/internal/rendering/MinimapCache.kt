package com.itsvks.haumea.editor.internal.rendering

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import com.itsvks.haumea.editor.EditorState
import com.itsvks.haumea.editor.settings.MinimapOptions
import com.itsvks.haumea.style.EditorColors
import com.itsvks.haumea.style.toStyleTable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min
import android.graphics.Canvas as AndroidCanvas

/**
 * Offscreen bitmap cache for the minimap scrollbar.
 */
internal class MinimapCache {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var renderJob: Job? = null
    private var requestId = 0
    private var disposed = false
    private var bitmap: Bitmap? = null

    var readyTick by mutableIntStateOf(0)
        private set

    private var requestedKey: MinimapKey? = null

    val borderStroke = Stroke(width = 1f)

    private data class MinimapKey(
        val textVersion: Int,
        val langId: String,
        val widthPx: Int,
        val heightPx: Int,
        val colorsHash: Int,
        val maxLines: Int,
        val rowPitch: Float,
        val totalLines: Int,
        val renderCharacters: Boolean,
        val typefaceHash: Int,
    )

    fun getOrRender(
        state: EditorState,
        colors: EditorColors,
        options: MinimapOptions,
        typeface: Typeface,
        widthPx: Int,
        heightPx: Int,
        layout: MinimapMath.TrackLayout,
    ): Bitmap? {
        // subscribe draw pass so the frame redraws once background rendering finishes
        @Suppress("UNUSED_EXPRESSION") readyTick

        if (disposed || widthPx <= 2 || heightPx <= 2) return null

        val totalLines = state.lineCount.coerceAtLeast(1)
        val key = MinimapKey(
            textVersion = state.textVersion,
            langId = state.language.id,
            widthPx = widthPx,
            heightPx = heightPx,
            colorsHash = colors.text.hashCode() * 31 + colors.syntax.hashCode(),
            maxLines = options.maxSampledLines,
            rowPitch = layout.rowPitchPx,
            totalLines = totalLines,
            renderCharacters = options.renderCharacters,
            typefaceHash = typeface.hashCode(),
        )
        val existing = bitmap
        if (key == requestedKey) {
            return if (existing != null && !existing.isRecycled) existing else null
        }

        requestedKey = key
        renderJob?.cancel()

        val myRequestId = ++requestId
        val snapshot = state.buffer.snapshot()
        val syntaxTable = colors.syntax.toStyleTable()
        val useSyntax = state.buffer.hasGrammar && syntaxTable.isNotEmpty() && totalLines <= 4_000
        val spans = if (useSyntax) state.buffer.highlightLines(0, totalLines) else null
        val defaultTextColor = colors.text
        val tabWidth = state.settings.indentSize.coerceIn(1, 8)
        val step = layout.step
        val maxSampled = options.maxSampledLines
        val renderCharacters = options.renderCharacters
        val contentHeight = layout.contentHeightPx
        val rowPitchPx = layout.rowPitchPx
        val barHeightPx = layout.barHeightPx

        renderJob = scope.launch {
            var newBitmap: Bitmap? = null
            try {
                val packedLines = snapshot.sampleMinimapLines(step, maxSampled)
                if (!isActive || disposed) return@launch

                val targetBitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
                newBitmap = targetBitmap
                val canvas = AndroidCanvas(targetBitmap)
                val blockPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
                val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.LEFT }
                val padLeft = 5f
                val padRight = 3f
                val drawWidth = (widthPx - padLeft - padRight).coerceAtLeast(1f)
                val drawCharacters = MinimapMath.shouldDrawCharacters(renderCharacters, rowPitchPx)
                val defaultArgb = defaultTextColor.copy(alpha = if (drawCharacters) 0.65f else 0.45f).toArgb()

                val charWidth: Float
                val charBaselineOffset: Float
                if (drawCharacters) {
                    textPaint.typeface = typeface
                    textPaint.textSize = (rowPitchPx * 0.85f).coerceIn(3.5f, 8.5f)
                    val fontMetrics = textPaint.fontMetrics
                    charBaselineOffset = (rowPitchPx - (fontMetrics.bottom - fontMetrics.top)) * 0.5f - fontMetrics.top
                    charWidth = textPaint.measureText("0").coerceAtLeast(1.4f)
                } else {
                    charWidth = max(0.65f, drawWidth / 96f)
                    charBaselineOffset = 0f
                }
                val maxColumns = if (drawCharacters) (drawWidth / charWidth).toInt().coerceIn(24, 96) else 96

                val styleArgbs = if (spans != null) {
                    IntArray(syntaxTable.size) { index ->
                        syntaxTable[index]
                            ?.color
                            ?.copy(alpha = if (drawCharacters) 0.85f else 0.72f)
                            ?.toArgb() ?: defaultArgb
                    }
                } else null

                var spanIndex = 0
                val packedLength = packedLines.length
                var position = 0
                var line = 0
                while (line < totalLines && position <= packedLength && isActive) {
                    val newlineIndex = packedLines.indexOf('\n', position)
                    val lineEnd = if (newlineIndex < 0) packedLength else newlineIndex
                    val y = MinimapMath.lineToY(line, totalLines, contentHeight)
                    val yEnd = y + barHeightPx

                    if (y > heightPx) break

                    if (lineEnd > position) {
                        if (spans != null) {
                            while (spanIndex + 3 < spans.size && spans[spanIndex] < line) {
                                spanIndex += 4
                            }
                        }

                        var column = 0
                        var spanPointer = spanIndex
                        var index = position
                        while (index < lineEnd && column < maxColumns) {
                            when (packedLines[index]) {
                                ' ', '\r' -> {
                                    column++
                                    index++
                                }

                                '\t' -> {
                                    column += tabWidth
                                    index++
                                }

                                else -> {
                                    val runStart = column
                                    val startChar = index
                                    while (index < lineEnd && column < maxColumns) {
                                        val ch = packedLines[index]
                                        if (ch == ' ' || ch == '\t' || ch == '\r') break
                                        column++
                                        index++
                                    }

                                    val runEnd = column
                                    val argb = if (spans != null && styleArgbs != null) {
                                        val startColumn = startChar - position
                                        val endColumn = index - position

                                        while (spanPointer + 3 < spans.size &&
                                            spans[spanPointer] == line &&
                                            spans[spanPointer + 2] <= startColumn
                                        ) {
                                            spanPointer += 4
                                        }

                                        val styleId = if (spanPointer + 3 < spans.size &&
                                            spans[spanPointer] == line &&
                                            spans[spanPointer + 1] < endColumn &&
                                            spans[spanPointer + 2] > startColumn
                                        ) spans[spanPointer + 3] else 0

                                        if (styleId in 1 until styleArgbs.size) styleArgbs[styleId] else defaultArgb
                                    } else {
                                        defaultArgb
                                    }

                                    val x0 = padLeft + runStart * charWidth
                                    if (drawCharacters) {
                                        textPaint.color = argb
                                        canvas.drawText(
                                            packedLines,
                                            startChar,
                                            index,
                                            x0,
                                            y + charBaselineOffset,
                                            textPaint
                                        )
                                    } else {
                                        blockPaint.color = argb
                                        val x1 = min(padLeft + drawWidth, padLeft + runEnd * charWidth)
                                        if (x1 > x0) {
                                            canvas.drawRect(x0, y, max(x0 + 1f, x1), yEnd, blockPaint)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (newlineIndex < 0) break
                    position = lineEnd + 1
                    line += step
                }

                if (!isActive || disposed) {
                    targetBitmap.recycle()
                    newBitmap = null
                    return@launch
                }

                withContext(Dispatchers.Main.immediate) {
                    if (disposed || myRequestId != requestId) {
                        targetBitmap.recycle()
                    } else {
                        bitmap = targetBitmap
                        newBitmap = null
                        readyTick++
                    }
                }
            } finally {
                newBitmap?.recycle()
                snapshot.free()
            }
        }
        return if (existing != null && !existing.isRecycled) existing else null
    }

    fun dispose() {
        disposed = true
        renderJob?.cancel()
        scope.cancel()
        bitmap = null
    }
}
