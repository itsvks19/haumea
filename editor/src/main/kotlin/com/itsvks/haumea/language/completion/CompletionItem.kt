package com.itsvks.haumea.language.completion

import androidx.compose.runtime.Immutable
import com.itsvks.haumea.text.TextRange

/**
 * A single completion suggestion returned by a language provider.
 *
 * @property label Primary text displayed in the completion popup.
 * @property kind Category of the completion item (used for icons and sorting).
 *   Defaults to [CompletionItemKind.Text].
 * @property detail Optional extra information such as type signature or symbol location.
 * @property insertText Text inserted into the buffer when accepted. Defaults to [label].
 * @property documentation Optional documentation text describing this suggestion.
 * @property replaceRange Optional range replaced when accepting the item instead of the
 *   default word range at the caret.
 * @property insertTextFormat Format used to interpret [insertText].
 *   Defaults to [InsertTextFormat.PlainText].
 */
@Immutable
data class CompletionItem(
    val label: String,
    val kind: CompletionItemKind = CompletionItemKind.Text,
    val detail: String? = null,
    val insertText: String = label,
    val documentation: String? = null,
    val replaceRange: TextRange? = null,
    val insertTextFormat: InsertTextFormat = InsertTextFormat.PlainText,
)
