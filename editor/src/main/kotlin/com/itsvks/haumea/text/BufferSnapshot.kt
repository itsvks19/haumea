package com.itsvks.haumea.text

import com.itsvks.haumea.native.SyntaxTree
import com.itsvks.haumea.native.Diff
import com.itsvks.haumea.native.Merge
import com.itsvks.haumea.native.Rope
import com.itsvks.haumea.native.Searcher
import com.itsvks.haumea.native.SyntaxEngine

/**
 * Structurally shared immutable handle to a `Buffer` snapshot.
 *
 * Safe to share across background threads, release with [free] or transfer to [Buffer.restore].
 */
@JvmInline
value class BufferSnapshot internal constructor(internal val ptr: Long) {

    val isValid: Boolean get() = ptr != 0L

    fun readChunk(byteOffset: Long, maxBytes: Int) = Rope.snapshotByteChunk(ptr, byteOffset, maxBytes)

    internal fun sampleMinimapLines(step: Int, maxLines: Int) = Rope.sampleMinimapLinesSnapshot(ptr, step, maxLines)

    internal fun findAll(
        query: String,
        matchCase: Boolean,
        wholeWord: Boolean,
        useRegex: Boolean,
        maxMatches: Int,
    ) = Searcher.findAllSnapshot(ptr, query, matchCase, wholeWord, useRegex, maxMatches)

    internal fun parse(langId: String) = SyntaxTree(SyntaxEngine.parseSnapshot(ptr, langId))

    internal fun parseCancellable(langId: String, cancelToken: Long) =
        SyntaxTree(SyntaxEngine.parseSnapshotCancellable(ptr, langId, cancelToken))

    internal fun foldingRangesForTree(tree: SyntaxTree) =
        SyntaxEngine.foldingRangesForTree(ptr, tree.ptr)

    internal fun foldingRanges() = SyntaxEngine.foldingRangesSnapshot(ptr)

    internal fun diffTo(
        modified: BufferSnapshot,
        ignoreWhitespace: Boolean,
        includeInline: Boolean,
    ) = Diff.diffSnapshots(ptr, modified.ptr, ignoreWhitespace, includeInline)

    internal fun mergeWith(
        ours: BufferSnapshot,
        theirs: BufferSnapshot,
        ignoreWhitespace: Boolean,
    ) = Merge.merge3Snapshots(ptr, ours.ptr, theirs.ptr, ignoreWhitespace)

    fun free() {
        Rope.freeSnapshot(ptr)
    }

    companion object {
        val Invalid = BufferSnapshot(0L)
    }
}
