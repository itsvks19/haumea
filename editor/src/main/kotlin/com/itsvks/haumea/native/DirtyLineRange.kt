package com.itsvks.haumea.native

/**
 * Packed `(dirtyStartLine << 32) | (dirtyEndLine & 0xFFFFFFFF)` returned by synchronous
 * incremental Tree-sitter edits, or [NeedsAsyncParse] (`-1L`).
 */
@JvmInline
internal value class DirtyLineRange(val packed: Long) {
    val isValid: Boolean get() = packed >= 0L

    val startLine: Int get() = (packed ushr 32).toInt()
    val endLine: Int get() = packed.toInt()

    companion object {
        val NeedsAsyncParse = DirtyLineRange(-1L)
    }
}
