package com.itsvks.haumea.language.hover

import androidx.compose.runtime.Immutable
import com.itsvks.haumea.text.TextRange

/**
 * Hover documentation payload returned for a position or range in the document.
 *
 * @property contents Documentation text formatted according to [kind].
 * @property range Optional source range associated with the hovered symbol.
 * @property kind Content format of [contents]. Defaults to [MarkupKind.PlainText].
 * @property data Optional provider-specific payload attached to this hover result.
 */
@Immutable
data class HoverInfo(
    val contents: String,
    val range: TextRange? = null,
    val kind: MarkupKind = MarkupKind.PlainText,
    val data: Any? = null,
) {
    /**
     * [kind] and [contents] combined as a [MarkupContent].
     */
    val markup: MarkupContent get() = MarkupContent(kind, contents)

    /**
     * Creates a [HoverInfo] from a [MarkupContent] instance.
     *
     * @param markup Documentation content and its format kind.
     * @param range Optional source range associated with the hovered symbol.
     * @param data Optional provider-specific payload attached to this hover result.
     */
    constructor(
        markup: MarkupContent,
        range: TextRange? = null,
        data: Any? = null,
    ) : this(contents = markup.value, range = range, kind = markup.kind, data = data)
}
