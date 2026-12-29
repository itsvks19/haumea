package com.itsvks.haumea.native

internal object Merge {
    /**
     * Returns a flat `IntArray`:
     * - Header (1 int): `[hunkCount]`
     * - Hunks (`hunkCount * 7` ints):
     *   `[kind, baseStart, baseEnd, oursStart, oursEnd, theirsStart, theirsEnd]`
     *   where `kind`: `0 = Equal, 1 = OursOnly, 2 = TheirsOnly, 3 = BothSame, 4 = Conflict`.
     */
    @JvmStatic
    external fun merge3Snapshots(
        baseSnapPtr: Long,
        oursSnapPtr: Long,
        theirsSnapPtr: Long,
        ignoreWhitespace: Boolean,
    ): IntArray
}
