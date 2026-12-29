@file:UseSerializers(ComposeColorSerializer::class, DpSerializer::class)

package com.itsvks.haumea.editor.settings

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.itsvks.haumea.internal.ComposeColorSerializer
import com.itsvks.haumea.internal.DpSerializer
import com.itsvks.haumea.language.diagnostic.DiagnosticSeverity
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers

/**
 * Configuration for inline diagnostic pills.
 *
 * @property position Where inline diagnostic pills render relative to their line.
 * @property minSeverity Minimum severity rendered inline (`Error`, `Warning`, `Information`, or `Hint`).
 * @property maxMessageLength Maximum characters per diagnostic message before ellipsizing (`0` for no truncation).
 * @property paddingChars Horizontal gap in character widths after the line end, fold pill, or annotation in [InlineDiagnosticsPosition.EndOfLine].
 * @property pillGapChars Gap in character widths between adjacent pills in [InlineDiagnosticsPosition.EndOfLine].
 * @property fontSizeScale Relative font size multiplier compared to editor font size.
 * @property textAlpha Text opacity applied to the severity color.
 * @property showPillBackground Draws a rounded pill behind each inline diagnostic message.
 * @property pillBackgroundAlpha Opacity of the pill background tinted with the severity color.
 * @property showAccentBar Draws a thin severity-colored bar on the left edge of each [InlineDiagnosticsPosition.BelowLine] pill.
 * @property highlightLineBackground Tints the full line background behind the highest-severity diagnostic.
 * @property lineBackgroundAlpha Opacity of the optional full-line diagnostic background tint.
 * @property showSource Prepends the diagnostic `source` (for example `rust-analyzer: `) when present.
 * @property showCode Appends the diagnostic `code` (for example ` [clippy::doc]`) when present.
 * @property prefix Optional prefix string before each message.
 * @property onlyCurrentLine Shows inline diagnostic text only on the active cursor line.
 * @property showMultiplePerLine Displays all eligible diagnostics on a line as separate colored pills instead of only the highest severity.
 * @property errorColor Override color for errors. `Color.Unspecified` falls back to `EditorColors`.
 * @property warningColor Override color for warnings. `Color.Unspecified` falls back to `EditorColors`.
 * @property infoColor Override color for info diagnostics. `Color.Unspecified` falls back to `EditorColors`.
 * @property hintColor Override color for hints. `Color.Unspecified` falls back to `EditorColors`.
 */
@Immutable
@Serializable
data class InlineDiagnosticsOptions(
    val enabled: Boolean = false,
    val position: InlineDiagnosticsPosition = InlineDiagnosticsPosition.EndOfLine,
    val minSeverity: DiagnosticSeverity = DiagnosticSeverity.Warning,
    val maxMessageLength: Int = 0,
    val paddingChars: Float = 2.5f,
    val pillGapChars: Float = 0.8f,
    val fontSizeScale: Float = 0.85f,
    val textAlpha: Float = 0.92f,
    val showPillBackground: Boolean = true,
    val pillBackgroundAlpha: Float = 0.14f,
    val showAccentBar: Boolean = true,
    val accentBarWidth: Dp = 2.dp,
    val highlightLineBackground: Boolean = false,
    val lineBackgroundAlpha: Float = 0.10f,
    val showSource: Boolean = false,
    val showCode: Boolean = false,
    val prefix: String = "",
    val onlyCurrentLine: Boolean = true,
    val showMultiplePerLine: Boolean = false,
    val errorColor: Color = Color.Unspecified,
    val warningColor: Color = Color.Unspecified,
    val infoColor: Color = Color.Unspecified,
    val hintColor: Color = Color.Unspecified,
)


/**
 * Where inline diagnostic text is drawn relative to its line.
 */
@Serializable
enum class InlineDiagnosticsPosition {
    /**
     * Renders each eligible diagnostic as its own colored row directly below the line (best on mobile).
     */
    BelowLine,

    /**
     * Renders separate per-severity colored pills side-by-side after the end of the line.
     */
    EndOfLine,
}
