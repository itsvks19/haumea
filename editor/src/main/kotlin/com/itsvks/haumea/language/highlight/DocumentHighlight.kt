package com.itsvks.haumea.language.highlight

import androidx.compose.runtime.Immutable
import com.itsvks.haumea.text.TextRange

/**
 * Highlighted occurrence of a symbol or token within the active document
 * (for example, all references to the identifier under the caret).
 *
 * @property range Source range to highlight.
 * @property kind Access kind used to differentiate read vs. write highlights.
 *   Defaults to [DocumentHighlightKind.Text].
 */
@Immutable
data class DocumentHighlight(
    val range: TextRange,
    val kind: DocumentHighlightKind = DocumentHighlightKind.Text,
)
