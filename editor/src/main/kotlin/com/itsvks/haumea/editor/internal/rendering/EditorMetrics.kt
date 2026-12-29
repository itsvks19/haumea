package com.itsvks.haumea.editor.internal.rendering

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.itsvks.haumea.editor.EditorState
import com.itsvks.haumea.style.EditorColors
import com.itsvks.haumea.style.defaultInlayStyle
import com.itsvks.haumea.style.toStyleTable
import com.itsvks.haumea.text.TextDirection
import kotlin.math.abs
import androidx.compose.ui.text.style.TextDirection as ComposeTextDirection

internal const val OVERSCAN_LINES = 8

/**
 * Precomputed styles, pixel metrics, gutter widths, and native paints for one editor frame.
 */
internal class EditorMetrics(
    val effectiveFontSize: TextUnit,
    val style: TextStyle,
    val syntaxTable: Array<SpanStyle?>,
    val gutterStyle: TextStyle,
    val foldPillStyle: TextStyle,
    val codeLensStyle: TextStyle,
    val inlineDiagStyle: TextStyle,
    val inlayDefaultStyle: SpanStyle,
    val inlayTypeStyle: SpanStyle,
    val inlayParameterStyle: SpanStyle,
    val ghostSpanStyle: SpanStyle,
    val ghostExtraStyle: TextStyle,
    val linkSpanStyle: SpanStyle,
    val lineHeight: Float,
    val charWidth: Float,
    val cursorWidth: Float,
    val dividerWidth: Float,
    val fontScale: Float,
    val diffBarWidth: Float,
    val squiggleMinWidth: Float,
    val squiggleMaxWidth: Float,
    val chevronMinWidth: Float,
    val chevronMaxWidth: Float,
    val squiggleStroke: Stroke,
    val waveAmplitude: Float,
    val waveStep: Float,
    val pillRadius: CornerRadius,
    val pillPaddingHorizontal: Float,
    val pillPaddingVertical: Float,
    val chevronStroke: Stroke,
    val handleRadius: Float,
    val handleHitRadius: Float,
    val handleStemWidth: Float,
    val gutterNumRightGapPx: Float,
    val iconColumnWidth: Float,
    val numberColumnWidth: Float,
    val foldColumnWidth: Float,
    val diffColumnWidth: Float,
    val gutterWidth: Float,
    val textStartX: Float,
    val scrollbarHitWidth: Float,
    val scrollbarTrackWidth: Float,
    val scrollbarThumbWidth: Float,
    val scrollbarThumbActiveWidth: Float,
    val scrollbarMinThumbPx: Float,
    val scrollbarRadius: CornerRadius,
    val edgeZonePx: Float,
    val maxAutoScrollPxPerFrame: Float,
    val baseFontPx: Float,
    val gutterNumberPaint: Paint,
    val gutterNumberFm: Paint.FontMetrics,
    val textPaint: Paint,
    val textPaintFm: Paint.FontMetrics,
    val textArgb: Int,
    val styleArgbs: IntArray,
    val styleItalics: BooleanArray,
    val rainbowArgbs: IntArray,
    val rainbowSpanStyles: Array<SpanStyle>,
    val isUniformMono: Boolean,
    val indentGuideStrokeWidth: Float,
    val activeIndentGuideStrokeWidth: Float,
    val gutterTextArgb: Int,
    val gutterMutedArgb: Int,
    val whitespaceGlyphArgb: Int,
    val showLineNumbers: Boolean,
    val hasFolds: Boolean,
    val selectionCornerRadius: Dp,
)

@Composable
internal fun rememberEditorMetrics(
    state: EditorState,
    colors: EditorColors,
    effectiveFontSize: TextUnit,
    fontFamily: FontFamily,
    fontFeatureSettings: String?,
    lineHeightMultiplier: Float,
    showLineNumbers: Boolean,
    hasFolds: Boolean,
    digits: Int,
    selectionCornerRadius: Dp,
    density: Density,
    measurer: TextMeasurer,
): EditorMetrics {
    val safeLineHeightMultiplier = lineHeightMultiplier.coerceIn(1.0f, 3.0f)

    val composeTextDirection = when (state.settings.textDirection) {
        TextDirection.Ltr -> ComposeTextDirection.Ltr
        TextDirection.Content -> ComposeTextDirection.Content
        TextDirection.Rtl -> ComposeTextDirection.Rtl
    }

    val style = remember(
        effectiveFontSize,
        fontFamily,
        colors.text,
        fontFeatureSettings,
        safeLineHeightMultiplier,
        composeTextDirection
    ) {
        TextStyle(
            fontFamily = fontFamily,
            fontSize = effectiveFontSize,
            lineHeight = (effectiveFontSize.value * safeLineHeightMultiplier).sp,
            color = colors.text,
            fontFeatureSettings = fontFeatureSettings,
            textDirection = composeTextDirection,
            lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
        )
    }

    val syntaxTable = remember(colors.syntax) { colors.syntax.toStyleTable() }
    val gutterStyle = remember(style, colors.gutterText) { style.copy(color = colors.gutterText) }

    val foldPillStyle = remember(style, colors.foldPlaceholderText) {
        style.copy(color = colors.foldPlaceholderText, fontSize = (effectiveFontSize.value * 0.85f).sp)
    }
    val codeLensStyle = remember(style, colors.codeLensText) {
        style.copy(color = colors.codeLensText, fontSize = (effectiveFontSize.value * 0.82f).sp)
    }

    val inlineDiagScale = state.settings.inlineDiagnostics.fontSizeScale.coerceIn(0.6f, 1.2f)
    val inlineDiagStyle = remember(style, inlineDiagScale) {
        style.copy(fontSize = (effectiveFontSize.value * inlineDiagScale).sp, fontStyle = FontStyle.Italic)
    }
    val inlayDefaultStyle = remember(effectiveFontSize, colors.inlayText) {
        defaultInlayStyle(colors.inlayText, effectiveFontSize.value)
    }
    val inlayTypeStyle = remember(effectiveFontSize, colors.inlayTypeText) {
        defaultInlayStyle(colors.inlayTypeText, effectiveFontSize.value)
    }
    val inlayParameterStyle = remember(effectiveFontSize, colors.inlayParameterText) {
        defaultInlayStyle(colors.inlayParameterText, effectiveFontSize.value)
    }
    val ghostSpanStyle = remember(colors.ghostText) {
        SpanStyle(color = colors.ghostText, fontStyle = FontStyle.Italic)
    }
    val ghostExtraStyle = remember(style, colors.ghostText) {
        style.copy(color = colors.ghostText, fontStyle = FontStyle.Italic)
    }
    val linkSpanStyle = remember(colors.linkColor) {
        SpanStyle(color = colors.linkColor, textDecoration = TextDecoration.Underline)
    }

    val fontFamilyResolver = LocalFontFamilyResolver.current
    val gutterTypeface = remember(fontFamilyResolver, fontFamily) {
        val resolved = fontFamilyResolver.resolve(fontFamily).value as? Typeface
        resolved ?: Typeface.MONOSPACE
    }

    val gutterNumberPaint = remember(gutterTypeface) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.RIGHT
            typeface = gutterTypeface
        }
    }
    val textPaint = remember(gutterTypeface) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.LEFT
            typeface = gutterTypeface
        }
    }

    val baseFontPx = with(density) { style.fontSize.toPx() }
    gutterNumberPaint.textSize = baseFontPx
    textPaint.textSize = baseFontPx

    val gutterNumberFontMetrics = remember(gutterNumberPaint, baseFontPx) { gutterNumberPaint.fontMetrics }
    val textPaintFontMetrics = remember(textPaint, baseFontPx) { textPaint.fontMetrics }
    val monoCharWidth = remember(textPaint, baseFontPx) { textPaint.measureText("0") }

    val isUniformMono = remember(textPaint, baseFontPx, monoCharWidth, fontFeatureSettings) {
        fontFeatureSettings.isNullOrEmpty() &&
                monoCharWidth > 0f &&
                abs(textPaint.measureText("iW0 ") * 0.25f - monoCharWidth) < 0.05f
    }

    val textArgb = colors.text.toArgb()
    val styleArgbs = remember(syntaxTable, textArgb) {
        IntArray(syntaxTable.size) { index ->
            val color = syntaxTable[index]?.color
            if (color != null && color != Color.Unspecified) color.toArgb() else textArgb
        }
    }
    val styleItalics = remember(syntaxTable) {
        BooleanArray(syntaxTable.size) { index -> syntaxTable[index]?.fontStyle == FontStyle.Italic }
    }

    val rainbowEnabled = state.settings.rainbowBrackets
    val rainbowColors = colors.rainbowBracketColors
    val rainbowArgbs = remember(rainbowEnabled, rainbowColors) {
        if (!rainbowEnabled || rainbowColors.isEmpty()) {
            IntArray(0)
        } else {
            IntArray(rainbowColors.size) { index -> rainbowColors[index].toArgb() }
        }
    }
    val rainbowSpanStyles = remember(rainbowEnabled, rainbowColors) {
        if (!rainbowEnabled || rainbowColors.isEmpty()) {
            emptyArray()
        } else {
            Array(rainbowColors.size) { index -> SpanStyle(color = rainbowColors[index]) }
        }
    }

    val indentGuideStrokeWidth = with(density) {
        state.settings.indentGuideWidth.toPx()
    }.coerceAtLeast(0.5f)

    val activeIndentGuideStrokeWidth = with(density) {
        state.settings.activeIndentGuideWidth.toPx()
    }.coerceAtLeast(0.5f)

    val lineHeight = remember(style, density) { with(density) { style.lineHeight.toPx() } }
    val charWidth = if (isUniformMono) {
        monoCharWidth
    } else {
        remember(style) { measurer.measure("0", style).size.width.toFloat() }
    }

    val fontScale = (effectiveFontSize.value / 14f).coerceIn(0.45f, 2.5f)
    val cursorWidth = with(density) { 2.dp.toPx() }
    val dividerWidth = with(density) { 1.dp.toPx() }
    val diffBarWidth = with(density) { (3f * fontScale).coerceIn(1.5f, 6f).dp.toPx() }
    val squiggleMinWidth = with(density) { 0.6.dp.toPx() }
    val squiggleMaxWidth = with(density) { 2.5.dp.toPx() }
    val chevronMinWidth = with(density) { 0.8.dp.toPx() }
    val chevronMaxWidth = with(density) { 3.dp.toPx() }

    val squiggleStroke = remember(density, fontScale) {
        Stroke(
            width = (with(density) { 1.15.dp.toPx() } * fontScale).coerceIn(squiggleMinWidth, squiggleMaxWidth),
            cap = StrokeCap.Round,
            join = StrokeJoin.Round,
        )
    }
    val chevronStroke = remember(density, fontScale) {
        Stroke(
            width = (with(density) { 1.5.dp.toPx() } * fontScale).coerceIn(chevronMinWidth, chevronMaxWidth),
            cap = StrokeCap.Round,
            join = StrokeJoin.Round,
        )
    }

    val gutterIconPx = with(density) { (16f * fontScale).dp.toPx() }
    val gutterFoldPx = with(density) { (14f * fontScale).dp.toPx() }
    val gutterNumPadPx = with(density) { (4f * fontScale).dp.toPx() }
    val gutterNumRightGapPx = with(density) { (2f * fontScale).dp.toPx() }
    val gutterDiffPadPx = with(density) { (2f * fontScale).dp.toPx() }
    val gutterPadRight = with(density) { (2f * fontScale).dp.toPx() }
    val textGapPx = with(density) { (6f * fontScale).dp.toPx() }

    val iconColumnWidth = if (state.hasGutterIcons || state.codeActions.isNotEmpty()) gutterIconPx else 0f
    val numberColumnWidth = if (showLineNumbers) charWidth * digits + gutterNumPadPx else 0f
    val foldColumnWidth = if (hasFolds) gutterFoldPx else 0f
    val diffColumnWidth = if (state.hasDiffMarkers) diffBarWidth + gutterDiffPadPx else 0f

    val gutterWidth = iconColumnWidth + numberColumnWidth + foldColumnWidth + diffColumnWidth + gutterPadRight
    val textStartX = gutterWidth + textGapPx

    state.gutterWidthPx = gutterWidth
    state.textStartXPx = textStartX
    state.charWidthPx = charWidth
    state.isUniformMonoFont = isUniformMono
    state.spPerPx = with(density) { 1f.toSp().value }

    return EditorMetrics(
        effectiveFontSize = effectiveFontSize,
        style = style,
        syntaxTable = syntaxTable,
        gutterStyle = gutterStyle,
        foldPillStyle = foldPillStyle,
        codeLensStyle = codeLensStyle,
        inlineDiagStyle = inlineDiagStyle,
        inlayDefaultStyle = inlayDefaultStyle,
        inlayTypeStyle = inlayTypeStyle,
        inlayParameterStyle = inlayParameterStyle,
        ghostSpanStyle = ghostSpanStyle,
        ghostExtraStyle = ghostExtraStyle,
        linkSpanStyle = linkSpanStyle,
        lineHeight = lineHeight,
        charWidth = charWidth,
        cursorWidth = cursorWidth,
        dividerWidth = dividerWidth,
        fontScale = fontScale,
        diffBarWidth = diffBarWidth,
        squiggleMinWidth = squiggleMinWidth,
        squiggleMaxWidth = squiggleMaxWidth,
        chevronMinWidth = chevronMinWidth,
        chevronMaxWidth = chevronMaxWidth,
        squiggleStroke = squiggleStroke,
        waveAmplitude = with(density) { (1.8f * fontScale).dp.toPx() },
        waveStep = with(density) { (3.6f * fontScale).dp.toPx() },
        pillRadius = with(density) { CornerRadius(4.dp.toPx(), 4.dp.toPx()) },
        pillPaddingHorizontal = with(density) { 4.dp.toPx() },
        pillPaddingVertical = with(density) { 1.5.dp.toPx() },
        chevronStroke = chevronStroke,
        handleRadius = with(density) { 10.dp.toPx() },
        handleHitRadius = with(density) { 26.dp.toPx() },
        handleStemWidth = with(density) { 2.dp.toPx() },
        gutterNumRightGapPx = gutterNumRightGapPx,
        iconColumnWidth = iconColumnWidth,
        numberColumnWidth = numberColumnWidth,
        foldColumnWidth = foldColumnWidth,
        diffColumnWidth = diffColumnWidth,
        gutterWidth = gutterWidth,
        textStartX = textStartX,
        scrollbarHitWidth = with(density) { 28.dp.toPx() },
        scrollbarTrackWidth = with(density) { 10.dp.toPx() },
        scrollbarThumbWidth = with(density) { 4.dp.toPx() },
        scrollbarThumbActiveWidth = with(density) { 7.dp.toPx() },
        scrollbarMinThumbPx = with(density) { 36.dp.toPx() },
        scrollbarRadius = with(density) { CornerRadius(4.dp.toPx(), 4.dp.toPx()) },
        edgeZonePx = with(density) { 48.dp.toPx() },
        maxAutoScrollPxPerFrame = with(density) { 18.dp.toPx() },
        baseFontPx = baseFontPx,
        gutterNumberPaint = gutterNumberPaint,
        gutterNumberFm = gutterNumberFontMetrics,
        textPaint = textPaint,
        textPaintFm = textPaintFontMetrics,
        textArgb = textArgb,
        styleArgbs = styleArgbs,
        styleItalics = styleItalics,
        rainbowArgbs = rainbowArgbs,
        rainbowSpanStyles = rainbowSpanStyles,
        isUniformMono = isUniformMono,
        indentGuideStrokeWidth = indentGuideStrokeWidth,
        activeIndentGuideStrokeWidth = activeIndentGuideStrokeWidth,
        gutterTextArgb = colors.text.toArgb(),
        gutterMutedArgb = colors.gutterText.toArgb(),
        whitespaceGlyphArgb = colors.whitespaceGlyph.toArgb(),
        showLineNumbers = showLineNumbers,
        hasFolds = hasFolds,
        selectionCornerRadius = selectionCornerRadius,
    )
}
