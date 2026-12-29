package com.itsvks.haumea.style.gutter

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector

sealed interface GutterIcon {
    data class Breakpoint(val color: Color = Color(0xFFE53935)) : GutterIcon

    data class Error(val color: Color = Color(0xFFDB5860)) : GutterIcon
    data class Warning(val color: Color = Color(0xFFE6A700)) : GutterIcon
    data class Info(val color: Color = Color(0xFF3574F0)) : GutterIcon
    data class Play(val color: Color = Color(0xFF4CAF50)) : GutterIcon
    data class Bookmark(val color: Color = Color(0xFF3574F0)) : GutterIcon
    data class Lightbulb(val color: Color = Color(0xFFFFCA28)) : GutterIcon
    data class Added(val color: Color = Color(0xFF4E9A51)) : GutterIcon
    data class Modified(val color: Color = Color(0xFF3E86A0)) : GutterIcon
    data class Deleted(val color: Color = Color(0xFFDB5860)) : GutterIcon

    data class Vector(val imageVector: ImageVector, val tint: Color? = null) : GutterIcon
    data class Image(val bitmap: ImageBitmap, val tint: Color? = null) : GutterIcon
    data class Painter(val painter: androidx.compose.ui.graphics.painter.Painter, val tint: Color? = null) : GutterIcon

    data class Custom(val drawer: DrawScope.(center: Offset, size: Float) -> Unit) : GutterIcon
}

fun ImageVector.asGutterIcon(tint: Color? = null): GutterIcon = GutterIcon.Vector(this, tint)
fun ImageBitmap.asGutterIcon(tint: Color? = null): GutterIcon = GutterIcon.Image(this, tint)
fun Painter.asGutterIcon(tint: Color? = null): GutterIcon = GutterIcon.Painter(this, tint)
