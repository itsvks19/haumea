package com.itsvks.haumea.event

import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Offset
import com.itsvks.haumea.editor.vcs.ChangeHunk
import com.itsvks.haumea.editor.vim.VimMode
import com.itsvks.haumea.language.CodeAction
import com.itsvks.haumea.language.CodeLens
import com.itsvks.haumea.language.DocumentColor
import com.itsvks.haumea.language.Language
import com.itsvks.haumea.language.completion.InlineCompletion
import com.itsvks.haumea.language.diagnostic.Diagnostic
import com.itsvks.haumea.language.hover.HoverSource
import com.itsvks.haumea.language.inlay.InlayHint
import com.itsvks.haumea.language.link.DocumentLink
import com.itsvks.haumea.style.gutter.GutterMarker
import com.itsvks.haumea.style.gutter.GutterSlot
import com.itsvks.haumea.text.TextPosition

sealed interface Event

@Immutable
data class TextChanged(
    val start: Int,
    val end: Int,
    val inserted: String,
    val lineCount: Int,
) : Event

@Immutable
data class SelectionChanged(
    val start: Int,
    val end: Int,
    val line: Int,
    val column: Int,
) : Event

@Immutable
data class LanguageChanged(val language: Language) : Event

@Immutable
data class Tap(
    val position: TextPosition,
    val offset: Int,
    val screenPos: Offset,
) : Event

@Immutable
data class DoubleTap(
    val position: TextPosition,
    val offset: Int,
    val screenPos: Offset,
) : Event

@Immutable
data class LongPress(
    val position: TextPosition,
    val offset: Int,
    val screenPos: Offset,
) : Event

@Immutable
data class GutterClick(
    val line: Int,
    val slot: GutterSlot,
    val marker: GutterMarker? = null,
) : Event

@Immutable
data class GutterLongClick(
    val line: Int,
    val slot: GutterSlot,
    val marker: GutterMarker? = null,
) : Event

@Immutable
data class GutterIconClick(
    val line: Int,
    val marker: GutterMarker,
) : Event

@Immutable
data class GutterIconLongClick(
    val line: Int,
    val marker: GutterMarker,
) : Event

@Immutable
data class FoldToggled(
    val line: Int,
    val folded: Boolean,
) : Event

@Immutable
data class StickyLineClick(val line: Int) : Event

@Immutable
data class LinkClick(val link: DocumentLink) : Event

@Immutable
data class LinkLongClick(val link: DocumentLink) : Event

@Immutable
data class LinkCopy(val link: DocumentLink) : Event

@Immutable
data class InlayHintClick(val hint: InlayHint) : Event

@Immutable
data class DiagnosticClick(val diagnostic: Diagnostic) : Event

@Immutable
data class CodeLensClick(val codeLens: CodeLens) : Event

@Immutable
data class CodeActionSelect(val action: CodeAction) : Event

@Immutable
data class DocumentColorClick(val documentColor: DocumentColor) : Event

@Immutable
data class InlineCompletionAccepted(val completion: InlineCompletion) : Event

@Immutable
data class InlineCompletionDismissed(val completion: InlineCompletion) : Event

@Immutable
data class HoverRequest(
    val position: TextPosition,
    val offset: Int,
    val screenPos: Offset,
    val source: HoverSource,
) : Event

@Immutable
data object HoverExit : Event

@Immutable
data class Copy(val text: String) : Event

@Immutable
data class Cut(val text: String) : Event

@Immutable
data class Paste(val text: String) : Event

@Immutable
data class KeyPressed(
    val keyCode: Int,
    val ctrl: Boolean,
    val shift: Boolean,
) : Event

@Immutable
data class ScrollChanged(
    val scrollX: Float,
    val scrollY: Float,
    val firstVisibleLine: Int,
) : Event

@Immutable
data class FontSizeChanged(val fontSizeSp: Float) : Event

@Immutable
data class FocusChanged(val focused: Boolean) : Event

@Immutable
data class ChangeHunkReverted(val hunk: ChangeHunk) : Event

@Immutable
data class ChangeHunkStaged(val hunk: ChangeHunk) : Event

@Immutable
data class OpenChangeDiff(val hunk: ChangeHunk) : Event

@Immutable
data class VimModeChanged(val mode: VimMode) : Event

@Immutable
data class VimCommand(val command: String) : Event
