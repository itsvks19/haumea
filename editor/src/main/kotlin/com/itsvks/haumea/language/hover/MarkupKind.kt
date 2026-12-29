package com.itsvks.haumea.language.hover

/**
 * Describes the content format of documentation text in [HoverInfo], completion items,
 * or signatures.
 *
 * @property value Lowercase format identifier string.
 */
@JvmInline
value class MarkupKind(val value: String) {

    override fun toString(): String = value

    companion object {
        val PlainText = MarkupKind("plaintext")
        val Markdown = MarkupKind("markdown")
    }
}
