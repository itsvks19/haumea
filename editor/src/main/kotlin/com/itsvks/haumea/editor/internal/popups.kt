package com.itsvks.haumea.editor.internal

import androidx.compose.ui.geometry.Offset
import com.itsvks.haumea.editor.EditorState
import com.itsvks.haumea.editor.overlay.LinkMenuState
import com.itsvks.haumea.language.link.DocumentLink

internal fun EditorState.showLinkMenuImpl(
    link: DocumentLink,
    anchor: Offset,
    anchorLine: Int,
    anchorCol: Int,
) {
    textMenuVisible = false
    activeLinkMenu = LinkMenuState(
        link = link,
        anchor = anchor,
        anchorLine = anchorLine,
        anchorCol = anchorCol,
    )
}

internal fun EditorState.dismissPopupsImpl() {
    dismissCompletions()
    dismissInlineCompletion()
    hoverInfo = null
    signatureHelp = null
    if (codeActions.isNotEmpty()) codeActions = emptyList()
    if (codeActionsPopupVisible) codeActionsPopupVisible = false
    dismissLinkMenu()
    dismissTextMenu()
    dismissVcsPopover()
}
