package com.itsvks.haumea.text

import com.itsvks.haumea.language.Language
import com.itsvks.haumea.native.DirtyLineRange
import com.itsvks.haumea.native.PackedOffsetRange
import com.itsvks.haumea.native.Rope
import com.itsvks.haumea.native.Searcher
import com.itsvks.haumea.native.SyntaxEngine
import com.itsvks.haumea.native.SyntaxTree

@JvmInline
value class Buffer internal constructor(private val ptr: Long) : AutoCloseable {

    internal val isValid: Boolean get() = ptr != 0L
    internal val isClosed: Boolean get() = ptr == 0L

    val length get() = Rope.lenUtf16(ptr)
    val lineCount get() = Rope.lineCount(ptr)
    val hasGrammar get() = SyntaxEngine.hasGrammar(ptr)

    operator fun get(index: Int) = substring(index, index + 1)[0]

    fun substring(start: Int, end: Int): String {
        return if (end - start <= FAST_STRING_MAX_UNITS) {
            Rope.substringFast(ptr, start, end) ?: Rope.substring(ptr, start, end)
        } else {
            Rope.substring(ptr, start, end)
        }
    }

    @IgnorableReturnValue
    fun setLanguage(language: Language, parseNow: Boolean = true): Boolean {
        return SyntaxEngine.setLanguage(ptr, language.id, parseNow)
    }

    fun line(lineIndex: Int): String = Rope.lineFast(ptr, lineIndex) ?: Rope.line(ptr, lineIndex)

    fun lineStart(lineIndex: Int) = Rope.lineStart(ptr, lineIndex)

    fun lineOf(offset: Int) = Rope.lineOf(ptr, offset)

    fun lines(start: Int, end: Int): List<String> {
        return if (end <= start) {
            emptyList()
        } else {
            Rope.lines(ptr, start, end).split('\n')
        }
    }

    internal fun replace(start: Int, end: Int, text: String, parseNow: Boolean) =
        DirtyLineRange(Rope.replace(ptr, start, end, text, parseNow))

    internal fun replaceAll(
        query: String,
        replacement: String,
        matchCase: Boolean,
        wholeWord: Boolean,
        useRegex: Boolean,
        parseNow: Boolean,
    ): Int {
        return Searcher.replaceAll(
            docPtr = ptr,
            query = query,
            replacement = replacement,
            matchCase = matchCase,
            wholeWord = wholeWord,
            useRegex = useRegex,
            parseNow = parseNow
        )
    }

    internal fun replaceBatch(
        starts: IntArray,
        ends: IntArray,
        texts: Array<String>,
        parseNow: Boolean,
    ) = DirtyLineRange(Rope.replaceBatch(ptr, starts, ends, texts, parseNow))

    internal fun highlightLines(start: Int, end: Int): IntArray {
        return if (end <= start) {
            EMPTY_HIGHLIGHTS
        } else {
            SyntaxEngine.highlightLines(ptr, start, end)
        }
    }

    internal fun sampleMinimapLines(step: Int, maxLines: Int) = Rope.sampleMinimapLines(ptr, step, maxLines)

    internal fun foldingRanges() = SyntaxEngine.foldingRanges(ptr)

    /**
     * @return Packed `(startUtf16 << 32) | (endUtf16 & 0xFFFFFFFF)` or `-1L` when none exists.
     */
    internal fun enclosingNodeRange(start: Int, end: Int) =
        PackedOffsetRange(SyntaxEngine.enclosingNodeRange(ptr, start, end))

    fun snapshot() = BufferSnapshot(Rope.snapshot(ptr))

    /**
     * Replaces current content with [snapshot] (ownership consumed).
     *
     * Returns `true` when the syntax tree is ready (restored from snapshot, parsed synchronously,
     * or no grammar applies).
     */
    fun restore(snapshot: BufferSnapshot, parseNow: Boolean): Boolean =
        Rope.restoreSnapshot(ptr, snapshot.ptr, parseNow)

    internal fun attachTree(tree: SyntaxTree) {
        SyntaxEngine.attachTree(ptr, tree.ptr)
    }

    internal fun documentSymbols() = SyntaxEngine.documentSymbols(ptr)
    internal fun symbolBreadcrumbs(offsetUtf16: Int) = SyntaxEngine.symbolBreadcrumbs(ptr, offsetUtf16)

    /**
     * Returns tree-sitter `indents.scm` indent depth at UTF-16 [offsetUtf16], or `-1` when unavailable/ignored
     */
    internal fun suggestedIndentLevel(offsetUtf16: Int, includeBranchDedent: Boolean = false) =
        SyntaxEngine.suggestedIndentLevel(ptr, offsetUtf16, includeBranchDedent)

    override fun close() {
        if (ptr != 0L) Rope.free(ptr)
    }

    companion object {
        val Closed = Buffer(0L)

        private const val FAST_STRING_MAX_UNITS = 4 * 1024

        private val EMPTY_HIGHLIGHTS = IntArray(0)
    }
}

fun Buffer(
    text: String,
    language: Language = Language.PlainText,
    parseNow: Boolean = true
): Buffer = Buffer(Rope.create(text, language.id, parseNow))
