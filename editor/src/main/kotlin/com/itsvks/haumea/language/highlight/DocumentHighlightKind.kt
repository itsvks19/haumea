package com.itsvks.haumea.language.highlight

/**
 * Classification of a [DocumentHighlight] occurrence.
 */
enum class DocumentHighlightKind {
    /**
     * General textual occurrence without read/write distinction.
     */
    Text,

    /**
     * Read access to a symbol (such as reading a variable value).
     */
    Read,

    /**
     * Write access to a symbol (such as assigning to a variable).
     */
    Write,
}
