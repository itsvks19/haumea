package com.itsvks.haumea.demo

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageBitmapConfig
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.PaintingStyle
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

object DemoGutterIcons {

    val starVector: ImageVector by lazy {
        ImageVector.Builder(
            name = "DemoStar",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).addPath(
            pathData = PathParser().parsePathString(
                "M12,17.27L18.18,21l-1.64,-7.03L22,9.24l-7.19,-0.61L12,2 9.19,8.63 2,9.24l5.46,4.73L5.82,21z"
            ).toNodes(),
            fill = SolidColor(Color.White),
        ).build()
    }

    val badgeBitmap: ImageBitmap by lazy {
        val sizePx = 48
        val bitmap = ImageBitmap(sizePx, sizePx, ImageBitmapConfig.Argb8888)
        val canvas = Canvas(bitmap)

        val bgPaint = Paint().apply {
            isAntiAlias = true
            color = Color(0xFF2E7D32)
            style = PaintingStyle.Fill
        }
        canvas.drawRoundRect(
            left = 4f,
            top = 4f,
            right = sizePx - 4f,
            bottom = sizePx - 4f,
            radiusX = 12f,
            radiusY = 12f,
            paint = bgPaint,
        )

        val checkPaint = Paint().apply {
            isAntiAlias = true
            color = Color.White
            style = PaintingStyle.Stroke
            strokeWidth = 5f
            strokeCap = StrokeCap.Round
            strokeJoin = StrokeJoin.Round
        }
        val checkPath = Path().apply {
            moveTo(13f, 25f)
            lineTo(21f, 33f)
            lineTo(35f, 16f)
        }
        canvas.drawPath(checkPath, checkPaint)
        bitmap
    }

    val shieldPainter: Painter = object : Painter() {
        override val intrinsicSize = Size(48f, 48f)

        override fun DrawScope.onDraw() {
            val w = size.width
            val h = size.height
            val cx = w * 0.5f
            val cy = h * 0.5f
            val path = Path().apply {
                moveTo(cx, h * 0.08f)
                lineTo(w * 0.90f, cy)
                lineTo(cx, h * 0.92f)
                lineTo(w * 0.10f, cy)
                close()
            }
            drawPath(
                path = path,
                brush = Brush.linearGradient(
                    colors = listOf(Color(0xFF4FC3F7), Color(0xFF7C4DFF)),
                    start = Offset.Zero,
                    end = Offset(w, h),
                ),
            )
            drawRoundRect(
                color = Color.White.copy(alpha = 0.85f),
                topLeft = Offset(cx - w * 0.14f, cy - h * 0.14f),
                size = Size(w * 0.28f, h * 0.28f),
                cornerRadius = CornerRadius(w * 0.08f, h * 0.08f),
                style = Stroke(width = (minOf(w, h) * 0.09f).coerceAtLeast(1.5f)),
            )
        }
    }
}
