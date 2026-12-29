package com.itsvks.haumea.native

import com.itsvks.haumea.text.Buffer

/**
 * Packed `(startUtf16 << 32) | (endUtf16 & 0xFFFFFFFF)` returned by [Buffer.enclosingNodeRange],
 * or [None] (`-1L`).
 */
@JvmInline
internal value class PackedOffsetRange(val packed: Long) {

    val isValid: Boolean get() = packed >= 0L

    val start: Int get() = (packed ushr 32).toInt()
    val end: Int get() = packed.toInt()

    companion object {
        val None = PackedOffsetRange(-1L)
    }
}
