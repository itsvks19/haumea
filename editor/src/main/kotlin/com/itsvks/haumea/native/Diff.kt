package com.itsvks.haumea.native

internal object Diff {
    /**
     * Returns a flat packed `IntArray`:
     *
     * - Header (2 ints): `[opCount, inlineSpanCount]`
     * - Ops (`opCount * 5` ints): `[kind, oldStart, oldEnd, newStart, newEnd]`
     *   where `kind`: `0 = Equal`, `1 = Delete`, `2 = Insert`, `3 = Replace`.
     * - Inline spans (`inlineSpanCount * 4` ints): `[side, line, startUtf16, endUtf16]`
     *   where `side`: `0 = Original`, `1 = Modified`.
     */
    @JvmStatic
    external fun diffSnapshots(
        origSnapPtr: Long,
        modSnapPtr: Long,
        ignoreWhitespace: Boolean,
        includeInline: Boolean,
    ): IntArray
}
