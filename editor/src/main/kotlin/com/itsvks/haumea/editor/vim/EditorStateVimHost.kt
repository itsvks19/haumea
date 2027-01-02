package com.itsvks.haumea.editor.vim

import com.itsvks.haumea.editor.EditorState
import com.itsvks.haumea.editor.settings.VimOptions
import com.itsvks.haumea.event.VimCommand
import com.itsvks.haumea.event.VimModeChanged
import com.itsvks.haumea.text.search.SearchOptions
import kotlin.math.max

internal class EditorStateVimHost(private val state: EditorState) : VimHost {

    var clipboardReader: (() -> String?)? = null
    var clipboardWriter: ((String) -> Unit)? = null

    override val length: Int get() = state.length
    override val lineCount: Int get() = state.lineCount
    override val readOnly: Boolean get() = state.readOnly
    override val options: VimOptions get() = state.settings.vim
    override val indentSize: Int get() = state.settings.indentSize
    override val useTabs: Boolean get() = state.settings.useTabs

    override val cursor: Int
        get() = state.cursor

    override val anchor: Int
        get() = state.anchor

    override fun lineOf(offset: Int): Int = state.buffer.lineOf(offset.coerceIn(0, state.length))

    override fun lineStart(line: Int): Int = state.buffer.lineStart(line.coerceIn(0, max(0, state.lineCount - 1)))

    override fun lineText(line: Int): String = state.buffer.line(line.coerceIn(0, max(0, state.lineCount - 1)))

    override fun substring(start: Int, end: Int): String {
        val s = start.coerceIn(0, state.length)
        val e = end.coerceIn(s, state.length)
        return state.buffer.substring(s, e)
    }

    override fun replace(start: Int, end: Int, text: String, cursorAfter: Int) {
        state.replace(start, end, text, cursorAfter = cursorAfter)
    }

    override fun setCursor(offset: Int) {
        state.moveCursorTo(offset.coerceIn(0, state.length), extend = false)
    }

    override fun setSelection(anchor: Int, cursor: Int) {
        state.selectRange(anchor, cursor, reveal = true)
    }

    override fun setVisualCaretOffset(offset: Int) {
        val safe = if (offset >= 0) offset.coerceIn(0, state.length) else -1
        if (state.vimVisualCaretOffset != safe) {
            state.vimVisualCaretOffset = safe
        }
    }

    override fun undo(): Boolean = state.undo()

    override fun redo(): Boolean = state.redo()

    override fun beginUndoGroup() {
        state.history.beginGroup()
    }

    override fun endUndoGroup() {
        state.history.endGroup()
    }

    override fun toggleLineComment(startLine: Int, endLine: Int): Boolean {
        val s = state.buffer.lineStart(startLine.coerceIn(0, max(0, state.lineCount - 1)))
        val safeEnd = endLine.coerceIn(startLine.coerceIn(0, max(0, state.lineCount - 1)), max(0, state.lineCount - 1))
        val e = state.buffer.lineStart(safeEnd) + state.buffer.line(safeEnd).length
        val prevCursor = state.cursor
        val prevAnchor = state.anchor
        state.selectRange(s, e, reveal = false)
        val changed = state.toggleLineComment()
        state.selectRange(
            prevAnchor.coerceIn(0, state.length),
            prevCursor.coerceIn(0, state.length),
            reveal = false,
        )
        return changed
    }

    override fun scrollLines(deltaLines: Int) {
        val lh = state.lineHeightPx.coerceAtLeast(1f).toDouble()
        val maxY = max(
            0.0,
            state.visualIndex.total().toDouble() * lh - state.viewportHeight.toDouble() +
                state.settings.extraBottomSpacePx(lh.toFloat(), state.viewportHeight.toFloat()).toDouble(),
        )
        val nextY = (state.scrollYD + deltaLines.toDouble() * lh).coerceIn(0.0, maxY)
        state.setScrollYD(nextY)
        state.version++
    }

    override fun alignLineInViewport(line: Int, alignment: VimScrollAlignment) {
        val lh = state.lineHeightPx.coerceAtLeast(1f).toDouble()
        val vp = state.viewportHeight.toDouble()
        if (vp <= 0.0) return
        val lineY = state.visualIndex.prefixSum(line.coerceIn(0, max(0, state.lineCount - 1))).toDouble() * lh
        val targetY = when (alignment) {
            VimScrollAlignment.Top -> lineY
            VimScrollAlignment.Center -> lineY - vp * 0.5 + lh * 0.5
            VimScrollAlignment.Bottom -> lineY - vp + lh
        }
        val maxY = max(
            0.0,
            state.visualIndex.total().toDouble() * lh - vp +
                state.settings.extraBottomSpacePx(lh.toFloat(), vp.toFloat()).toDouble(),
        )
        state.setScrollYD(targetY.coerceIn(0.0, maxY))
        state.version++
    }

    override fun viewportLines(): Int {
        val lh = state.lineHeightPx
        val vp = state.viewportHeight
        return if (lh > 0f && vp > 0) (vp / lh).toInt().coerceAtLeast(1) else 20
    }

    override fun firstVisibleLine(): Int {
        val lh = state.lineHeightPx.coerceAtLeast(1f).toDouble()
        val row = (state.scrollYD / lh).toInt().coerceAtLeast(0)
        return state.visualIndex.findLineAtRow(row).coerceIn(0, max(0, state.lineCount - 1))
    }

    override fun stepVisibleLine(fromLine: Int, delta: Int): Int {
        if (state.lineCount <= 0) return 0
        var target = fromLine.coerceIn(0, state.lineCount - 1)
        if (delta == 0) return target
        val forward = delta > 0
        val steps = if (forward) delta else -delta
        repeat(steps) {
            val next = if (forward) {
                state.visualIndex.nextVisibleLine(target)
            } else {
                state.visualIndex.prevVisibleLine(target)
            }
            if (next < 0) return target
            target = next
        }
        return target
    }

    override fun findMatch(query: String, ignoreCase: Boolean, fromOffset: Int, forward: Boolean): IntRange? {
        if (query.isEmpty() || state.length == 0) return null
        val desiredMatchCase = !ignoreCase
        val cached = state.searchState
        if (cached.isActive &&
            !cached.isSearching &&
            cached.query == query &&
            cached.options.matchCase == desiredMatchCase &&
            cached.options.useRegex &&
            !cached.options.wholeWord &&
            cached.matches.isNotEmpty()
        ) {
            val matches = cached.matches
            if (forward) {
                var lo = 0
                var hi = matches.size
                while (lo < hi) {
                    val mid = (lo + hi) ushr 1
                    if (matches[mid].startOffset < fromOffset) lo = mid + 1 else hi = mid
                }
                val chosen = if (lo < matches.size) matches[lo] else matches[0]
                return chosen.startOffset until chosen.endOffset
            } else {
                var lo = -1
                var hi = matches.lastIndex
                while (lo < hi) {
                    val mid = (lo + hi + 1) ushr 1
                    if (matches[mid].startOffset <= fromOffset) lo = mid else hi = mid - 1
                }
                val chosen = if (lo >= 0) matches[lo] else matches.last()
                return chosen.startOffset until chosen.endOffset
            }
        }
        val text = state.buffer.substring(0, state.length)
        val start = fromOffset.coerceIn(0, text.length)
        val regex = try {
            val opts = if (ignoreCase) setOf(RegexOption.IGNORE_CASE) else emptySet()
            Regex(query, opts)
        } catch (_: Exception) {
            val escaped = Regex.escape(query)
            val opts = if (ignoreCase) setOf(RegexOption.IGNORE_CASE) else emptySet()
            Regex(escaped, opts)
        }

        if (forward) {
            val after = regex.find(text, start)
            if (after != null) return after.range
            return regex.find(text, 0)?.range
        } else {
            var lastBefore: IntRange? = null
            var lastOverall: IntRange? = null
            for (m in regex.findAll(text)) {
                lastOverall = m.range
                if (m.range.first <= start) lastBefore = m.range
            }
            return lastBefore ?: lastOverall
        }
    }

    override fun highlightSearch(query: String, ignoreCase: Boolean) {
        if (query.isEmpty()) {
            clearSearchHighlight()
            return
        }
        val prev = state.searchState
        val desiredMatchCase = !ignoreCase
        if (prev.isActive &&
            prev.query == query &&
            prev.options.matchCase == desiredMatchCase &&
            prev.options.useRegex &&
            !prev.options.wholeWord
        ) {
            return
        }
        state.find(
            query = query,
            options = SearchOptions(
                matchCase = desiredMatchCase,
                wholeWord = false,
                useRegex = true,
            ),
            selectFirst = false,
            fromOffset = state.cursor,
        )
    }

    override fun syncActiveSearchMatch(offset: Int) {
        state.syncActiveSearchMatch(offset)
    }

    override fun clearSearchHighlight() {
        if (state.searchState.isActive) {
            state.clearSearch()
        }
    }

    override fun readSystemClipboard(): String? = clipboardReader?.invoke()

    override fun writeSystemClipboard(text: String) {
        clipboardWriter?.invoke(text)
    }

    override fun applySetOption(raw: String): String {
        if (raw.isEmpty()) {
            val v = state.settings.vim
            val s = state.settings
            return buildString {
                if (s.showLineNumbers) append("nu ") else append("nonu ")
                if (s.relativeLineNumbers) append("rnu ") else append("nornu ")
                if (s.wordWrap) append("wrap ") else append("nowrap ")
                if (v.ignoreCase) append("ic ") else append("noic ")
                if (v.smartCase) append("scs ") else append("noscs ")
                if (!s.useTabs) append("et ") else append("noet ")
                append("ts=${s.indentSize}")
            }
        }
        val tokens = raw.split(Regex("\\s+")).filter { it.isNotEmpty() }
        val messages = ArrayList<String>()
        for (token in tokens) {
            val eqIdx = token.indexOf('=')
            val key = if (eqIdx >= 0) token.substring(0, eqIdx) else token
            val value = if (eqIdx >= 0) token.substring(eqIdx + 1) else null
            when (key) {
                "nu", "number" -> state.updateSettings { it.copy(showLineNumbers = true) }
                "nonu", "nonumber" -> state.updateSettings { it.copy(showLineNumbers = false) }
                "rnu", "relativenumber" -> state.updateSettings {
                    it.copy(relativeLineNumbers = true)
                }
                "nornu", "norelativenumber" -> state.updateSettings {
                    it.copy(relativeLineNumbers = false)
                }
                "wrap" -> state.updateSettings { it.copy(wordWrap = true) }
                "nowrap" -> state.updateSettings { it.copy(wordWrap = false) }
                "ic", "ignorecase" -> state.updateSettings {
                    it.copy(vim = it.vim.copy(ignoreCase = true))
                }
                "noic", "noignorecase" -> state.updateSettings {
                    it.copy(vim = it.vim.copy(ignoreCase = false))
                }
                "scs", "smartcase" -> state.updateSettings {
                    it.copy(vim = it.vim.copy(smartCase = true))
                }
                "noscs", "nosmartcase" -> state.updateSettings {
                    it.copy(vim = it.vim.copy(smartCase = false))
                }
                "et", "expandtab" -> state.updateSettings { it.copy(useTabs = false) }
                "noet", "noexpandtab" -> state.updateSettings { it.copy(useTabs = true) }
                "clipboard" -> when (value) {
                    "unnamed", "unnamedplus" -> state.updateSettings {
                        it.copy(vim = it.vim.copy(useSystemClipboard = true))
                    }
                    "" -> state.updateSettings {
                        it.copy(vim = it.vim.copy(useSystemClipboard = false))
                    }
                    else -> return "E: Invalid clipboard value: $value"
                }
                "ts", "tabstop", "sw", "shiftwidth" -> {
                    val n = value?.toIntOrNull()
                    if (n == null || n !in 1..16) return "E: Invalid number for $key: $value"
                    state.updateSettings { it.copy(indentSize = n) }
                }
                else -> return "E: Unknown option: $key"
            }
            messages.add(token)
        }
        return messages.joinToString(" ")
    }

    override fun onUiStateChanged(uiState: VimUiState) {
        state.vimState = uiState
    }

    override fun onModeChanged(mode: VimMode) {
        state.touchCaret()
        state.version++
        state.emitEvent { VimModeChanged(mode) }
    }

    override fun onCommand(command: String) {
        state.emitEvent { VimCommand(command) }
    }

    override fun onExitInsertLikeMode() {
        state.exitSnippet()
        state.clearLinkedEditing()
        state.dismissPopups()
        state.clearExtraCursors()
        state.setColumnSelectionMode(false)
        state.composingStart = -1
        state.composingEnd = -1
    }
}
