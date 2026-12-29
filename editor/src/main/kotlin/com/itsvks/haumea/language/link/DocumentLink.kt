package com.itsvks.haumea.language.link

import androidx.compose.runtime.Immutable
import com.itsvks.haumea.text.TextRange

/**
 * Interactive link detected within a document (such as a URL, file path, or symbol reference).
 *
 * @property range Source range rendered as a clickable link.
 * @property target Destination URI, path, or identifier opened when the link is activated.
 * @property tooltip Optional tooltip text displayed for this link.
 */
@Immutable
data class DocumentLink(
    val range: TextRange,
    val target: String,
    val tooltip: String? = null,
)
