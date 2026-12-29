package com.itsvks.haumea.util

/**
 * When a fold placeholder starts with an opener (`{`, `(`, `[`, `<`) matching the trailing
 * non-whitespace character of [lineText], returns that column.
 */
internal fun replacedOpenerColumn(lineText: String, collapsedText: String): Int {
    if (collapsedText.isEmpty()) return -1
    val first = collapsedText[0]
    if (first != '{' && first != '(' && first != '[' && first != '<') return -1
    var idx = lineText.length - 1
    while (idx >= 0 && lineText[idx].isWhitespace()) idx--
    return if (idx >= 0 && lineText[idx] == first) idx else -1
}
