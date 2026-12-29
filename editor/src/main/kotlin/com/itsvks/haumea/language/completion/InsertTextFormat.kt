package com.itsvks.haumea.language.completion

/**
 * Format describing how [CompletionItem.insertText] should be interpreted when accepted.
 */
enum class InsertTextFormat {
    /**
     * Inserts the text verbatim with no placeholder expansion.
     */
    PlainText,

    /**
     * Interprets the text as a snippet template containing placeholders or tab stops.
     */
    Snippet,
}
