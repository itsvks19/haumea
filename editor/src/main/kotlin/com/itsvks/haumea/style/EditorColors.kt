package com.itsvks.haumea.style

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import com.itsvks.haumea.syntax.SyntaxColors

@Immutable
data class EditorColors(
    val background: Color,
    val text: Color,
    val gutterBackground: Color,
    val gutterText: Color,
    val currentLine: Color,
    val selection: Color,
    val cursor: Color,
    val syntax: SyntaxColors = SyntaxColors.dark(),
    val selectionHandle: Color = Color(0xFF4C8BF5),
    val gutterDivider: Color = Color(0xFF2E3036),
    val foldChevron: Color = Color(0xFF7A7E85),
    val foldPlaceholderBg: Color = Color(0xFF2F323A),
    val foldPlaceholderText: Color = Color(0xFF9AA0A6),
    val quickFixLightbulb: Color = Color(0xFFFFCA28),
    val inlayBg: Color = Color(0xFF2B2D33),
    val inlayText: Color = Color(0xFF8C929C),
    val inlayTypeText: Color = Color(0xFF7FA3B0),
    val inlayParameterText: Color = Color(0xFF8C929C),
    val linkColor: Color = Color(0xFF589DF6),
    val diagnosticError: Color = Color(0xFFDB5860),
    val diagnosticWarning: Color = Color(0xFFE6A700),
    val diagnosticInfo: Color = Color(0xFF56A8F5),
    val diagnosticHint: Color = Color(0xFF7A7E85),
    val highlightTextBg: Color = Color(0x336F737A),
    val highlightReadBg: Color = Color(0x333574F0),
    val highlightWriteBg: Color = Color(0x33C77DBB),
    val searchMatchBg: Color = Color(0x55E6A700),
    val searchActiveMatchBg: Color = Color(0x99F57C00),
    val searchActiveMatchBorder: Color = Color(0xFFFFB74D),
    val bracketMatchBg: Color = Color(0x333B514D),
    val bracketMatchBorder: Color = Color(0xFF6B8A82),
    val indentGuide: Color = Color(0x22FFFFFF),
    val activeIndentGuide: Color = Color(0x66FFFFFF),
    val rightMarginLine: Color = Color(0x22FFFFFF),
    val whitespaceGlyph: Color = Color(0x3DFFFFFF),
    val codeLensText: Color = Color(0xFF7A7E85),
    val ghostText: Color = Color(0xFF6F737A),
    val scrollbarThumb: Color = Color(0x669AA0A6),
    val scrollbarThumbActive: Color = Color(0xBB9AA0A6),
    val scrollbarTrack: Color = Color(0x22000000),
    val popupBg: Color = Color(0xFF2B2D30),
    val popupBorder: Color = Color(0xFF43454A),
    val popupText: Color = Color(0xFFBCBEC4),
    val popupMutedText: Color = Color(0xFF8C929C),
    val popupSelectedBg: Color = Color(0xFF2E436E),
    val diffAddedBg: Color = Color(0x282E7D32),
    val diffRemovedBg: Color = Color(0x28C62828),
    val diffModifiedBg: Color = Color(0x243E86A0),
    val diffAddedWordBg: Color = Color(0x5543A047),
    val diffRemovedWordBg: Color = Color(0x55E53935),
    val diffGutterAdded: Color = Color(0xFF4CAF50),
    val diffGutterModified: Color = Color(0xFF3E86A0),
    val diffGutterRemoved: Color = Color(0xFFEF5350),
    val diffGutterDeletedNeutral: Color = Color(0xFF8C929C),
    val diffHunkHeaderBg: Color = Color(0xFF262A33),
    val diffHunkHeaderText: Color = Color(0xFF8C929C),
    val mergeConflictBg: Color = Color(0x28C62828),
    val mergeConflictMarkerBg: Color = Color(0x24EF5350),
    val mergeConflictGutter: Color = Color(0xFFEF5350),
    val mergeResolvedBg: Color = Color(0x243E86A0),
    val mergeResolvedGutter: Color = Color(0xFF3E86A0),
    val colorSwatchCheckerLight: Color = Color(0xFFD0D0D0),
    val colorSwatchCheckerDark: Color = Color(0xFF707070),
    val minimapBackground: Color = Color(0xFF1B1C1F),
    val minimapDivider: Color = Color(0xFF2E3036),
    val minimapViewportBg: Color = Color(0x22FFFFFF),
    val minimapViewportBorder: Color = Color(0x40FFFFFF),
    val rainbowBracketColors: List<Color> = DEFAULT_RAINBOW_BRACKETS_DARK,
    val completionKinds: CompletionKindColors = CompletionKindColors.dark(),
) {
    companion object {
        val DEFAULT_RAINBOW_BRACKETS_DARK: List<Color> = listOf(
            Color(0xFFFFD700), // Gold
            Color(0xFFDA70D6), // Orchid
            Color(0xFF179FFF), // Sky
            Color(0xFF56B6C2), // Cyan
            Color(0xFF98C379), // Green
            Color(0xFFE5C07B), // Amber
        )

        val DEFAULT_RAINBOW_BRACKETS_LIGHT: List<Color> = listOf(
            Color(0xFF0431FA), // Blue
            Color(0xFF319331), // Green
            Color(0xFF7B3814), // Brown
            Color(0xFF871094), // Purple
            Color(0xFF00627A), // Teal
            Color(0xFFB35E00), // Orange
        )

        fun dark() = EditorColors(
            background = Color(0xFF1E1F22),
            text = Color(0xFFBCBEC4),
            gutterBackground = Color(0xFF1E1F22),
            gutterText = Color(0xFF6F737A),
            currentLine = Color(0xFF26282E),
            selection = Color(0x663574F0),
            cursor = Color(0xFFCED0D6),
            syntax = SyntaxColors.dark(),
        )

        fun light() = EditorColors(
            background = Color(0xFFFFFFFF),
            text = Color(0xFF080808),
            gutterBackground = Color(0xFFF7F8FA),
            gutterText = Color(0xFF9AA0A6),
            currentLine = Color(0xFFF5F8FE),
            selection = Color(0x663574F0),
            cursor = Color.Black,
            syntax = SyntaxColors.light(),
            selectionHandle = Color(0xFF2B6CE6),
            gutterDivider = Color(0xFFE6E8EC),
            foldChevron = Color(0xFF7A7E85),
            foldPlaceholderBg = Color(0xFFEBEFF5),
            foldPlaceholderText = Color(0xFF5F6368),
            quickFixLightbulb = Color(0xFFC28200),
            inlayBg = Color(0xFFEEF1F5),
            inlayText = Color(0xFF6B7280),
            inlayTypeText = Color(0xFF4A6B78),
            inlayParameterText = Color(0xFF6B7280),
            linkColor = Color(0xFF1A5FB4),
            diagnosticError = Color(0xFFD93025),
            diagnosticWarning = Color(0xFFC28200),
            diagnosticInfo = Color(0xFF1A73E8),
            diagnosticHint = Color(0xFF7A7E85),
            highlightTextBg = Color(0x289AA0A6),
            highlightReadBg = Color(0x263574F0),
            highlightWriteBg = Color(0x26871094),
            searchMatchBg = Color(0x55FFD54F),
            searchActiveMatchBg = Color(0x88FF9800),
            searchActiveMatchBorder = Color(0xFFE65100),
            bracketMatchBg = Color(0x3393D99D),
            bracketMatchBorder = Color(0xFF4E9A51),
            indentGuide = Color(0x1F000000),
            activeIndentGuide = Color(0x55000000),
            rightMarginLine = Color(0x1F000000),
            whitespaceGlyph = Color(0x33000000),
            codeLensText = Color(0xFF7A7E85),
            ghostText = Color(0xFF8C929C),
            scrollbarThumb = Color(0x665F6368),
            scrollbarThumbActive = Color(0xBB5F6368),
            scrollbarTrack = Color(0x14000000),
            popupBg = Color(0xFFFFFFFF),
            popupBorder = Color(0xFFD0D5DD),
            popupText = Color(0xFF1F2328),
            popupMutedText = Color(0xFF656D76),
            popupSelectedBg = Color(0xFFD4E2FF),
            diffAddedBg = Color(0x222E7D32),
            diffRemovedBg = Color(0x1EC62828),
            diffModifiedBg = Color(0x1E1976D2),
            diffAddedWordBg = Color(0x4443A047),
            diffRemovedWordBg = Color(0x44E53935),
            diffGutterAdded = Color(0xFF2E7D32),
            diffGutterModified = Color(0xFF1976D2),
            diffGutterRemoved = Color(0xFFD32F2F),
            diffGutterDeletedNeutral = Color(0xFF7A7E85),
            diffHunkHeaderBg = Color(0xFFF0F2F6),
            diffHunkHeaderText = Color(0xFF5F6368),
            mergeConflictBg = Color(0x1EC62828),
            mergeConflictMarkerBg = Color(0x20D32F2F),
            mergeConflictGutter = Color(0xFFD32F2F),
            mergeResolvedBg = Color(0x1E1976D2),
            mergeResolvedGutter = Color(0xFF1976D2),
            minimapBackground = Color(0xFFF8F9FB),
            minimapDivider = Color(0xFFE6E8EC),
            minimapViewportBg = Color(0x16000000),
            minimapViewportBorder = Color(0x2E000000),
            rainbowBracketColors = DEFAULT_RAINBOW_BRACKETS_LIGHT,
            completionKinds = CompletionKindColors.light(),
        )
    }
}
