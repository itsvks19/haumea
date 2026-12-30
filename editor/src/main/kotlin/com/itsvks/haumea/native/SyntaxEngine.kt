package com.itsvks.haumea.native

import dalvik.annotation.optimization.CriticalNative

internal object SyntaxEngine {

    @JvmStatic
    external fun setLanguage(ptr: Long, langId: String, parseNow: Boolean): Boolean

    @CriticalNative
    @JvmStatic
    external fun hasGrammar(ptr: Long): Boolean

    @JvmStatic
    external fun createCancelToken(): Long

    @JvmStatic
    external fun cancelToken(tokenPtr: Long)

    @JvmStatic
    external fun freeCancelToken(tokenPtr: Long)

    @JvmStatic
    external fun parseSnapshot(snapPtr: Long, langId: String): Long

    @JvmStatic
    external fun parseSnapshotCancellable(snapPtr: Long, langId: String, cancelToken: Long): Long

    @JvmStatic
    external fun attachTree(ptr: Long, treePtr: Long)

    @JvmStatic
    external fun freeTree(treePtr: Long)

    @JvmStatic
    external fun highlightLines(ptr: Long, start: Int, end: Int): IntArray

    @JvmStatic
    external fun foldingRanges(ptr: Long): IntArray

    @JvmStatic
    external fun foldingRangesForTree(snapPtr: Long, treePtr: Long): IntArray

    @JvmStatic
    external fun foldingRangesSnapshot(snapPtr: Long): IntArray

    /**
     * Packed `(startUtf16 << 32) | (endUtf16 & 0xFFFFFFFF)` or `-1L` when none exists.
     */
    @JvmStatic
    external fun enclosingNodeRange(ptr: Long, start: Int, end: Int): Long

    /**
     * Flat pre-order outline rows (`\n`-delimited): `kind\tdepth\tstartLine\tendLine\tselectionLine\tselectionCol\tname`.
     */
    @JvmStatic
    external fun documentSymbols(ptr: Long): String

    /**
     * Enclosing symbol breadcrumb path (root -> leaf) as `\n`-delimited TSV rows at UTF-16 [offset].
     */
    @JvmStatic
    external fun symbolBreadcrumbs(ptr: Long, offset: Int): String

    /**
     * Tree-sitter `indents.scm` indent level at UTF-16 [offset], or `-1` when unavailable/ignored.
     */
    @JvmStatic
    external fun suggestedIndentLevel(ptr: Long, offset: Int, includeBranchDedent: Boolean = false): Int
}
