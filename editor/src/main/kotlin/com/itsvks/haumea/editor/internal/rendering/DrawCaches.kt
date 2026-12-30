package com.itsvks.haumea.editor.internal.rendering

import android.graphics.Paint
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageBitmapConfig
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.vector.VectorGroup
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection

internal class WhitespaceBatch {
    var dotBuffer = FloatArray(1024)
    var dotLength = 0
    var lineBuffer = FloatArray(512)
    var lineLength = 0

    fun reset() {
        dotLength = 0
        lineLength = 0
    }

    fun addDot(x: Float, y: Float) {
        if (dotLength + 2 > dotBuffer.size) {
            dotBuffer = dotBuffer.copyOf(dotBuffer.size * 2)
        }
        dotBuffer[dotLength++] = x
        dotBuffer[dotLength++] = y
    }

    fun addLine(x0: Float, y0: Float, x1: Float, y1: Float) {
        if (lineLength + 4 > lineBuffer.size) {
            lineBuffer = lineBuffer.copyOf(lineBuffer.size * 2)
        }
        lineBuffer[lineLength++] = x0
        lineBuffer[lineLength++] = y0
        lineBuffer[lineLength++] = x1
        lineBuffer[lineLength++] = y1
    }
}

/**
 * Reusable per-editor draw buffers and small text-layout caches.
 */
internal class DrawCaches(
    private val measurer: TextMeasurer,
    private val foldPillStyle: TextStyle,
    private val codeLensStyle: TextStyle,
    private val ghostExtraStyle: TextStyle,
    val vectorIconBitmaps: HashMap<Pair<ImageVector, Int>, ImageBitmap> = HashMap(),
) {
    val pillLayouts = HashMap<String, TextLayoutResult>()
    val lensLayouts = HashMap<String, TextLayoutResult>()
    val annotationLayouts = HashMap<String, TextLayoutResult>()
    val inlineDiagLayouts = HashMap<String, TextLayoutResult>()
    val ghostExtraLayouts = HashMap<String, TextLayoutResult>()
    val reusablePath = Path()
    val visibleLines = ArrayList<Int>(64)
    val visibleYs = ArrayList<Float>(64)
    val stickyLinesBuffer = IntArray(12)
    val stickyEndsBuffer = IntArray(12)
    val stickyDrawLines = IntArray(12)
    val stickyDrawYs = FloatArray(12)
    val bracketStroke = Stroke(1f)
    val whitespaceBatch = WhitespaceBatch()
    val whitespaceDotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeCap = Paint.Cap.ROUND
        style = Paint.Style.STROKE
    }
    val whitespaceLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeCap = Paint.Cap.ROUND
        style = Paint.Style.STROKE
    }
    private val lineNumberKeys = IntArray(LINE_NUMBER_CACHE_SIZE) { -1 }
    private val lineNumberValues = arrayOfNulls<String>(LINE_NUMBER_CACHE_SIZE)

    fun lineNumberText(line: Int): String {
        val slot = line and LINE_NUMBER_CACHE_MASK
        val cached = lineNumberValues[slot]
        if (cached != null && lineNumberKeys[slot] == line) {
            return cached
        }
        val text = (line + 1).toString()
        lineNumberKeys[slot] = line
        lineNumberValues[slot] = text
        return text
    }

    private companion object {
        const val LINE_NUMBER_CACHE_SIZE = 512
        const val LINE_NUMBER_CACHE_MASK = LINE_NUMBER_CACHE_SIZE - 1
    }

    fun vectorBitmapFor(vector: ImageVector, sizePx: Int, density: Density): ImageBitmap {
        val dim = sizePx.coerceIn(16, 128)
        val key = vector to dim
        return vectorIconBitmaps.getOrPut(key) {
            if (vectorIconBitmaps.size >= 64) vectorIconBitmaps.clear()
            rasterizeImageVector(vector, dim, density)
        }
    }

    fun pillLayoutFor(text: String): TextLayoutResult =
        pillLayouts.getOrPut(text) {
            measurer.measure(AnnotatedString(text), foldPillStyle, softWrap = false, maxLines = 1, skipCache = true)
        }

    fun lensLayoutFor(text: String): TextLayoutResult =
        lensLayouts.getOrPut(text) {
            measurer.measure(AnnotatedString(text), codeLensStyle, softWrap = false, maxLines = 1, skipCache = true)
        }

    fun ghostExtraLayoutFor(text: String): TextLayoutResult =
        ghostExtraLayouts.getOrPut(text) {
            measurer.measure(AnnotatedString(text), ghostExtraStyle, softWrap = false, maxLines = 1, skipCache = true)
        }
}

private fun rasterizeImageVector(vector: ImageVector, dimPx: Int, density: Density): ImageBitmap {
    val bitmap = ImageBitmap(dimPx, dimPx, ImageBitmapConfig.Argb8888)
    val canvas = Canvas(bitmap)
    val drawScope = CanvasDrawScope()
    val scaleX = if (vector.viewportWidth > 0f) dimPx / vector.viewportWidth else 1f
    val scaleY = if (vector.viewportHeight > 0f) dimPx / vector.viewportHeight else 1f
    val defaultTint = if (vector.tintColor != Color.Unspecified) vector.tintColor else Color.White

    fun DrawScope.drawGroup(group: VectorGroup, path: Path) {
        val hasClip = group.clipPathData.isNotEmpty()
        fun renderChildren() {
            for (node in group) {
                when (node) {
                    is VectorGroup -> {
                        translate(node.translationX, node.translationY) {
                            rotate(node.rotation, Offset(node.pivotX, node.pivotY)) {
                                scale(node.scaleX, node.scaleY, Offset(node.pivotX, node.pivotY)) {
                                    drawGroup(node, path)
                                }
                            }
                        }
                    }

                    is VectorPath -> {
                        path.reset()
                        PathParser().addPathNodes(node.pathData).toPath(path)
                        path.fillType = node.pathFillType
                        val fillBrush = node.fill ?: if (node.stroke == null) SolidColor(defaultTint) else null
                        if (fillBrush != null) {
                            drawPath(path = path, brush = fillBrush, alpha = node.fillAlpha)
                        }
                        val strokeBrush = node.stroke
                        if (strokeBrush != null && node.strokeLineWidth > 0f) {
                            drawPath(
                                path = path,
                                brush = strokeBrush,
                                alpha = node.strokeAlpha,
                                style = Stroke(
                                    width = node.strokeLineWidth,
                                    miter = node.strokeLineMiter,
                                    cap = node.strokeLineCap,
                                    join = node.strokeLineJoin,
                                ),
                            )
                        }
                    }
                }
            }
        }
        if (hasClip) {
            val clip = Path()
            PathParser().addPathNodes(group.clipPathData).toPath(clip)
            clipPath(clip) { renderChildren() }
        } else {
            renderChildren()
        }
    }

    drawScope.draw(
        density = density,
        layoutDirection = LayoutDirection.Ltr,
        canvas = canvas,
        size = Size(dimPx.toFloat(), dimPx.toFloat()),
    ) {
        scale(scaleX, scaleY, Offset.Zero) {
            drawGroup(vector.root, Path())
        }
    }
    return bitmap
}

@Composable
internal fun rememberDrawCaches(
    measurer: TextMeasurer,
    metrics: EditorMetrics,
): DrawCaches {
    val vectorCache = remember { HashMap<Pair<ImageVector, Int>, ImageBitmap>() }
    return remember(
        measurer,
        metrics.foldPillStyle,
        metrics.codeLensStyle,
        metrics.inlineDiagStyle,
        metrics.ghostExtraStyle
    ) {
        DrawCaches(measurer, metrics.foldPillStyle, metrics.codeLensStyle, metrics.ghostExtraStyle, vectorCache)
    }
}
