package com.itsvks.haumea.native

import dalvik.annotation.optimization.CriticalNative
import dalvik.annotation.optimization.FastNative

internal object Rope {
    @JvmStatic
    external fun create(text: String, langId: String, parseNow: Boolean): Long

    @JvmStatic
    external fun free(ptr: Long)

    @CriticalNative
    @JvmStatic
    external fun snapshot(ptr: Long): Long

    @JvmStatic
    external fun freeSnapshot(snapPtr: Long)

    @JvmStatic
    external fun snapshotByteChunk(snapPtr: Long, byteOffset: Long, maxBytes: Int): ByteArray

    @JvmStatic
    external fun ropeBuilderCreate(): Long

    @JvmStatic
    external fun ropeBuilderPushBytes(builderPtr: Long, bytes: ByteArray, len: Int)

    @JvmStatic
    external fun ropeBuilderFinish(builderPtr: Long, langId: String, parseNow: Boolean): Long

    @JvmStatic
    external fun ropeBuilderFree(builderPtr: Long)

    @JvmStatic
    external fun restoreSnapshot(ptr: Long, snapPtr: Long, parseNow: Boolean): Boolean

    @JvmStatic
    external fun replace(ptr: Long, start: Int, end: Int, text: String, parseNow: Boolean): Long

    @JvmStatic
    external fun replaceBatch(
        ptr: Long,
        starts: IntArray,
        ends: IntArray,
        texts: Array<String>,
        parseNow: Boolean,
    ): Long

    @CriticalNative
    @JvmStatic
    external fun lenUtf16(ptr: Long): Int

    @CriticalNative
    @JvmStatic
    external fun lineCount(ptr: Long): Int

    /**
     * Fast path for lines `<= 4096` UTF-8 bytes, returns `null` to fall back to [line]
     */
    @FastNative
    @JvmStatic
    external fun lineFast(ptr: Long, i: Int): String?

    @JvmStatic
    external fun line(ptr: Long, i: Int): String

    @JvmStatic
    external fun lines(ptr: Long, start: Int, end: Int): String // joined by '\n'

    @JvmStatic
    external fun sampleMinimapLines(ptr: Long, step: Int, maxLines: Int): String

    @JvmStatic
    external fun sampleMinimapLinesSnapshot(snapPtr: Long, step: Int, maxLines: Int): String

    @CriticalNative
    @JvmStatic
    external fun lineStart(ptr: Long, i: Int): Int

    @CriticalNative
    @JvmStatic
    external fun lineOf(ptr: Long, off: Int): Int

    /**
     * Fast path for slices `<= 4096` UTF-8 bytes, returns `null` to fall back to [substring]
     */
    @FastNative
    @JvmStatic
    external fun substringFast(ptr: Long, start: Int, end: Int): String?

    @JvmStatic
    external fun substring(ptr: Long, start: Int, end: Int): String
}
