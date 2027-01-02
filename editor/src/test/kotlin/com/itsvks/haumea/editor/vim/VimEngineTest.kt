package com.itsvks.haumea.editor.vim

import com.itsvks.haumea.editor.internal.rendering.visibleLineDistance
import com.itsvks.haumea.editor.settings.VimOptions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VimEngineTest {

    private class FakeVimHost(
        initialText: String = "",
        override var readOnly: Boolean = false,
        override var options: VimOptions = VimOptions(enabled = true),
        override var indentSize: Int = 4,
        override var useTabs: Boolean = false,
    ) : VimHost {
        private var buf: String = initialText
        override var cursor: Int = 0
            private set
        override var anchor: Int = 0
            private set
        var clipboard: String? = null
        var relativeLineNumbers: Boolean = false
        var hiddenRanges: List<IntRange> = emptyList()
        var visualCaretOffset: Int = -1
            private set
        var lastSyncedSearchOffset: Int = -1
        val emittedCommands = ArrayList<String>()
        val emittedModes = ArrayList<VimMode>()

        private val undoStack = ArrayDeque<Triple<String, Int, Int>>()
        private val redoStack = ArrayDeque<Triple<String, Int, Int>>()
        private var groupDepth = 0
        private var groupSaved = false

        override val length: Int get() = buf.length
        override val lineCount: Int get() = buf.count { it == '\n' } + 1

        val text: String get() = buf

        override fun lineOf(offset: Int): Int {
            val safe = offset.coerceIn(0, buf.length)
            var line = 0
            for (i in 0 until safe) {
                if (buf[i] == '\n') line++
            }
            return line
        }

        override fun lineStart(line: Int): Int {
            if (line <= 0) return 0
            var curLine = 0
            for (i in buf.indices) {
                if (buf[i] == '\n') {
                    curLine++
                    if (curLine == line) return i + 1
                }
            }
            return buf.length
        }

        override fun lineText(line: Int): String {
            val start = lineStart(line)
            val nl = buf.indexOf('\n', start)
            return if (nl < 0) buf.substring(start) else buf.substring(start, nl)
        }

        override fun substring(start: Int, end: Int): String =
            buf.substring(start.coerceIn(0, buf.length), end.coerceIn(start.coerceIn(0, buf.length), buf.length))

        override fun replace(start: Int, end: Int, text: String, cursorAfter: Int) {
            if (readOnly) return
            recordUndo()
            val s = start.coerceIn(0, buf.length)
            val e = end.coerceIn(s, buf.length)
            buf = buf.substring(0, s) + text + buf.substring(e)
            cursor = (if (cursorAfter < 0) s + text.length else cursorAfter).coerceIn(0, buf.length)
            anchor = cursor
        }

        private fun recordUndo() {
            if (groupDepth > 0) {
                if (!groupSaved) {
                    undoStack.addLast(Triple(buf, cursor, anchor))
                    groupSaved = true
                }
            } else {
                undoStack.addLast(Triple(buf, cursor, anchor))
            }
            redoStack.clear()
        }

        override fun setCursor(offset: Int) {
            cursor = offset.coerceIn(0, buf.length)
            anchor = cursor
        }

        override fun setSelection(anchor: Int, cursor: Int) {
            this.anchor = anchor.coerceIn(0, buf.length)
            this.cursor = cursor.coerceIn(0, buf.length)
        }

        override fun setVisualCaretOffset(offset: Int) {
            visualCaretOffset = offset
        }

        override fun undo(): Boolean {
            val prev = undoStack.removeLastOrNull() ?: return false
            redoStack.addLast(Triple(buf, cursor, anchor))
            buf = prev.first
            cursor = prev.second.coerceIn(0, buf.length)
            anchor = prev.third.coerceIn(0, buf.length)
            return true
        }

        override fun redo(): Boolean {
            val next = redoStack.removeLastOrNull() ?: return false
            undoStack.addLast(Triple(buf, cursor, anchor))
            buf = next.first
            cursor = next.second.coerceIn(0, buf.length)
            anchor = next.third.coerceIn(0, buf.length)
            return true
        }

        override fun beginUndoGroup() {
            if (groupDepth == 0) groupSaved = false
            groupDepth++
        }

        override fun endUndoGroup() {
            if (groupDepth > 0) {
                groupDepth--
                if (groupDepth == 0) groupSaved = false
            }
        }

        override fun toggleLineComment(startLine: Int, endLine: Int): Boolean {
            val s = lineStart(startLine)
            val e = lineStart(endLine) + lineText(endLine).length
            val lines = buf.substring(s, e).split('\n')
            val allCommented = lines.filter { it.isNotBlank() }.all { it.trimStart().startsWith("// ") }
            val updated = lines.joinToString("\n") { line ->
                if (line.isBlank()) line
                else if (allCommented) line.replaceFirst("// ", "")
                else "// $line"
            }
            replace(s, e, updated, cursorAfter = s)
            return true
        }

        override fun scrollLines(deltaLines: Int) {}
        override fun alignLineInViewport(line: Int, alignment: VimScrollAlignment) {}
        override fun viewportLines(): Int = 10
        override fun firstVisibleLine(): Int = 0

        override fun stepVisibleLine(fromLine: Int, delta: Int): Int {
            if (lineCount <= 0) return 0
            var target = fromLine.coerceIn(0, lineCount - 1)
            val step = if (delta >= 0) 1 else -1
            val count = if (delta >= 0) delta else -delta
            repeat(count) {
                var candidate = target + step
                while (candidate in 0 until lineCount && hiddenRanges.any { candidate in it }) {
                    candidate += step
                }
                if (candidate !in 0 until lineCount) return target
                target = candidate
            }
            return target
        }

        override fun findMatch(query: String, ignoreCase: Boolean, fromOffset: Int, forward: Boolean): IntRange? {
            if (query.isEmpty() || buf.isEmpty()) return null
            val opts = if (ignoreCase) setOf(RegexOption.IGNORE_CASE) else emptySet()
            val regex = Regex(query, opts)
            return if (forward) {
                regex.find(buf, fromOffset.coerceIn(0, buf.length))?.range ?: regex.find(buf, 0)?.range
            } else {
                var best: IntRange? = null
                var last: IntRange? = null
                for (m in regex.findAll(buf)) {
                    last = m.range
                    if (m.range.first <= fromOffset.coerceIn(0, buf.length)) best = m.range
                }
                best ?: last
            }
        }

        override fun highlightSearch(query: String, ignoreCase: Boolean) {}
        override fun syncActiveSearchMatch(offset: Int) { lastSyncedSearchOffset = offset }
        override fun clearSearchHighlight() {}

        override fun readSystemClipboard(): String? = clipboard
        override fun writeSystemClipboard(text: String) { clipboard = text }

        override fun applySetOption(raw: String): String {
            return when (raw) {
                "rnu" -> { relativeLineNumbers = true; "rnu" }
                "nornu" -> { relativeLineNumbers = false; "nornu" }
                "ic" -> { options = options.copy(ignoreCase = true); "ic" }
                "noic" -> { options = options.copy(ignoreCase = false); "noic" }
                else -> "E: Unknown option: $raw"
            }
        }

        override fun onModeChanged(mode: VimMode) {
            emittedModes.add(mode)
        }

        override fun onCommand(command: String) {
            emittedCommands.add(command)
        }
    }

    private fun type(engine: VimEngine, host: FakeVimHost, seq: String) {
        for (ch in seq) {
            val consumed = engine.handleKey(VimKey.CharKey(ch))
            if (!consumed && engine.mode == VimMode.Insert) {
                host.replace(host.cursor, host.cursor, ch.toString())
            }
        }
    }

    private fun esc(engine: VimEngine) {
        engine.handleKey(VimKey.Escape)
    }

    private fun enter(engine: VimEngine, host: FakeVimHost) {
        if (!engine.handleKey(VimKey.Enter) && engine.mode == VimMode.Insert) {
            host.replace(host.cursor, host.cursor, "\n")
        }
    }

    private fun ctrl(engine: VimEngine, ch: Char) {
        engine.handleKey(VimKey.CharKey(ch, ctrl = true))
    }

    @Test
    fun basicMotionsAndCounts() {
        val host = FakeVimHost("  alpha\n\n    beta gamma\nend")
        val engine = VimEngine(host)

        type(engine, host, "$")
        assertEquals(6, host.cursor) // 'a' at end of "  alpha"

        type(engine, host, "^")
        assertEquals(2, host.cursor) // first non-blank 'a'

        type(engine, host, "0")
        assertEquals(0, host.cursor)

        type(engine, host, "G")
        assertEquals(host.lineStart(3), host.cursor)

        type(engine, host, "gg")
        assertEquals(2, host.cursor)

        // Sticky column across empty line
        type(engine, host, "06l")
        assertEquals(6, host.cursor)
        type(engine, host, "j")
        assertEquals(8, host.cursor) // empty line
        type(engine, host, "j")
        assertEquals(host.lineStart(2) + 6, host.cursor) // back to col 6 on "    beta gamma"
    }

    @Test
    fun wordMotionsAndFindChar() {
        val host = FakeVimHost("foo_bar = baz(1, 2);")
        val engine = VimEngine(host)

        type(engine, host, "w")
        assertEquals(8, host.cursor) // '='
        type(engine, host, "w")
        assertEquals(10, host.cursor) // 'baz'
        type(engine, host, "e")
        assertEquals(12, host.cursor) // 'z'
        type(engine, host, "b")
        assertEquals(10, host.cursor) // 'b'
        type(engine, host, "B")
        assertEquals(8, host.cursor) // '='

        type(engine, host, "0f(")
        assertEquals(13, host.cursor)
        type(engine, host, "%")
        assertEquals(18, host.cursor)
        type(engine, host, "0t,")
        assertEquals(14, host.cursor) // '1'
        type(engine, host, ";")
        assertEquals(14, host.cursor) // no second ','
        type(engine, host, "T(")
        assertEquals(14, host.cursor)
    }

    @Test
    fun deleteChangeYankPaste() {
        val host = FakeVimHost("one\ntwo\nthree")
        val engine = VimEngine(host)

        type(engine, host, "jdd")
        assertEquals("one\nthree", host.text)
        type(engine, host, "p")
        assertEquals("one\nthree\ntwo", host.text)

        type(engine, host, "ggyyP")
        assertEquals("one\none\nthree\ntwo", host.text)
    }

    @Test
    fun deleteLastLineRemovesPrecedingNewline() {
        val host = FakeVimHost("first\nsecond")
        val engine = VimEngine(host)

        type(engine, host, "Gdd")
        assertEquals("first", host.text)
    }

    @Test
    fun wordAndTextObjects() {
        val host = FakeVimHost("val msg = \"hello world\"")
        val engine = VimEngine(host)

        type(engine, host, "fhc")
        type(engine, host, "i\"")
        assertEquals(VimMode.Insert, engine.mode)
        type(engine, host, "hi")
        esc(engine)
        assertEquals("val msg = \"hi\"", host.text)

        type(engine, host, "0wdiw")
        assertEquals("val  = \"hi\"", host.text)

        type(engine, host, "0fhda\"")
        assertEquals("val  = ", host.text)
    }

    @Test
    fun bracketTextObjectsAndChangeWord() {
        val host = FakeVimHost("call(foo, bar)")
        val engine = VimEngine(host)

        type(engine, host, "ffci(")
        type(engine, host, "x")
        esc(engine)
        assertEquals("call(x)", host.text)

        type(engine, host, "0cwf")
        esc(engine)
        assertEquals("f(x)", host.text)
    }

    @Test
    fun visualAndVisualLineModes() {
        val host = FakeVimHost("alpha\nbeta\ngamma")
        val engine = VimEngine(host)

        type(engine, host, "vllU")
        assertEquals("ALPha\nbeta\ngamma", host.text)
        assertEquals(VimMode.Normal, engine.mode)

        type(engine, host, "Vj>")
        assertEquals("    ALPha\n    beta\ngamma", host.text)

        type(engine, host, "gv<")
        assertEquals("ALPha\nbeta\ngamma", host.text)

        type(engine, host, "ggVjd")
        assertEquals("gamma", host.text)
    }

    @Test
    fun insertUndoIsGroupedAndDotRepeats() {
        val host = FakeVimHost("hello")
        val engine = VimEngine(host)

        type(engine, host, "A world")
        esc(engine)
        assertEquals("hello world", host.text)

        // Single undo reverts the entire Insert session
        type(engine, host, "u")
        assertEquals("hello", host.text)

        ctrl(engine, 'r')
        assertEquals("hello world", host.text)

        // Dot repeat appends " world" again
        type(engine, host, ".")
        assertEquals("hello world world", host.text)
    }

    @Test
    fun replaceAndJoinAndComment() {
        val host = FakeVimHost("abc\n    def")
        val engine = VimEngine(host)

        type(engine, host, "2rx")
        assertEquals("xxc\n    def", host.text)

        type(engine, host, "J")
        assertEquals("xxc def", host.text)

        type(engine, host, "gcc")
        assertEquals("// xxc def", host.text)
        type(engine, host, "gcc")
        assertEquals("xxc def", host.text)
    }

    @Test
    fun registersAndSystemClipboard() {
        val host = FakeVimHost("one two three")
        val engine = VimEngine(host)

        type(engine, host, "\"ayw")
        type(engine, host, "w\"+yw")
        assertEquals("two ", host.clipboard)

        type(engine, host, "0\"aP")
        assertEquals("one one two three", host.text)
    }

    @Test
    fun searchSmartCaseAndSubstitute() {
        val host = FakeVimHost("Foo foo FOO bar")
        val engine = VimEngine(host)

        // lowercase search is case-insensitive
        type(engine, host, "/foo")
        enter(engine, host)
        assertEquals(4, host.cursor) // matches "foo" after cursor 0

        type(engine, host, "n")
        assertEquals(8, host.cursor) // "FOO"

        // Escape during search restores original position
        type(engine, host, "/bar")
        assertEquals(12, host.cursor)
        esc(engine)
        assertEquals(8, host.cursor)

        // :%s substitution
        type(engine, host, ":%s/foo/baz/gi")
        enter(engine, host)
        assertEquals("baz baz baz bar", host.text)
    }

    @Test
    fun exCommandsAndSetAndMarks() {
        val host = FakeVimHost("line1\nline2\nline3\nline4")
        val engine = VimEngine(host)

        type(engine, host, ":3")
        enter(engine, host)
        assertEquals(host.lineStart(2), host.cursor)

        type(engine, host, "ma")
        type(engine, host, "gg'a")
        assertEquals(host.lineStart(2), host.cursor)

        type(engine, host, ":set rnu")
        enter(engine, host)
        assertTrue(host.relativeLineNumbers)

        type(engine, host, ":set nornu")
        enter(engine, host)
        assertTrue(!host.relativeLineNumbers)

        type(engine, host, ":wq")
        enter(engine, host)
        assertEquals(listOf("wq"), host.emittedCommands)
    }

    @Test
    fun macroRecordingAndPlayback() {
        val host = FakeVimHost("a\nb\nc")
        val engine = VimEngine(host)

        type(engine, host, "qaI- ")
        esc(engine)
        type(engine, host, "jq")

        type(engine, host, "2@a")
        assertEquals("- a\n- b\n- c", host.text)
    }

    @Test
    fun imeCommitAndDeleteSurroundingInNormalMode() {
        val host = FakeVimHost("hello world")
        val engine = VimEngine(host)

        // Soft keyboard commits "w" as normal-mode motion instead of inserting
        assertTrue(engine.handleCommitText("w"))
        assertEquals("hello world", host.text)
        assertEquals(6, host.cursor)

        // Soft keyboard backspace moves left in Normal mode
        assertTrue(engine.handleDeleteSurrounding(1, 0))
        assertEquals(5, host.cursor)
    }

    @Test
    fun readOnlyBlocksMutations() {
        val host = FakeVimHost("immutable", readOnly = true)
        val engine = VimEngine(host)

        type(engine, host, "dd")
        assertEquals("Buffer is read-only", engine.uiState.lastError)

        type(engine, host, "xciwnew")
        assertEquals("immutable", host.text)
        assertEquals(VimMode.Normal, engine.mode)
    }

    @Test
    fun visualCaretOffsetSitsOnActiveCharAndResetsOnExit() {
        val host = FakeVimHost("abcdef")
        val engine = VimEngine(host)

        type(engine, host, "vll")
        assertEquals(0, host.anchor)
        assertEquals(3, host.cursor) // exclusive end for selection highlight "abc"
        assertEquals(2, host.visualCaretOffset) // block caret on 'c'

        esc(engine)
        assertEquals(-1, host.visualCaretOffset)
    }

    @Test
    fun searchSyncsActiveMatchOffset() {
        val host = FakeVimHost("foo one foo two foo")
        val engine = VimEngine(host)

        type(engine, host, "/foo")
        enter(engine, host)
        assertEquals(8, host.lastSyncedSearchOffset)

        type(engine, host, "n")
        assertEquals(16, host.lastSyncedSearchOffset)
    }

    @Test
    fun visibleLineDistanceSkipsCollapsedFolds() {
        val hidden = listOf(2..4, 8..10)
        assertEquals(2, visibleLineDistance(0, 5, hidden))
        assertEquals(2, visibleLineDistance(5, 0, hidden))
        assertEquals(1, visibleLineDistance(0, 1, hidden))
        assertEquals(4, visibleLineDistance(0, 7, hidden))
        assertEquals(6, visibleLineDistance(0, 12, hidden))
        assertEquals(12, visibleLineDistance(0, 12, emptyList()))
    }

    @Test
    fun verticalMotionsSkipCollapsedFolds() {
        val host = FakeVimHost("L0\nL1\nL2\nL3\nL4\nL5\nL6")
        host.hiddenRanges = listOf(2..4)
        val engine = VimEngine(host)

        // From line 0, relative distance to line 5 is 2 (visible: L0, L1, L5)
        assertEquals(2, visibleLineDistance(0, 5, host.hiddenRanges))

        // 2j lands directly on L5 (line index 5), skipping folded L2..L4
        type(engine, host, "2j")
        assertEquals(5, host.lineOf(host.cursor))

        // k jumps straight back over the fold to L1 (line index 1)
        type(engine, host, "k")
        assertEquals(1, host.lineOf(host.cursor))

        // Visual 1j selects from L1 through L5 across the closed fold
        type(engine, host, "Vj")
        assertEquals(1, host.lineOf(host.anchor))
        assertEquals(5, host.lineOf(host.visualCaretOffset))
        esc(engine)

        // dj from L1 deletes through L5 (leaving only L0 and L6)
        type(engine, host, "k")
        type(engine, host, "dj")
        assertEquals("L0\nL6", host.text)
    }
}
