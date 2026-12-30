package com.itsvks.haumea.editor.internal.effects

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.text.SpanStyle
import com.itsvks.haumea.editor.EditorState
import com.itsvks.haumea.editor.internal.input.PendingZoomAnchor
import com.itsvks.haumea.editor.internal.contentWidthPx
import com.itsvks.haumea.editor.internal.maxScrollYPxD
import com.itsvks.haumea.editor.internal.rendering.EditorMetrics
import kotlin.math.max

private class ThemeSnapshot(
    var wordWrap: Boolean,
    var wrapWidth: Int,
    var lineHeight: Float,
    var charWidth: Float,
) {
    var initialized = false
    var syntaxTable: Array<SpanStyle?>? = null
    var rainbowStyles: Array<SpanStyle>? = null
    var linkStyle: SpanStyle? = null
}

@Composable
internal fun SyncStateMetrics(
    state: EditorState,
    metrics: EditorMetrics,
    pendingZoomAnchor: PendingZoomAnchor,
) {
    val lastThemeState = remember {
        ThemeSnapshot(state.settings.wordWrap, state.wrapWidthPx, metrics.lineHeight, metrics.charWidth)
    }

    SideEffect {
        val newWrapWidth = if (state.viewportWidth > 0) {
            (state.viewportWidth - metrics.textStartX - metrics.charWidth * 0.6f).toInt().coerceAtLeast(1)
        } else {
            state.wrapWidthPx
        }

        val themeChanged = !lastThemeState.initialized ||
                lastThemeState.syntaxTable !== metrics.syntaxTable ||
                lastThemeState.rainbowStyles !== metrics.rainbowSpanStyles ||
                lastThemeState.linkStyle != metrics.linkSpanStyle ||
                state.ghostTextStyle != metrics.ghostSpanStyle ||
                state.inlayDefaultStyle != metrics.inlayDefaultStyle ||
                state.inlayTypeStyle != metrics.inlayTypeStyle ||
                state.inlayParameterStyle != metrics.inlayParameterStyle

        val metricsChanged = lastThemeState.lineHeight != metrics.lineHeight ||
                lastThemeState.wordWrap != state.settings.wordWrap ||
                (state.settings.wordWrap && newWrapWidth != lastThemeState.wrapWidth)

        if (!themeChanged && !metricsChanged && !pendingZoomAnchor.active) return@SideEffect

        val prevCharWidth = lastThemeState.charWidth
        val prevContentWidth = max(state.maxLineWidth, state.maxDecorationWidth)

        state.lineHeightPx = metrics.lineHeight
        state.wrapWidthPx = newWrapWidth
        state.styleTable = metrics.syntaxTable
        state.rainbowBracketStyles = metrics.rainbowSpanStyles
        state.inlayDefaultStyle = metrics.inlayDefaultStyle
        state.inlayTypeStyle = metrics.inlayTypeStyle
        state.inlayParameterStyle = metrics.inlayParameterStyle
        state.ghostTextStyle = metrics.ghostSpanStyle
        state.linkStyle = metrics.linkSpanStyle

        if (themeChanged) {
            state.rainbowDepthTextVersion = -1
            state.invalidateLayouts()
        } else if (metricsChanged) {
            state.relayoutForMetrics()
        }

        lastThemeState.initialized = true
        lastThemeState.syntaxTable = metrics.syntaxTable
        lastThemeState.rainbowStyles = metrics.rainbowSpanStyles
        lastThemeState.linkStyle = metrics.linkSpanStyle
        lastThemeState.wordWrap = state.settings.wordWrap
        lastThemeState.wrapWidth = newWrapWidth
        lastThemeState.lineHeight = metrics.lineHeight
        lastThemeState.charWidth = metrics.charWidth

        if (pendingZoomAnchor.active) {
            val maxY = state.maxScrollYPxD(metrics.lineHeight, state.viewportHeight.toFloat())
            state.setScrollYD((pendingZoomAnchor.row.toDouble() * metrics.lineHeight.toDouble() - pendingZoomAnchor.pivotY.toDouble()).coerceIn(0.0, maxY))

            if (!state.settings.wordWrap) {
                val anchorX = pendingZoomAnchor.column * metrics.charWidth
                val pivotOffsetX = (pendingZoomAnchor.pivotX - metrics.textStartX).coerceAtLeast(0f)
                val contentWidth = if (state.maxLineWidth > 0f || state.maxDecorationWidth > 0f) {
                    state.contentWidthPx(metrics.charWidth)
                } else {
                    // cache may have just been cleared during relayout, scale the previous width
                    val scaleRatio = if (prevCharWidth > 0f) metrics.charWidth / prevCharWidth else 1f
                    prevContentWidth * scaleRatio + state.settings.extraRightSpacePx(metrics.charWidth)
                }
                val maxX = (contentWidth - (state.viewportWidth - metrics.textStartX)).coerceAtLeast(0f)
                state.scrollX = (anchorX - pivotOffsetX).coerceIn(0f, maxX)
            }
            pendingZoomAnchor.active = false
        }
    }
}
