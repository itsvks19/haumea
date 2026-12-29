package com.itsvks.haumea.editor.overlay

import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Offset
import com.itsvks.haumea.language.link.DocumentLink

/**
 * Transient UI state for the floating context menu shown for a [DocumentLink].
 *
 * @property link Link targeted by the menu.
 * @property anchor Anchor position in editor coordinates where the menu is positioned.
 * @property anchorLine 0-based line index of the anchor position. Defaults to [DocumentLink.range]'s start line.
 * @property anchorCol 0-based UTF-16 column index of the anchor position. Defaults to [DocumentLink.range]'s start column.
 */
@Immutable
data class LinkMenuState(
    val link: DocumentLink,
    val anchor: Offset,
    val anchorLine: Int = link.range.startLine,
    val anchorCol: Int = link.range.startColumn,
)
