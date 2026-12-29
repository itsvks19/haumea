package com.itsvks.haumea.editor.overlay

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import com.itsvks.haumea.editor.vcs.VcsPopoverState
import com.itsvks.haumea.language.CodeAction
import com.itsvks.haumea.language.completion.CompletionItem
import com.itsvks.haumea.language.hover.HoverInfo
import com.itsvks.haumea.language.signature.SignatureHelp

/**
 * Custom composables for editor popups and floating menus. Leave any slot `null` to keep the
 * built-in default UI.
 *
 * @property hoverContent Replaces the inner body of the hover card (for example, rendering [HoverInfo.markup] as Markdown).
 * @property completionItemContent Replaces each row inside the completion popup list.
 * @property completionContent Replaces the entire completion popup surface.
 * @property signatureHelpContent Replaces the inner body of the signature help tooltip.
 * @property codeActionItemContent Replaces each row inside the code actions popup menu.
 * @property linkMenuContent Replaces the entire link action menu.
 * @property textMenuContent Replaces the entire floating selection or text action menu.
 * @property vcsDiffContent Replaces the entire inline VCS gutter diff preview or revert popover.
 */
@Immutable
class EditorPopups(
    val hoverContent: (@Composable (info: HoverInfo, dismiss: () -> Unit) -> Unit)? = null,
    val completionItemContent: (@Composable (item: CompletionItem, selected: Boolean) -> Unit)? = null,
    val completionContent: (@Composable (items: List<CompletionItem>, activeIndex: Int, onSelect: (CompletionItem) -> Unit) -> Unit)? = null,
    val signatureHelpContent: (@Composable (help: SignatureHelp, dismiss: () -> Unit) -> Unit)? = null,
    val codeActionItemContent: (@Composable (action: CodeAction) -> Unit)? = null,
    val linkMenuContent: (@Composable (menu: LinkMenuState, dismiss: () -> Unit) -> Unit)? = null,
    val textMenuContent: (@Composable (dismiss: () -> Unit) -> Unit)? = null,
    val vcsDiffContent: (@Composable (
        popover: VcsPopoverState,
        revert: () -> Unit,
        copyOriginal: () -> Unit,
        stage: (() -> Unit)?,
        openDiff: () -> Unit,
        dismiss: () -> Unit,
    ) -> Unit)? = null,
)
