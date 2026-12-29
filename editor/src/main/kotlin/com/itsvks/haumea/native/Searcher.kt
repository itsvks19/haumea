package com.itsvks.haumea.native

internal object Searcher {

    /**
     * @return a flat `IntArray` of 6-tuples: `[startOffsetUtf16, endOffsetUtf16, startLine, startColUtf16, endLine, endColUtf16, ...]`.
     * @throws IllegalArgumentException when [useRegex] is true and [query] is invalid.
     */
    @JvmStatic
    external fun findAllSnapshot(
        snapPtr: Long,
        query: String,
        matchCase: Boolean,
        wholeWord: Boolean,
        useRegex: Boolean,
        maxMatches: Int,
    ): IntArray

    /**
     * Replaces all occurrences of [query].
     *
     * @return the number of replacements performed.
     * @throws IllegalArgumentException when [useRegex] is true and [query] is invalid.
     */
    @JvmStatic
    external fun replaceAll(
        docPtr: Long,
        query: String,
        replacement: String,
        matchCase: Boolean,
        wholeWord: Boolean,
        useRegex: Boolean,
        parseNow: Boolean,
    ): Int
}
