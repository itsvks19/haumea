@file:UseSerializers(SpTextUnitSerializer::class, FontFamilySerializer::class, DpSerializer::class)

package com.itsvks.haumea.editor.settings

import androidx.compose.runtime.Immutable
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.itsvks.haumea.editor.LinkClickMode
import com.itsvks.haumea.internal.DpSerializer
import com.itsvks.haumea.internal.FontFamilySerializer
import com.itsvks.haumea.internal.SpTextUnitSerializer
import com.itsvks.haumea.style.RenderWhitespace
import com.itsvks.haumea.style.cursor.CursorOptions
import com.itsvks.haumea.text.TextDirection
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers

/**
 * Editor configuration options.
 *
 * @property scrollBeyondLastLine Leaves extra scrollable space below the last line above IMEs.
 * @property extraBottomLines Explicit bottom padding in visual lines when `> 0`. When `0`, adds
 * about half a viewport of padding automatically if [scrollBeyondLastLine] is enabled.
 * @property scrollBeyondLastColumn Extra scrollable columns past the end of the longest line.
 */
@Immutable
@Serializable
data class EditorSettings(
    val fontSize: TextUnit = 14.sp,
    val fontFamily: FontFamily = FontFamily.Monospace,
    val fontFeatureSettings: String? = null,
    val lineHeightMultiplier: Float = 1.45f,
    val minFontSize: TextUnit = 8.sp,
    val maxFontSize: TextUnit = 40.sp,

    val indentSize: Int = 4,
    val useTabs: Boolean = false,
    val autoClosePairs: Boolean = true,
    val smartIndent: Boolean = true,
    val matchBrackets: Boolean = true,
    val softWrapIndent: Boolean = true,
    val textDirection: TextDirection = TextDirection.Ltr,

    val wordWrap: Boolean = false,
    val autoFoldEnabled: Boolean = true,
    val autoDetectUrls: Boolean = true,
    val stickyLines: Boolean = false,
    val maxStickyLines: Int = 5,
    val pinLineNumbers: Boolean = true,
    val scrollBeyondLastLine: Boolean = true,
    val extraBottomLines: Int = 0,
    val scrollBeyondLastColumn: Int = 6,

    val showLineNumbers: Boolean = true,
    val relativeLineNumbers: Boolean = false,
    val showFoldingControls: Boolean = true,
    val showIndentGuides: Boolean = true,
    val rainbowBrackets: Boolean = true,
    val showScrollbars: Boolean = true,
    val rightMarginColumn: Int = 0,
    val rightMarginWidth: Dp = 1.dp,
    val indentGuideWidth: Dp = 1.dp,
    val activeIndentGuideWidth: Dp = 1.5.dp,
    val renderWhitespace: RenderWhitespace = RenderWhitespace.None,
    val showEndOfLine: Boolean = false,
    val selectionCornerRadius: Dp = 3.dp,
    val minimap: MinimapOptions = MinimapOptions(),
    val inlineDiagnostics: InlineDiagnosticsOptions = InlineDiagnosticsOptions(),

    val cursorOptions: CursorOptions = CursorOptions(),
    val vim: VimOptions = VimOptions(),
    val pinchZoomEnabled: Boolean = true,
    val linkClickMode: LinkClickMode = LinkClickMode.LongPress,
    val hoverDwellMillis: Long = 450L,
    val showDocsInTextMenu: Boolean = true,
    val showMagnifier: Boolean = true,
) {

    internal fun extraBottomSpacePx(lineHeight: Float, viewportHeight: Float): Float {
        if (extraBottomLines > 0) return extraBottomLines * lineHeight
        if (!scrollBeyondLastLine) return 0f
        return if (viewportHeight > 0f) maxOf(lineHeight * 4f, viewportHeight * 0.5f) else lineHeight * 4f
    }

    internal fun extraRightSpacePx(charWidth: Float): Float =
        scrollBeyondLastColumn.coerceAtLeast(0) * charWidth
}

/**
 * Result of analyzing document lines to infer tabs vs spaces and indent width.
 */
@Immutable
@Serializable
data class DetectedIndentation(
    val useTabs: Boolean,
    val indentSize: Int,
    val sampledLines: Int,
)
