package com.itsvks.haumea.native

import com.itsvks.haumea.text.Buffer

@JvmInline
internal value class RopeBuilder(val ptr: Long) {
    val isValid: Boolean get() = ptr != 0L

    fun pushBytes(bytes: ByteArray, length: Int) {
        Rope.ropeBuilderPushBytes(ptr, bytes, length)
    }

    fun finish(langId: String, parseNow: Boolean) =
        Buffer(Rope.ropeBuilderFinish(ptr, langId, parseNow))

    fun free() {
        Rope.ropeBuilderFree(ptr)
    }
}

internal fun RopeBuilder() = RopeBuilder(Rope.ropeBuilderCreate())
