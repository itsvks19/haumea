package com.itsvks.haumea.editor.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

//icons from https://fonts.google.com/icons

internal val ArrowDownward by lazy(mode = LazyThreadSafetyMode.NONE) {
    ImageVector.Builder(
        name = "ArrowDownward",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        path(
            fill = SolidColor(Color.Black),
            fillAlpha = 1f,
            stroke = null,
            strokeAlpha = 1f,
            strokeLineWidth = 1f,
            strokeLineCap = StrokeCap.Butt,
            strokeLineJoin = StrokeJoin.Bevel,
            strokeLineMiter = 1f,
            pathFillType = PathFillType.NonZero,
        ) {
            moveTo(11f, 14.2f)
            verticalLineTo(6f)
            quadTo(11f, 5.57f, 11.29f, 5.29f)
            reflectiveQuadTo(12f, 5f)
            reflectiveQuadToRelative(0.71f, 0.29f)
            reflectiveQuadTo(13f, 6f)
            verticalLineToRelative(8.2f)
            lineToRelative(2.9f, -2.9f)
            quadToRelative(0.28f, -0.28f, 0.7f, -0.28f)
            reflectiveQuadToRelative(0.7f, 0.28f)
            reflectiveQuadTo(17.58f, 12f)
            reflectiveQuadTo(17.3f, 12.7f)
            lineToRelative(-4.6f, 4.6f)
            quadTo(12.4f, 17.6f, 12f, 17.6f)
            reflectiveQuadTo(11.3f, 17.3f)
            lineTo(6.7f, 12.7f)
            quadTo(6.43f, 12.43f, 6.43f, 12f)
            reflectiveQuadTo(6.7f, 11.3f)
            reflectiveQuadTo(7.4f, 11.02f)
            reflectiveQuadTo(8.1f, 11.3f)
            lineTo(11f, 14.2f)
            close()
        }
    }.build()
}

internal val ArrowUpward by lazy(mode = LazyThreadSafetyMode.NONE) {
    ImageVector.Builder(
        name = "ArrowUpward",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        path(
            fill = SolidColor(Color.Black),
            fillAlpha = 1f,
            stroke = null,
            strokeAlpha = 1f,
            strokeLineWidth = 1f,
            strokeLineCap = StrokeCap.Butt,
            strokeLineJoin = StrokeJoin.Bevel,
            strokeLineMiter = 1f,
            pathFillType = PathFillType.NonZero,
        ) {
            moveTo(11f, 8.8f)
            lineTo(8.1f, 11.7f)
            quadTo(7.83f, 11.98f, 7.4f, 11.98f)
            reflectiveQuadTo(6.7f, 11.7f)
            reflectiveQuadTo(6.43f, 11f)
            reflectiveQuadTo(6.7f, 10.3f)
            lineTo(11.3f, 5.7f)
            quadTo(11.6f, 5.4f, 12f, 5.4f)
            reflectiveQuadToRelative(0.7f, 0.3f)
            lineToRelative(4.6f, 4.6f)
            quadToRelative(0.27f, 0.28f, 0.27f, 0.7f)
            reflectiveQuadTo(17.3f, 11.7f)
            reflectiveQuadToRelative(-0.7f, 0.28f)
            reflectiveQuadTo(15.9f, 11.7f)
            lineTo(13f, 8.8f)
            verticalLineTo(17f)
            quadToRelative(0f, 0.43f, -0.29f, 0.71f)
            reflectiveQuadTo(12f, 18f)
            reflectiveQuadTo(11.29f, 17.71f)
            quadTo(11f, 17.43f, 11f, 17f)
            verticalLineTo(8.8f)
            close()
        }
    }.build()
}

internal val Undo by lazy(mode = LazyThreadSafetyMode.NONE) {
    ImageVector.Builder(
        name = "Undo",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        path(
            fill = SolidColor(Color.Black),
            fillAlpha = 1f,
            stroke = null,
            strokeAlpha = 1f,
            strokeLineWidth = 1f,
            strokeLineCap = StrokeCap.Butt,
            strokeLineJoin = StrokeJoin.Bevel,
            strokeLineMiter = 1f,
            pathFillType = PathFillType.NonZero,
        ) {
            moveTo(8f, 19f)
            quadTo(7.58f, 19f, 7.29f, 18.71f)
            quadTo(7f, 18.43f, 7f, 18f)
            reflectiveQuadTo(7.29f, 17.29f)
            reflectiveQuadTo(8f, 17f)
            horizontalLineToRelative(6.1f)
            quadToRelative(1.57f, 0f, 2.74f, -1f)
            reflectiveQuadTo(18f, 13.5f)
            reflectiveQuadTo(16.84f, 11f)
            reflectiveQuadTo(14.1f, 10f)
            horizontalLineTo(7.8f)
            lineToRelative(1.9f, 1.9f)
            quadToRelative(0.28f, 0.28f, 0.28f, 0.7f)
            quadToRelative(0f, 0.42f, -0.28f, 0.7f)
            reflectiveQuadTo(9f, 13.58f)
            quadToRelative(-0.42f, 0f, -0.7f, -0.28f)
            lineTo(4.7f, 9.7f)
            quadTo(4.55f, 9.55f, 4.49f, 9.38f)
            reflectiveQuadTo(4.43f, 9f)
            reflectiveQuadTo(4.49f, 8.63f)
            reflectiveQuadTo(4.7f, 8.3f)
            lineTo(8.3f, 4.7f)
            quadTo(8.58f, 4.42f, 9f, 4.42f)
            quadToRelative(0.43f, 0f, 0.7f, 0.28f)
            quadTo(9.98f, 4.97f, 9.98f, 5.4f)
            reflectiveQuadTo(9.7f, 6.1f)
            lineTo(7.8f, 8f)
            horizontalLineToRelative(6.3f)
            quadToRelative(2.43f, 0f, 4.16f, 1.57f)
            reflectiveQuadTo(20f, 13.5f)
            reflectiveQuadToRelative(-1.74f, 3.93f)
            quadTo(16.53f, 19f, 14.1f, 19f)
            horizontalLineTo(8f)
            close()
        }
    }.build()
}

internal val Redo by lazy(mode = LazyThreadSafetyMode.NONE) {
    ImageVector.Builder(
        name = "Redo",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        path(
            fill = SolidColor(Color.Black),
            fillAlpha = 1f,
            stroke = null,
            strokeAlpha = 1f,
            strokeLineWidth = 1f,
            strokeLineCap = StrokeCap.Butt,
            strokeLineJoin = StrokeJoin.Bevel,
            strokeLineMiter = 1f,
            pathFillType = PathFillType.NonZero,
        ) {
            moveTo(16.2f, 10f)
            horizontalLineTo(9.9f)
            quadTo(8.33f, 10f, 7.16f, 11f)
            reflectiveQuadTo(6f, 13.5f)
            reflectiveQuadTo(7.16f, 16f)
            reflectiveQuadTo(9.9f, 17f)
            horizontalLineTo(16f)
            quadToRelative(0.43f, 0f, 0.71f, 0.29f)
            reflectiveQuadTo(17f, 18f)
            reflectiveQuadToRelative(-0.29f, 0.71f)
            reflectiveQuadTo(16f, 19f)
            horizontalLineTo(9.9f)
            quadTo(7.48f, 19f, 5.74f, 17.43f)
            reflectiveQuadTo(4f, 13.5f)
            reflectiveQuadTo(5.74f, 9.57f)
            reflectiveQuadTo(9.9f, 8f)
            horizontalLineToRelative(6.3f)
            lineTo(14.3f, 6.1f)
            quadTo(14.03f, 5.82f, 14.03f, 5.4f)
            reflectiveQuadTo(14.3f, 4.7f)
            quadTo(14.58f, 4.42f, 15f, 4.42f)
            reflectiveQuadTo(15.7f, 4.7f)
            lineToRelative(3.6f, 3.6f)
            quadToRelative(0.15f, 0.15f, 0.21f, 0.33f)
            reflectiveQuadTo(19.58f, 9f)
            reflectiveQuadTo(19.51f, 9.38f)
            reflectiveQuadTo(19.3f, 9.7f)
            lineToRelative(-3.6f, 3.6f)
            quadTo(15.43f, 13.58f, 15f, 13.58f)
            reflectiveQuadTo(14.3f, 13.3f)
            reflectiveQuadTo(14.03f, 12.6f)
            reflectiveQuadTo(14.3f, 11.9f)
            lineTo(16.2f, 10f)
            close()
        }
    }.build()
}

internal val ViewColumn2 by lazy(mode = LazyThreadSafetyMode.NONE) {
    ImageVector.Builder(
        name = "ViewColumn2",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        path(
            fill = SolidColor(Color.Black),
            fillAlpha = 1f,
            stroke = null,
            strokeAlpha = 1f,
            strokeLineWidth = 1f,
            strokeLineCap = StrokeCap.Butt,
            strokeLineJoin = StrokeJoin.Bevel,
            strokeLineMiter = 1f,
            pathFillType = PathFillType.NonZero,
        ) {
            moveTo(15f, 21f)
            quadToRelative(-0.82f, 0f, -1.41f, -0.59f)
            reflectiveQuadTo(13f, 19f)
            verticalLineTo(5f)
            quadTo(13f, 4.17f, 13.59f, 3.59f)
            reflectiveQuadTo(15f, 3f)
            horizontalLineToRelative(4f)
            quadToRelative(0.83f, 0f, 1.41f, 0.59f)
            reflectiveQuadTo(21f, 5f)
            verticalLineTo(19f)
            quadToRelative(0f, 0.82f, -0.59f, 1.41f)
            reflectiveQuadTo(19f, 21f)
            horizontalLineTo(15f)
            close()
            moveTo(15f, 5f)
            verticalLineTo(19f)
            horizontalLineToRelative(4f)
            verticalLineTo(5f)
            horizontalLineTo(15f)
            close()
            moveTo(5f, 21f)
            quadTo(4.18f, 21f, 3.59f, 20.41f)
            reflectiveQuadTo(3f, 19f)
            verticalLineTo(5f)
            quadTo(3f, 4.17f, 3.59f, 3.59f)
            reflectiveQuadTo(5f, 3f)
            horizontalLineTo(9f)
            quadToRelative(0.83f, 0f, 1.41f, 0.59f)
            reflectiveQuadTo(11f, 5f)
            verticalLineTo(19f)
            quadToRelative(0f, 0.82f, -0.59f, 1.41f)
            reflectiveQuadTo(9f, 21f)
            horizontalLineTo(5f)
            close()
            moveTo(5f, 5f)
            verticalLineTo(19f)
            horizontalLineTo(9f)
            verticalLineTo(5f)
            horizontalLineTo(5f)
            close()
            moveTo(19f, 5f)
            horizontalLineTo(15f)
            horizontalLineToRelative(4f)
            close()
            moveTo(9f, 5f)
            horizontalLineTo(5f)
            horizontalLineTo(9f)
            close()
        }
    }.build()
}

internal val ViewColumn by lazy(mode = LazyThreadSafetyMode.NONE) {
    ImageVector.Builder(
        name = "ViewColumn",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        path(
            fill = SolidColor(Color.Black),
            fillAlpha = 1f,
            stroke = null,
            strokeAlpha = 1f,
            strokeLineWidth = 1f,
            strokeLineCap = StrokeCap.Butt,
            strokeLineJoin = StrokeJoin.Bevel,
            strokeLineMiter = 1f,
            pathFillType = PathFillType.NonZero,
        ) {
            moveTo(3.03f, 17f)
            verticalLineTo(7f)
            quadToRelative(0f, -0.82f, 0.59f, -1.41f)
            reflectiveQuadTo(5.03f, 5f)
            horizontalLineTo(19f)
            quadToRelative(0.83f, 0f, 1.41f, 0.59f)
            quadTo(21f, 6.18f, 21f, 7f)
            verticalLineTo(17f)
            quadToRelative(0f, 0.82f, -0.59f, 1.41f)
            reflectiveQuadTo(19f, 19f)
            horizontalLineTo(5.03f)
            quadTo(4.2f, 19f, 3.61f, 18.41f)
            reflectiveQuadTo(3.03f, 17f)
            close()
            moveTo(5f, 17f)
            horizontalLineTo(8.33f)
            verticalLineTo(7f)
            horizontalLineTo(5f)
            verticalLineTo(17f)
            close()
            moveToRelative(5.33f, 0f)
            horizontalLineToRelative(3.32f)
            verticalLineTo(7f)
            horizontalLineTo(10.33f)
            verticalLineTo(17f)
            close()
            moveToRelative(5.32f, 0f)
            horizontalLineToRelative(3.33f)
            verticalLineTo(7f)
            horizontalLineTo(15.65f)
            verticalLineTo(17f)
            close()
        }
    }.build()
}

internal val ViewStream by lazy(mode = LazyThreadSafetyMode.NONE) {
    ImageVector.Builder(
        name = "ViewStream",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        path(
            fill = SolidColor(Color.Black),
            fillAlpha = 1f,
            stroke = null,
            strokeAlpha = 1f,
            strokeLineWidth = 1f,
            strokeLineCap = StrokeCap.Butt,
            strokeLineJoin = StrokeJoin.Bevel,
            strokeLineMiter = 1f,
            pathFillType = PathFillType.NonZero,
        ) {
            moveTo(19f, 17f)
            verticalLineTo(13f)
            horizontalLineTo(5f)
            verticalLineToRelative(4f)
            horizontalLineTo(19f)
            close()
            moveToRelative(0f, -6f)
            verticalLineTo(7f)
            horizontalLineTo(5f)
            verticalLineToRelative(4f)
            horizontalLineTo(19f)
            close()
            moveTo(5f, 19f)
            quadTo(4.18f, 19f, 3.59f, 18.41f)
            reflectiveQuadTo(3f, 17f)
            verticalLineTo(7f)
            quadTo(3f, 6.18f, 3.59f, 5.59f)
            reflectiveQuadTo(5f, 5f)
            horizontalLineTo(19f)
            quadToRelative(0.83f, 0f, 1.41f, 0.59f)
            quadTo(21f, 6.18f, 21f, 7f)
            verticalLineTo(17f)
            quadToRelative(0f, 0.82f, -0.59f, 1.41f)
            reflectiveQuadTo(19f, 19f)
            horizontalLineTo(5f)
            close()
        }
    }.build()
}

internal val CloseSmall by lazy(mode = LazyThreadSafetyMode.NONE) {
    ImageVector.Builder(
        name = "CloseSmall",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        path(
            fill = SolidColor(Color.Black),
            fillAlpha = 1f,
            stroke = null,
            strokeAlpha = 1f,
            strokeLineWidth = 1f,
            strokeLineCap = StrokeCap.Butt,
            strokeLineJoin = StrokeJoin.Bevel,
            strokeLineMiter = 1f,
            pathFillType = PathFillType.NonZero,
        ) {
            moveTo(12f, 13.4f)
            lineTo(9.1f, 16.3f)
            quadTo(8.83f, 16.58f, 8.4f, 16.58f)
            reflectiveQuadTo(7.7f, 16.3f)
            quadTo(7.43f, 16.02f, 7.43f, 15.6f)
            reflectiveQuadTo(7.7f, 14.9f)
            lineTo(10.6f, 12f)
            lineTo(7.7f, 9.13f)
            quadTo(7.43f, 8.85f, 7.43f, 8.42f)
            reflectiveQuadTo(7.7f, 7.72f)
            reflectiveQuadTo(8.4f, 7.45f)
            quadToRelative(0.43f, 0f, 0.7f, 0.27f)
            lineToRelative(2.9f, 2.9f)
            lineToRelative(2.88f, -2.9f)
            quadToRelative(0.28f, -0.27f, 0.7f, -0.27f)
            reflectiveQuadToRelative(0.7f, 0.27f)
            quadToRelative(0.3f, 0.3f, 0.3f, 0.71f)
            reflectiveQuadToRelative(-0.3f, 0.69f)
            lineTo(13.38f, 12f)
            lineToRelative(2.9f, 2.9f)
            quadToRelative(0.27f, 0.27f, 0.27f, 0.7f)
            reflectiveQuadToRelative(-0.27f, 0.7f)
            quadToRelative(-0.3f, 0.3f, -0.71f, 0.3f)
            reflectiveQuadTo(14.88f, 16.3f)
            lineTo(12f, 13.4f)
            close()
        }
    }.build()
}

internal val ChevronRight by lazy(mode = LazyThreadSafetyMode.NONE) {
    ImageVector.Builder(
        name = "ChevronRight",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        path(
            fill = SolidColor(Color.Black),
            fillAlpha = 1f,
            stroke = null,
            strokeAlpha = 1f,
            strokeLineWidth = 1f,
            strokeLineCap = StrokeCap.Butt,
            strokeLineJoin = StrokeJoin.Bevel,
            strokeLineMiter = 1f,
            pathFillType = PathFillType.NonZero,
        ) {
            moveTo(12.6f, 12f)
            lineTo(8.7f, 8.1f)
            quadTo(8.43f, 7.82f, 8.43f, 7.4f)
            reflectiveQuadTo(8.7f, 6.7f)
            reflectiveQuadTo(9.4f, 6.43f)
            reflectiveQuadTo(10.1f, 6.7f)
            lineToRelative(4.6f, 4.6f)
            quadToRelative(0.15f, 0.15f, 0.21f, 0.33f)
            reflectiveQuadTo(14.98f, 12f)
            reflectiveQuadToRelative(-0.06f, 0.38f)
            reflectiveQuadTo(14.7f, 12.7f)
            lineToRelative(-4.6f, 4.6f)
            quadTo(9.83f, 17.58f, 9.4f, 17.58f)
            reflectiveQuadTo(8.7f, 17.3f)
            quadTo(8.43f, 17.02f, 8.43f, 16.6f)
            reflectiveQuadTo(8.7f, 15.9f)
            lineTo(12.6f, 12f)
            close()
        }
    }.build()
}

internal val Article by lazy(mode = LazyThreadSafetyMode.NONE) {
    ImageVector.Builder(
        name = "Article",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        path(
            fill = SolidColor(Color.Black),
            fillAlpha = 1f,
            stroke = null,
            strokeAlpha = 1f,
            strokeLineWidth = 1f,
            strokeLineCap = StrokeCap.Butt,
            strokeLineJoin = StrokeJoin.Bevel,
            strokeLineMiter = 1f,
            pathFillType = PathFillType.NonZero,
        ) {
            moveTo(5f, 21f)
            quadTo(4.18f, 21f, 3.59f, 20.41f)
            reflectiveQuadTo(3f, 19f)
            verticalLineTo(5f)
            quadTo(3f, 4.17f, 3.59f, 3.59f)
            reflectiveQuadTo(5f, 3f)
            horizontalLineTo(19f)
            quadToRelative(0.83f, 0f, 1.41f, 0.59f)
            reflectiveQuadTo(21f, 5f)
            verticalLineTo(19f)
            quadToRelative(0f, 0.82f, -0.59f, 1.41f)
            reflectiveQuadTo(19f, 21f)
            horizontalLineTo(5f)
            close()
            moveTo(5f, 19f)
            horizontalLineTo(19f)
            verticalLineTo(5f)
            horizontalLineTo(5f)
            verticalLineTo(19f)
            close()
            moveTo(5f, 5f)
            verticalLineTo(19f)
            verticalLineTo(5f)
            close()
            moveTo(8f, 17f)
            horizontalLineToRelative(5f)
            quadToRelative(0.43f, 0f, 0.71f, -0.29f)
            quadTo(14f, 16.43f, 14f, 16f)
            reflectiveQuadTo(13.71f, 15.29f)
            reflectiveQuadTo(13f, 15f)
            horizontalLineTo(8f)
            quadTo(7.58f, 15f, 7.29f, 15.29f)
            reflectiveQuadTo(7f, 16f)
            reflectiveQuadToRelative(0.29f, 0.71f)
            reflectiveQuadTo(8f, 17f)
            close()
            moveTo(8f, 13f)
            horizontalLineToRelative(8f)
            quadToRelative(0.43f, 0f, 0.71f, -0.29f)
            quadTo(17f, 12.43f, 17f, 12f)
            reflectiveQuadTo(16.71f, 11.29f)
            reflectiveQuadTo(16f, 11f)
            horizontalLineTo(8f)
            quadTo(7.58f, 11f, 7.29f, 11.29f)
            reflectiveQuadTo(7f, 12f)
            reflectiveQuadToRelative(0.29f, 0.71f)
            reflectiveQuadTo(8f, 13f)
            close()
            moveTo(8f, 9f)
            horizontalLineToRelative(8f)
            quadToRelative(0.43f, 0f, 0.71f, -0.29f)
            reflectiveQuadTo(17f, 8f)
            quadTo(17f, 7.57f, 16.71f, 7.29f)
            reflectiveQuadTo(16f, 7f)
            horizontalLineTo(8f)
            quadTo(7.58f, 7f, 7.29f, 7.29f)
            reflectiveQuadTo(7f, 8f)
            quadTo(7f, 8.42f, 7.29f, 8.71f)
            reflectiveQuadTo(8f, 9f)
            close()
        }
    }.build()
}

internal val ViewAgenda by lazy(mode = LazyThreadSafetyMode.NONE) {
    ImageVector.Builder(
        name = "ViewAgenda",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        path(
            fill = SolidColor(Color.Black),
            fillAlpha = 1f,
            stroke = null,
            strokeAlpha = 1f,
            strokeLineWidth = 1f,
            strokeLineCap = StrokeCap.Butt,
            strokeLineJoin = StrokeJoin.Bevel,
            strokeLineMiter = 1f,
            pathFillType = PathFillType.NonZero,
        ) {
            moveTo(5f, 11f)
            quadTo(4.18f, 11f, 3.59f, 10.41f)
            reflectiveQuadTo(3f, 9f)
            verticalLineTo(5f)
            quadTo(3f, 4.17f, 3.59f, 3.59f)
            reflectiveQuadTo(5f, 3f)
            horizontalLineTo(19f)
            quadToRelative(0.83f, 0f, 1.41f, 0.59f)
            reflectiveQuadTo(21f, 5f)
            verticalLineTo(9f)
            quadToRelative(0f, 0.82f, -0.59f, 1.41f)
            reflectiveQuadTo(19f, 11f)
            horizontalLineTo(5f)
            close()
            moveTo(5f, 9f)
            horizontalLineTo(19f)
            verticalLineTo(5f)
            horizontalLineTo(5f)
            verticalLineTo(9f)
            close()
            moveTo(5f, 21f)
            quadTo(4.18f, 21f, 3.59f, 20.41f)
            reflectiveQuadTo(3f, 19f)
            verticalLineTo(15f)
            quadTo(3f, 14.18f, 3.59f, 13.59f)
            reflectiveQuadTo(5f, 13f)
            horizontalLineTo(19f)
            quadToRelative(0.83f, 0f, 1.41f, 0.59f)
            quadTo(21f, 14.18f, 21f, 15f)
            verticalLineToRelative(4f)
            quadToRelative(0f, 0.82f, -0.59f, 1.41f)
            reflectiveQuadTo(19f, 21f)
            horizontalLineTo(5f)
            close()
            moveTo(5f, 19f)
            horizontalLineTo(19f)
            verticalLineTo(15f)
            horizontalLineTo(5f)
            verticalLineToRelative(4f)
            close()
            moveTo(5f, 5f)
            verticalLineTo(9f)
            verticalLineTo(5f)
            close()
            moveTo(5f, 15f)
            verticalLineToRelative(4f)
            verticalLineTo(15f)
            close()
        }
    }.build()
}

internal val OpenInNew by lazy(mode = LazyThreadSafetyMode.NONE) {
    ImageVector.Builder(
        name = "OpenInNew",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        path(
            fill = SolidColor(Color.Black),
            fillAlpha = 1f,
            stroke = null,
            strokeAlpha = 1f,
            strokeLineWidth = 1f,
            strokeLineCap = StrokeCap.Butt,
            strokeLineJoin = StrokeJoin.Bevel,
            strokeLineMiter = 1f,
            pathFillType = PathFillType.NonZero,
        ) {
            moveTo(5f, 21f)
            quadTo(4.18f, 21f, 3.59f, 20.41f)
            reflectiveQuadTo(3f, 19f)
            verticalLineTo(5f)
            quadTo(3f, 4.17f, 3.59f, 3.59f)
            reflectiveQuadTo(5f, 3f)
            horizontalLineToRelative(6f)
            quadToRelative(0.43f, 0f, 0.71f, 0.29f)
            reflectiveQuadTo(12f, 4f)
            quadToRelative(0f, 0.42f, -0.29f, 0.71f)
            reflectiveQuadTo(11f, 5f)
            horizontalLineTo(5f)
            verticalLineTo(19f)
            horizontalLineTo(19f)
            verticalLineTo(13f)
            quadToRelative(0f, -0.43f, 0.29f, -0.71f)
            reflectiveQuadTo(20f, 12f)
            quadToRelative(0.43f, 0f, 0.71f, 0.29f)
            reflectiveQuadTo(21f, 13f)
            verticalLineToRelative(6f)
            quadToRelative(0f, 0.82f, -0.59f, 1.41f)
            reflectiveQuadTo(19f, 21f)
            horizontalLineTo(5f)
            close()
            moveTo(19f, 6.4f)
            lineTo(10.4f, 15f)
            quadToRelative(-0.28f, 0.28f, -0.7f, 0.28f)
            reflectiveQuadTo(9f, 15f)
            reflectiveQuadTo(8.73f, 14.3f)
            quadTo(8.73f, 13.88f, 9f, 13.6f)
            lineTo(17.6f, 5f)
            horizontalLineTo(15f)
            quadTo(14.58f, 5f, 14.29f, 4.71f)
            reflectiveQuadTo(14f, 4f)
            quadTo(14f, 3.57f, 14.29f, 3.29f)
            reflectiveQuadTo(15f, 3f)
            horizontalLineToRelative(5f)
            quadToRelative(0.43f, 0f, 0.71f, 0.29f)
            reflectiveQuadTo(21f, 4f)
            verticalLineTo(9f)
            quadToRelative(0f, 0.42f, -0.29f, 0.71f)
            reflectiveQuadTo(20f, 10f)
            reflectiveQuadTo(19.29f, 9.71f)
            reflectiveQuadTo(19f, 9f)
            verticalLineTo(6.4f)
            close()
        }
    }.build()
}



