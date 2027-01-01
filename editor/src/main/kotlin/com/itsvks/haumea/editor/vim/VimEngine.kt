package com.itsvks.haumea.editor.vim

import kotlin.math.max
import kotlin.math.min

internal class VimEngine(private val host: VimHost) {

    private data class RegisterEntry(val text: String, val linewise: Boolean)
    private data class FindState(val char: Char, val forward: Boolean, val till: Boolean)
    private data class VisualSelection(val anchor: Int, val cursor: Int, val linewise: Boolean)

    private enum class Operator {
        Delete,
        Change,
        Yank,
        Indent,
        Unindent,
        Comment,
        ToggleCase,
        Lowercase,
        Uppercase,
    }

    var mode: VimMode = VimMode.Normal
        private set

    var uiState: VimUiState = VimUiState()
        private set

    private var countText: String = ""
    private var operatorCount: Int? = null
    private var pendingOperator: Operator? = null
    private var pendingPrefix: String = "" // "", "g", "z", "m", "'", "`", "r", "f", "F", "t", "T", "\"", "q", "@", "i", "a", "op_i", "op_a"
    private var selectedRegister: Char = '"'
    private var explicitRegister: Boolean = false

    private var preferredCol: Int? = null
    private var visualAnchor: Int = 0
    private var visualCursor: Int = 0
    private var lastVisual: VisualSelection? = null

    private var commandBuffer: String = ""
    private var searchQuery: String = ""
    private var searchForward: Boolean = true
    private var searchOriginCursor: Int = 0
    private var searchOriginAnchor: Int = 0
    private var commandHistory = ArrayList<String>()
    private var commandHistoryIndex: Int = -1
    private var searchHistory = ArrayList<String>()
    private var searchHistoryIndex: Int = -1

    private var lastFind: FindState? = null
    private val registers = HashMap<Char, RegisterEntry>()
    private val marks = HashMap<Char, Int>()
    private var lastJumpOffset: Int? = null

    private var statusMessage: String? = null
    private var lastError: String? = null

    // Dot-repeat state
    private var currentChangeKeys = ArrayList<VimKey>()
    private var lastChangeKeys: List<VimKey> = emptyList()
    private var recordingChange: Boolean = false
    private var replaying: Boolean = false
    private var replayDepth: Int = 0

    // Macro recording
    private var recordingMacroReg: Char? = null
    private var currentMacroKeys = ArrayList<VimKey>()
    private val macros = HashMap<Char, List<VimKey>>()
    private var lastMacroReg: Char? = null

    // Replace mode original chars for backspace restore
    private val replaceStack = ArrayList<Char?>()

    // Track whether we currently have an open undo group in host
    private var undoGroupOpen: Boolean = false

    fun reset(toMode: VimMode = VimMode.Normal) {
        closeUndoGroupIfOpen()
        clearPending()
        statusMessage = null
        lastError = null
        commandBuffer = ""
        preferredCol = null
        replaceStack.clear()
        recordingChange = false
        currentChangeKeys.clear()
        setMode(toMode)
        if (toMode == VimMode.Normal) {
            clampAndSyncNormalCursor()
        }
        publishUiState()
    }

    /**
     * Handles a single [VimKey]. Returns `true` if Vim consumed the key, or `false` if the
     * editor should handle it normally (e.g., regular typing in Insert mode).
     */
    fun handleKey(key: VimKey): Boolean {
        if (recordingMacroReg != null && !replaying) {
            // Skip recording the terminating 'q' itself (handled in normal mode)
            val isStopMacro = mode == VimMode.Normal &&
                    pendingPrefix.isEmpty() &&
                    pendingOperator == null &&
                    key is VimKey.CharKey && !key.ctrl && !key.alt && key.char == 'q'
            if (!isStopMacro) {
                currentMacroKeys.add(key)
            }
        }

        // Ctrl+[ acts like Escape across all Vim modes
        val normalizedKey = if (key is VimKey.CharKey && key.ctrl && (key.char == '[' || key.char == 'c')) {
            VimKey.Escape
        } else {
            key
        }

        val consumed = when (mode) {
            VimMode.Normal -> handleNormalKey(normalizedKey)
            VimMode.Insert -> handleInsertKey(normalizedKey)
            VimMode.Replace -> handleReplaceKey(normalizedKey)
            VimMode.Visual, VimMode.VisualLine -> handleVisualKey(normalizedKey)
            VimMode.Command, VimMode.SearchForward, VimMode.SearchBackward -> handleCommandLineKey(normalizedKey)
        }

        publishUiState()
        return consumed
    }

    fun handleCommitText(text: String): Boolean {
        if (text.isEmpty()) return false
        if (mode == VimMode.Insert) {
            if (recordingChange && !replaying) {
                for (ch in text) currentChangeKeys.add(VimKey.CharKey(ch))
            }
            return false
        }
        var anyConsumed = false
        for (ch in text) {
            val key = if (ch == '\n' || ch == '\r') VimKey.Enter else VimKey.CharKey(ch)
            if (handleKey(key)) anyConsumed = true
        }
        return anyConsumed
    }

    fun handleDeleteSurrounding(before: Int, after: Int): Boolean {
        if (mode == VimMode.Insert) {
            if (recordingChange && !replaying) {
                repeat(before.coerceAtLeast(0)) { currentChangeKeys.add(VimKey.Backspace) }
                repeat(after.coerceAtLeast(0)) { currentChangeKeys.add(VimKey.Delete) }
            }
            return false
        }
        repeat(before.coerceAtLeast(0)) { handleKey(VimKey.Backspace) }
        repeat(after.coerceAtLeast(0)) { handleKey(VimKey.Delete) }
        return true
    }

    /**
     * Handles IME `performEditorAction`.
     * Returns `true` if consumed by Vim.
     */
    fun handleEditorAction(): Boolean {
        if (mode == VimMode.Insert) {
            if (recordingChange && !replaying) currentChangeKeys.add(VimKey.Enter)
            return false
        }
        return handleKey(VimKey.Enter)
    }

    /**
     * Clamps the cursor to valid Vim bounds when in Normal mode (e.g. after a tap or external move).
     */
    fun clampCursorForCurrentMode() {
        if (mode == VimMode.Normal) {
            val clamped = VimMotions.clampNormalOffset(host, host.cursor)
            if (clamped != host.cursor) {
                host.setCursor(clamped)
            }
        }
    }

    private fun handleInsertKey(key: VimKey): Boolean {
        when (key) {
            VimKey.Escape -> {
                val steppedBack = stepCursorBackAfterInsert()
                finishInsertSession(steppedBack)
                return true
            }

            is VimKey.CharKey -> {
                if (key.ctrl && key.char == 'w') {
                    deletePrevWordInInsert()
                    recordIfActive(key)
                    return true
                }
                if (key.ctrl && key.char == 'u') {
                    deleteToLineStartInInsert()
                    recordIfActive(key)
                    return true
                }
                if (key.ctrl && key.char == 'r') {
                    // Quick paste from unnamed register or ignore cleanly
                    return false
                }
                recordIfActive(key)
                if (replaying) {
                    host.replace(host.cursor, host.cursor, key.char.toString())
                    return true
                }
                return false
            }

            VimKey.Enter -> {
                recordIfActive(key)
                if (replaying) {
                    val line = host.lineOf(host.cursor)
                    val lineText = host.lineText(line)
                    val indent = lineText.takeWhile { it == ' ' || it == '\t' }
                    host.replace(host.cursor, host.cursor, "\n$indent")
                    return true
                }
                return false
            }

            VimKey.Backspace -> {
                recordIfActive(key)
                if (replaying) {
                    if (host.cursor > 0) {
                        host.replace(host.cursor - 1, host.cursor, "")
                    }
                    return true
                }
                return false
            }

            VimKey.Delete -> {
                recordIfActive(key)
                if (replaying) {
                    if (host.cursor < host.length) {
                        host.replace(host.cursor, host.cursor + 1, "")
                    }
                    return true
                }
                return false
            }

            VimKey.Tab -> {
                recordIfActive(key)
                if (replaying) {
                    val unit = if (host.useTabs) "\t" else " ".repeat(host.indentSize.coerceAtLeast(1))
                    host.replace(host.cursor, host.cursor, unit)
                    return true
                }
                return false
            }

            else -> return false
        }
    }

    private fun handleReplaceKey(key: VimKey): Boolean {
        when (key) {
            VimKey.Escape -> {
                replaceStack.clear()
                val steppedBack = stepCursorBackAfterInsert()
                finishInsertSession(steppedBack)
                return true
            }

            VimKey.Backspace -> {
                if (replaceStack.isNotEmpty()) {
                    val prev = replaceStack.removeAt(replaceStack.lastIndex)
                    val pos = host.cursor
                    if (pos > 0) {
                        if (prev != null) {
                            host.replace(pos - 1, pos, prev.toString(), cursorAfter = pos - 1)
                        } else {
                            host.replace(pos - 1, pos, "", cursorAfter = pos - 1)
                        }
                    }
                } else {
                    moveHorizontal(-1)
                }
                recordIfActive(key)
                return true
            }

            VimKey.Enter -> {
                if (!ensureWritable()) return true
                replaceStack.clear()
                val line = host.lineOf(host.cursor)
                val indent = host.lineText(line).takeWhile { it == ' ' || it == '\t' }
                host.replace(host.cursor, host.cursor, "\n$indent")
                recordIfActive(key)
                return true
            }

            is VimKey.CharKey -> {
                if (key.ctrl || key.alt) return true
                if (!ensureWritable()) return true
                val pos = host.cursor
                val line = host.lineOf(pos)
                val lineEnd = VimMotions.lineEndExclusive(host, line)
                if (pos < lineEnd) {
                    val oldChar = host.substring(pos, pos + 1)[0]
                    replaceStack.add(oldChar)
                    host.replace(pos, pos + 1, key.char.toString(), cursorAfter = pos + 1)
                } else {
                    replaceStack.add(null)
                    host.replace(pos, pos, key.char.toString(), cursorAfter = pos + 1)
                }
                recordIfActive(key)
                return true
            }

            else -> return true
        }
    }

    private fun deletePrevWordInInsert() {
        if (!ensureWritable()) return
        val cur = host.cursor
        if (cur <= 0) return
        val line = host.lineOf(cur)
        val start = host.lineStart(line)
        val col = (cur - start).coerceAtLeast(0)
        val lineText = host.lineText(line)
        var i = col
        if (i == 0) {
            host.replace(cur - 1, cur, "")
            return
        }
        while (i > 0 && lineText[i - 1].isWhitespace()) i--
        if (i > 0 && VimMotions.isWordChar(lineText[i - 1])) {
            while (i > 0 && VimMotions.isWordChar(lineText[i - 1])) i--
        } else {
            while (i > 0 && !lineText[i - 1].isWhitespace() && !VimMotions.isWordChar(lineText[i - 1])) i--
        }
        host.replace(start + i, cur, "")
    }

    private fun deleteToLineStartInInsert() {
        if (!ensureWritable()) return
        val cur = host.cursor
        val line = host.lineOf(cur)
        val start = host.lineStart(line)
        val firstNonBlank = VimMotions.firstNonBlankOffset(host, line)
        val target = if (cur > firstNonBlank) firstNonBlank else start
        if (target < cur) {
            host.replace(target, cur, "")
        }
    }

    private fun stepCursorBackAfterInsert(): Int {
        val cur = host.cursor.coerceIn(0, host.length)
        val line = host.lineOf(cur)
        val lineStart = host.lineStart(line)
        val target = if (cur > lineStart) cur - 1 else cur
        return VimMotions.clampNormalOffset(host, target)
    }

    private fun enterInsertMode(
        offset: Int,
        beginChangeKeys: List<VimKey>? = null,
    ) {
        if (!ensureWritable()) return
        clearPending()
        statusMessage = null
        lastError = null
        host.setCursor(offset.coerceIn(0, host.length))
        beginUndoGroup()
        if (!replaying && beginChangeKeys != null) {
            recordingChange = true
            currentChangeKeys.clear()
            currentChangeKeys.addAll(beginChangeKeys)
        }
        setMode(VimMode.Insert)
    }

    private fun enterReplaceMode(beginChangeKeys: List<VimKey>? = null) {
        if (!ensureWritable()) return
        clearPending()
        statusMessage = null
        lastError = null
        replaceStack.clear()
        beginUndoGroup()
        if (!replaying && beginChangeKeys != null) {
            recordingChange = true
            currentChangeKeys.clear()
            currentChangeKeys.addAll(beginChangeKeys)
        }
        setMode(VimMode.Replace)
    }

    private fun finishInsertSession(targetCursor: Int) {
        closeUndoGroupIfOpen()
        host.onExitInsertLikeMode()
        host.setCursor(targetCursor)
        preferredCol = null
        if (!replaying && recordingChange) {
            recordingChange = false
            currentChangeKeys.add(VimKey.Escape)
            lastChangeKeys = currentChangeKeys.toList()
            currentChangeKeys.clear()
        }
        setMode(VimMode.Normal)
    }

    private fun handleNormalKey(key: VimKey): Boolean {
        if (key == VimKey.Escape) {
            clearPending()
            statusMessage = null
            lastError = null
            host.clearSearchHighlight()
            host.onExitInsertLikeMode()
            clampAndSyncNormalCursor()
            return true
        }

        // Handle arrow / navigation keys in Normal mode
        when (key) {
            VimKey.Left, VimKey.Backspace -> {
                val count = consumeCount()
                if (pendingOperator != null) {
                    applyMotionOperator(pendingOperator!!, VimMotions.clampNormalOffset(host, host.cursor - count), inclusive = false, linewise = false)
                } else {
                    moveHorizontal(-count)
                }
                return true
            }
            VimKey.Right -> {
                val count = consumeCount()
                if (pendingOperator != null) {
                    applyMotionOperator(pendingOperator!!, (host.cursor + count).coerceAtMost(host.length), inclusive = false, linewise = false)
                } else {
                    moveHorizontal(count)
                }
                return true
            }
            VimKey.Up -> {
                val count = consumeCount()
                if (pendingOperator != null) {
                    val targetLine = (host.lineOf(host.cursor) - count).coerceAtLeast(0)
                    applyLinewiseOperator(pendingOperator!!, targetLine, host.lineOf(host.cursor))
                } else {
                    moveVertical(-count)
                }
                return true
            }
            VimKey.Down -> {
                val count = consumeCount()
                if (pendingOperator != null) {
                    val targetLine = (host.lineOf(host.cursor) + count).coerceAtMost(max(0, host.lineCount - 1))
                    applyLinewiseOperator(pendingOperator!!, host.lineOf(host.cursor), targetLine)
                } else {
                    moveVertical(count)
                }
                return true
            }
            VimKey.Home -> {
                handleZeroMotion()
                return true
            }
            VimKey.End -> {
                handleDollarMotion(consumeCount())
                return true
            }
            VimKey.PageUp -> {
                val lines = max(1, host.viewportLines() - 1)
                moveVertical(-lines * consumeCount())
                return true
            }
            VimKey.PageDown -> {
                val lines = max(1, host.viewportLines() - 1)
                moveVertical(lines * consumeCount())
                return true
            }
            VimKey.Enter -> {
                val count = consumeCount()
                val targetLine = (host.lineOf(host.cursor) + count).coerceAtMost(max(0, host.lineCount - 1))
                moveCursorNormal(VimMotions.firstNonBlankOffset(host, targetLine), resetCol = true)
                return true
            }
            VimKey.Delete -> {
                val count = consumeCount()
                deleteCharsAtCursor(count, forward = true)
                return true
            }
            VimKey.Tab, VimKey.ShiftTab -> return true
            is VimKey.CharKey -> Unit
            VimKey.Escape -> return true
        }

        val ch = key.char
        if (key.ctrl) {
            return handleNormalCtrlKey(ch)
        }
        if (key.alt) {
            return false
        }

        // Complete pending prefix requiring an arbitrary argument char
        when (pendingPrefix) {
            "r" -> {
                val count = consumeCount()
                val opKeys = listOf(VimKey.CharKey('r'), key)
                pendingPrefix = ""
                replaceChars(count, ch, opKeys)
                return true
            }
            "f", "F", "t", "T" -> {
                val prefix = pendingPrefix
                pendingPrefix = ""
                val forward = prefix == "f" || prefix == "t"
                val till = prefix == "t" || prefix == "T"
                val count = if (pendingOperator != null) (operatorCount ?: 1) * consumeCount() else consumeCount()
                lastFind = FindState(ch, forward, till)
                val target = VimMotions.findCharOnLine(host, host.cursor, ch, forward, till, count)
                if (target != null) {
                    if (pendingOperator != null) {
                        applyMotionOperator(pendingOperator!!, target, inclusive = true, linewise = false)
                    } else {
                        moveCursorNormal(target, resetCol = true)
                    }
                } else {
                    clearPending()
                }
                return true
            }
            "m" -> {
                pendingPrefix = ""
                if (ch in 'a'..'z' || ch in 'A'..'Z') {
                    marks[ch] = host.cursor
                    statusMessage = "Mark '$ch' set"
                }
                clearPending()
                return true
            }
            "'", "`" -> {
                val linewiseJump = pendingPrefix == "'"
                pendingPrefix = ""
                jumpToMark(ch, linewiseJump)
                return true
            }
            "\"" -> {
                pendingPrefix = ""
                selectedRegister = ch
                explicitRegister = true
                return true
            }
            "q" -> {
                pendingPrefix = ""
                if (ch in 'a'..'z') {
                    recordingMacroReg = ch
                    currentMacroKeys.clear()
                    statusMessage = "recording @$ch"
                }
                clearPending()
                return true
            }
            "@" -> {
                val count = consumeCount()
                pendingPrefix = ""
                val reg = if (ch == '@') lastMacroReg else ch
                if (reg != null) {
                    playMacro(reg, count)
                }
                clearPending()
                return true
            }
            "op_i", "op_a" -> {
                val around = pendingPrefix == "op_a"
                val op = pendingOperator
                pendingPrefix = ""
                if (op != null) {
                    val resolved = VimMotions.resolveTextObject(host, host.cursor, ch, around)
                    if (resolved != null) {
                        val [range, linewise] = resolved
                        val changeKeys = if (op == Operator.Change) {
                            listOf(
                                VimKey.CharKey('c'),
                                VimKey.CharKey(if (around) 'a' else 'i'),
                                VimKey.CharKey(ch),
                            )
                        } else null
                        if (!replaying && op != Operator.Yank && op != Operator.Change) {
                            lastChangeKeys = operatorPrefixKeys(op) +
                                VimKey.CharKey(if (around) 'a' else 'i') +
                                VimKey.CharKey(ch)
                        }
                        applyRangeOperator(
                            op,
                            range.first,
                            range.last + 1,
                            linewise = linewise,
                            changeEntryKeys = changeKeys,
                        )
                    }
                }
                clearPending()
                return true
            }
            "g" -> {
                pendingPrefix = ""
                return handleNormalGPrefix(ch)
            }
            "z" -> {
                pendingPrefix = ""
                return handleNormalZPrefix(ch)
            }
        }

        // Accumulate numeric count (0 starts line motion if no count started yet)
        if (ch in '1'..'9' || (ch == '0' && countText.isNotEmpty())) {
            countText += ch
            return true
        }

        // If an operator is pending, handle doubled operators and motions/text objects
        if (pendingOperator != null) {
            return handlePendingOperatorChar(ch)
        }

        statusMessage = null
        lastError = null

        return when (ch) {
            // Movement
            'h' -> { moveHorizontal(-consumeCount()); true }
            'l', ' ' -> { moveHorizontal(consumeCount()); true }
            'j' -> { moveVertical(consumeCount()); true }
            'k' -> { moveVertical(-consumeCount()); true }
            '0' -> { handleZeroMotion(); true }
            '^', '_' -> {
                val count = consumeCount()
                val line = (host.lineOf(host.cursor) + (if (ch == '_') count - 1 else 0))
                    .coerceIn(0, max(0, host.lineCount - 1))
                moveCursorNormal(VimMotions.firstNonBlankOffset(host, line), resetCol = true)
                true
            }
            '$' -> { handleDollarMotion(consumeCount()); true }
            'w' -> { moveRepeated(consumeCount()) { VimMotions.wordForward(host, it, bigWord = false) }; true }
            'W' -> { moveRepeated(consumeCount()) { VimMotions.wordForward(host, it, bigWord = true) }; true }
            'b' -> { moveRepeated(consumeCount()) { VimMotions.wordBackward(host, it, bigWord = false) }; true }
            'B' -> { moveRepeated(consumeCount()) { VimMotions.wordBackward(host, it, bigWord = true) }; true }
            'e' -> { moveRepeated(consumeCount()) { VimMotions.wordEnd(host, it, bigWord = false) }; true }
            'E' -> { moveRepeated(consumeCount()) { VimMotions.wordEnd(host, it, bigWord = true) }; true }
            '{' -> { moveRepeated(consumeCount()) { VimMotions.paragraphMove(host, it, forward = false) }; true }
            '}' -> { moveRepeated(consumeCount()) { VimMotions.paragraphMove(host, it, forward = true) }; true }
            '%' -> {
                val target = VimMotions.matchingBracket(host, host.cursor)
                if (target != null) {
                    recordJump()
                    moveCursorNormal(target, resetCol = true)
                }
                clearPending()
                true
            }
            '|' -> {
                val col = (consumeCount() - 1).coerceAtLeast(0)
                val line = host.lineOf(host.cursor)
                val lineLen = host.lineText(line).length
                val targetCol = if (lineLen == 0) 0 else col.coerceAtMost(lineLen - 1)
                moveCursorNormal(host.lineStart(line) + targetCol, resetCol = true)
                true
            }
            'G' -> {
                recordJump()
                val rawCount = countText.toIntOrNull()
                clearPending()
                val targetLine = if (rawCount == null) {
                    max(0, host.lineCount - 1)
                } else {
                    (rawCount - 1).coerceIn(0, max(0, host.lineCount - 1))
                }
                moveCursorNormal(VimMotions.firstNonBlankOffset(host, targetLine), resetCol = true)
                true
            }
            'H' -> {
                val count = consumeCount()
                val line = (host.firstVisibleLine() + count - 1).coerceIn(0, max(0, host.lineCount - 1))
                moveCursorNormal(VimMotions.firstNonBlankOffset(host, line), resetCol = true)
                true
            }
            'M' -> {
                val first = host.firstVisibleLine()
                val vp = max(1, host.viewportLines())
                val line = (first + vp / 2).coerceIn(0, max(0, host.lineCount - 1))
                moveCursorNormal(VimMotions.firstNonBlankOffset(host, line), resetCol = true)
                true
            }
            'L' -> {
                val count = consumeCount()
                val first = host.firstVisibleLine()
                val vp = max(1, host.viewportLines())
                val line = (first + vp - count).coerceIn(0, max(0, host.lineCount - 1))
                moveCursorNormal(VimMotions.firstNonBlankOffset(host, line), resetCol = true)
                true
            }
            ';' -> {
                val f = lastFind
                if (f != null) {
                    val target = VimMotions.findCharOnLine(host, host.cursor, f.char, f.forward, f.till, consumeCount())
                    if (target != null) moveCursorNormal(target, resetCol = true)
                }
                true
            }
            ',' -> {
                val f = lastFind
                if (f != null) {
                    val target = VimMotions.findCharOnLine(host, host.cursor, f.char, !f.forward, f.till, consumeCount())
                    if (target != null) moveCursorNormal(target, resetCol = true)
                }
                true
            }

            // Prefixes
            'g', 'z', 'm', '\'', '`', 'r', 'f', 'F', 't', 'T', '"', '@' -> {
                pendingPrefix = ch.toString()
                true
            }
            'q' -> {
                val active = recordingMacroReg
                if (active != null) {
                    macros[active] = currentMacroKeys.toList()
                    recordingMacroReg = null
                    currentMacroKeys.clear()
                    statusMessage = "Recorded @$active"
                } else {
                    pendingPrefix = "q"
                }
                true
            }

            // Operators
            'd' -> { startOperator(Operator.Delete); true }
            'c' -> { startOperator(Operator.Change); true }
            'y' -> { startOperator(Operator.Yank); true }
            '>' -> { startOperator(Operator.Indent); true }
            '<' -> { startOperator(Operator.Unindent); true }

            // Single-key operators / edits
            'x' -> {
                val count = consumeCount()
                if (!replaying) lastChangeKeys = countKeys(count) + VimKey.CharKey('x')
                deleteCharsAtCursor(count, forward = true)
                true
            }
            'X' -> {
                val count = consumeCount()
                if (!replaying) lastChangeKeys = countKeys(count) + VimKey.CharKey('X')
                deleteCharsAtCursor(count, forward = false)
                true
            }
            'D' -> {
                val count = consumeCount()
                if (!replaying) lastChangeKeys = countKeys(count) + VimKey.CharKey('D')
                val curLine = host.lineOf(host.cursor)
                val endLine = (curLine + count - 1).coerceAtMost(max(0, host.lineCount - 1))
                val end = VimMotions.lineEndExclusive(host, endLine)
                applyRangeOperator(Operator.Delete, host.cursor, end, linewise = false, recordKeys = false)
                true
            }
            'C' -> {
                val count = consumeCount()
                val curLine = host.lineOf(host.cursor)
                val endLine = (curLine + count - 1).coerceAtMost(max(0, host.lineCount - 1))
                val end = VimMotions.lineEndExclusive(host, endLine)
                applyRangeOperator(
                    Operator.Change,
                    host.cursor,
                    end,
                    linewise = false,
                    recordKeys = false,
                    changeEntryKeys = countKeys(count) + VimKey.CharKey('C'),
                )
                true
            }
            'Y' -> {
                val count = consumeCount()
                val curLine = host.lineOf(host.cursor)
                val endLine = (curLine + count - 1).coerceAtMost(max(0, host.lineCount - 1))
                applyLinewiseOperator(Operator.Yank, curLine, endLine)
                true
            }
            's' -> {
                val count = consumeCount()
                val line = host.lineOf(host.cursor)
                val lineEnd = VimMotions.lineEndExclusive(host, line)
                val end = min(lineEnd, host.cursor + count)
                applyRangeOperator(
                    Operator.Change,
                    host.cursor,
                    end,
                    linewise = false,
                    recordKeys = false,
                    changeEntryKeys = countKeys(count) + VimKey.CharKey('s'),
                )
                true
            }
            'S' -> {
                val count = consumeCount()
                val curLine = host.lineOf(host.cursor)
                val endLine = (curLine + count - 1).coerceAtMost(max(0, host.lineCount - 1))
                applyLinewiseOperator(
                    Operator.Change,
                    curLine,
                    endLine,
                    changeEntryKeys = countKeys(count) + VimKey.CharKey('S'),
                )
                true
            }
            '~' -> {
                val count = consumeCount()
                if (!replaying) lastChangeKeys = countKeys(count) + VimKey.CharKey('~')
                toggleCaseChars(count)
                true
            }
            'J' -> {
                val count = consumeCount()
                if (!replaying) lastChangeKeys = countKeys(count) + VimKey.CharKey('J')
                joinLines(count, insertSpace = true)
                true
            }
            'p' -> {
                val count = consumeCount()
                if (!replaying) lastChangeKeys = countKeys(count) + VimKey.CharKey('p')
                paste(after = true, count = count)
                true
            }
            'P' -> {
                val count = consumeCount()
                if (!replaying) lastChangeKeys = countKeys(count) + VimKey.CharKey('P')
                paste(after = false, count = count)
                true
            }

            // Insert mode entries
            'i' -> {
                val count = consumeCount()
                enterInsertMode(host.cursor, countKeys(count) + VimKey.CharKey('i'))
                true
            }
            'I' -> {
                val count = consumeCount()
                val line = host.lineOf(host.cursor)
                enterInsertMode(VimMotions.firstNonBlankOffset(host, line), countKeys(count) + VimKey.CharKey('I'))
                true
            }
            'a' -> {
                val count = consumeCount()
                val line = host.lineOf(host.cursor)
                val lineEnd = VimMotions.lineEndExclusive(host, line)
                val target = if (host.cursor < lineEnd) host.cursor + 1 else host.cursor
                enterInsertMode(target, countKeys(count) + VimKey.CharKey('a'))
                true
            }
            'A' -> {
                val count = consumeCount()
                val line = host.lineOf(host.cursor)
                enterInsertMode(VimMotions.lineEndExclusive(host, line), countKeys(count) + VimKey.CharKey('A'))
                true
            }
            'o' -> {
                if (!ensureWritable()) return true
                val count = consumeCount()
                val line = host.lineOf(host.cursor)
                val lineText = host.lineText(line)
                val indent = lineText.takeWhile { it == ' ' || it == '\t' }
                val insertAt = VimMotions.lineEndExclusive(host, line)
                beginUndoGroup()
                host.replace(insertAt, insertAt, "\n$indent", cursorAfter = insertAt + 1 + indent.length)
                if (!replaying) {
                    recordingChange = true
                    currentChangeKeys.clear()
                    currentChangeKeys.addAll(countKeys(count))
                    currentChangeKeys.add(VimKey.CharKey('o'))
                }
                clearPending()
                setMode(VimMode.Insert)
                true
            }
            'O' -> {
                if (!ensureWritable()) return true
                val count = consumeCount()
                val line = host.lineOf(host.cursor)
                val lineText = host.lineText(line)
                val indent = lineText.takeWhile { it == ' ' || it == '\t' }
                val insertAt = host.lineStart(line)
                beginUndoGroup()
                host.replace(insertAt, insertAt, "$indent\n", cursorAfter = insertAt + indent.length)
                if (!replaying) {
                    recordingChange = true
                    currentChangeKeys.clear()
                    currentChangeKeys.addAll(countKeys(count))
                    currentChangeKeys.add(VimKey.CharKey('O'))
                }
                clearPending()
                setMode(VimMode.Insert)
                true
            }
            'R' -> {
                enterReplaceMode(listOf(VimKey.CharKey('R')))
                true
            }

            // Visual mode entries
            'v' -> {
                clearPending()
                visualAnchor = VimMotions.clampNormalOffset(host, host.cursor)
                visualCursor = visualAnchor
                setMode(VimMode.Visual)
                syncVisualSelection()
                true
            }
            'V' -> {
                clearPending()
                visualAnchor = VimMotions.clampNormalOffset(host, host.cursor)
                visualCursor = visualAnchor
                setMode(VimMode.VisualLine)
                syncVisualSelection()
                true
            }

            // Undo / redo / repeat
            'u' -> {
                val count = consumeCount()
                var any = false
                repeat(count) {
                    if (host.undo()) any = true
                }
                if (any) clampAndSyncNormalCursor()
                else statusMessage = "Already at oldest change"
                true
            }
            '.' -> {
                replayLastChange()
                true
            }

            // Command line & search
            ':' -> {
                clearPending()
                commandBuffer = ""
                commandHistoryIndex = -1
                setMode(VimMode.Command)
                true
            }
            '/' -> {
                clearPending()
                commandBuffer = ""
                searchOriginCursor = host.cursor
                searchOriginAnchor = host.anchor
                searchHistoryIndex = -1
                setMode(VimMode.SearchForward)
                true
            }
            '?' -> {
                clearPending()
                commandBuffer = ""
                searchOriginCursor = host.cursor
                searchOriginAnchor = host.anchor
                searchHistoryIndex = -1
                setMode(VimMode.SearchBackward)
                true
            }
            'n' -> {
                repeat(consumeCount()) { executeSearchNext(forward = searchForward) }
                true
            }
            'N' -> {
                repeat(consumeCount()) { executeSearchNext(forward = !searchForward) }
                true
            }
            '*' -> {
                searchWordUnderCursor(forward = true)
                true
            }
            '#' -> {
                searchWordUnderCursor(forward = false)
                true
            }

            else -> {
                clearPending()
                true
            }
        }
    }

    private fun handleNormalCtrlKey(ch: Char): Boolean {
        val count = consumeCount()
        return when (ch) {
            'r' -> {
                var any = false
                repeat(count) {
                    if (host.redo()) any = true
                }
                if (any) clampAndSyncNormalCursor()
                else statusMessage = "Already at newest change"
                true
            }
            'd' -> {
                val half = max(1, host.viewportLines() / 2) * count
                host.scrollLines(half)
                moveVertical(half)
                true
            }
            'u' -> {
                val half = max(1, host.viewportLines() / 2) * count
                host.scrollLines(-half)
                moveVertical(-half)
                true
            }
            'f' -> {
                val page = max(1, host.viewportLines() - 1) * count
                host.scrollLines(page)
                moveVertical(page)
                true
            }
            'b' -> {
                val page = max(1, host.viewportLines() - 1) * count
                host.scrollLines(-page)
                moveVertical(-page)
                true
            }
            'e' -> {
                host.scrollLines(count)
                true
            }
            'y' -> {
                host.scrollLines(-count)
                true
            }
            'g' -> {
                val line = host.lineOf(host.cursor) + 1
                val total = max(1, host.lineCount)
                val pct = (line * 100) / total
                statusMessage = "line $line of $total --$pct%--"
                true
            }
            'a' -> {
                adjustNumberAtCursor(count)
                true
            }
            'x' -> {
                adjustNumberAtCursor(-count)
                true
            }
            else -> true
        }
    }

    private fun handleNormalGPrefix(ch: Char): Boolean {
        val op = pendingOperator
        return when (ch) {
            'g' -> {
                recordJump()
                val rawCount = operatorCount ?: countText.toIntOrNull()
                val targetLine = if (rawCount == null) 0 else (rawCount - 1).coerceIn(0, max(0, host.lineCount - 1))
                if (op != null) {
                    applyLinewiseOperator(op, host.lineOf(host.cursor), targetLine)
                } else {
                    clearPending()
                    moveCursorNormal(VimMotions.firstNonBlankOffset(host, targetLine), resetCol = true)
                }
                true
            }
            'e' -> {
                val target = repeatedOffset(consumeCount()) { VimMotions.wordEndBackward(host, it, bigWord = false) }
                if (op != null) applyMotionOperator(op, target, inclusive = true, linewise = false)
                else moveCursorNormal(target, resetCol = true)
                true
            }
            'E' -> {
                val target = repeatedOffset(consumeCount()) { VimMotions.wordEndBackward(host, it, bigWord = true) }
                if (op != null) applyMotionOperator(op, target, inclusive = true, linewise = false)
                else moveCursorNormal(target, resetCol = true)
                true
            }
            'v' -> {
                val prev = lastVisual
                if (prev != null) {
                    visualAnchor = prev.anchor.coerceIn(0, max(0, host.length - 1))
                    visualCursor = prev.cursor.coerceIn(0, max(0, host.length - 1))
                    setMode(if (prev.linewise) VimMode.VisualLine else VimMode.Visual)
                    syncVisualSelection()
                }
                clearPending()
                true
            }
            'J' -> {
                val count = consumeCount()
                if (!replaying) lastChangeKeys = countKeys(count) + listOf(VimKey.CharKey('g'), VimKey.CharKey('J'))
                joinLines(count, insertSpace = false)
                true
            }
            'c' -> {
                if (op == Operator.Comment) {
                    val curLine = host.lineOf(host.cursor)
                    val endLine = (curLine + consumeCount() - 1).coerceAtMost(max(0, host.lineCount - 1))
                    applyLinewiseOperator(Operator.Comment, curLine, endLine)
                } else {
                    startOperator(Operator.Comment)
                }
                true
            }
            '~' -> {
                startOperator(Operator.ToggleCase)
                true
            }
            'u' -> {
                startOperator(Operator.Lowercase)
                true
            }
            'U' -> {
                startOperator(Operator.Uppercase)
                true
            }
            else -> {
                clearPending()
                true
            }
        }
    }

    private fun handleNormalZPrefix(ch: Char): Boolean {
        val line = host.lineOf(host.cursor)
        when (ch) {
            'z' -> host.alignLineInViewport(line, VimScrollAlignment.Center)
            't' -> host.alignLineInViewport(line, VimScrollAlignment.Top)
            'b' -> host.alignLineInViewport(line, VimScrollAlignment.Bottom)
        }
        clearPending()
        return true
    }

    private fun startOperator(op: Operator) {
        operatorCount = countText.toIntOrNull()
        countText = ""
        pendingOperator = op
    }

    private fun handlePendingOperatorChar(ch: Char): Boolean {
        val op = pendingOperator ?: return false
        val count = (operatorCount ?: 1) * (countText.toIntOrNull() ?: 1)
        val curLine = host.lineOf(host.cursor)

        // Doubled linewise operators: dd, cc, yy, >>, <<, gcc, g~~, guu, gUU
        val isDoubled = (op == Operator.Delete && ch == 'd') ||
                (op == Operator.Change && ch == 'c') ||
                (op == Operator.Yank && ch == 'y') ||
                (op == Operator.Indent && ch == '>') ||
                (op == Operator.Unindent && ch == '<') ||
                (op == Operator.Comment && ch == 'c') ||
                (op == Operator.ToggleCase && ch == '~') ||
                (op == Operator.Lowercase && ch == 'u') ||
                (op == Operator.Uppercase && ch == 'U')

        if (isDoubled) {
            val endLine = (curLine + count - 1).coerceAtMost(max(0, host.lineCount - 1))
            val changeKeys = if (op == Operator.Change) countKeys(count) + listOf(VimKey.CharKey('c'), VimKey.CharKey('c')) else null
            if (!replaying && op != Operator.Yank && op != Operator.Change) {
                lastChangeKeys = countKeys(count) + operatorPrefixKeys(op) + VimKey.CharKey(ch)
            }
            applyLinewiseOperator(op, curLine, endLine, changeEntryKeys = changeKeys)
            return true
        }

        return when (ch) {
            'i' -> { pendingPrefix = "op_i"; true }
            'a' -> { pendingPrefix = "op_a"; true }
            'g', 'f', 'F', 't', 'T', '\'', '`' -> { pendingPrefix = ch.toString(); true }
            'w' -> {
                val target = if (op == Operator.Change) {
                    repeatedOffset(count) { VimMotions.wordForwardForChange(host, it, bigWord = false) }
                } else {
                    repeatedOffset(count) { VimMotions.wordForward(host, it, bigWord = false) }
                }
                val start = host.cursor
                val end = if (op == Operator.Change) target else if (target <= start) VimMotions.lineEndExclusive(host, curLine) else target
                recordMotionOpKeys(op, count, ch)
                applyRangeOperator(
                    op,
                    start,
                    end,
                    linewise = false,
                    recordKeys = false,
                    changeEntryKeys = if (op == Operator.Change) countKeys(count) + listOf(VimKey.CharKey('c'), VimKey.CharKey('w')) else null,
                )
                true
            }
            'W' -> {
                val target = if (op == Operator.Change) {
                    repeatedOffset(count) { VimMotions.wordForwardForChange(host, it, bigWord = true) }
                } else {
                    repeatedOffset(count) { VimMotions.wordForward(host, it, bigWord = true) }
                }
                val start = host.cursor
                val end = if (op == Operator.Change) target else if (target <= start) VimMotions.lineEndExclusive(host, curLine) else target
                recordMotionOpKeys(op, count, ch)
                applyRangeOperator(
                    op,
                    start,
                    end,
                    linewise = false,
                    recordKeys = false,
                    changeEntryKeys = if (op == Operator.Change) countKeys(count) + listOf(VimKey.CharKey('c'), VimKey.CharKey('W')) else null,
                )
                true
            }
            'e' -> {
                val target = repeatedOffset(count) { VimMotions.wordEnd(host, it, bigWord = false) }
                recordMotionOpKeys(op, count, ch)
                applyMotionOperator(
                    op,
                    target,
                    inclusive = true,
                    linewise = false,
                    changeEntryKeys = if (op == Operator.Change) countKeys(count) + listOf(VimKey.CharKey('c'), VimKey.CharKey('e')) else null,
                )
                true
            }
            'E' -> {
                val target = repeatedOffset(count) { VimMotions.wordEnd(host, it, bigWord = true) }
                recordMotionOpKeys(op, count, ch)
                applyMotionOperator(
                    op,
                    target,
                    inclusive = true,
                    linewise = false,
                    changeEntryKeys = if (op == Operator.Change) countKeys(count) + listOf(VimKey.CharKey('c'), VimKey.CharKey('E')) else null,
                )
                true
            }
            'b' -> {
                val target = repeatedOffset(count) { VimMotions.wordBackward(host, it, bigWord = false) }
                recordMotionOpKeys(op, count, ch)
                applyMotionOperator(op, target, inclusive = false, linewise = false)
                true
            }
            'B' -> {
                val target = repeatedOffset(count) { VimMotions.wordBackward(host, it, bigWord = true) }
                recordMotionOpKeys(op, count, ch)
                applyMotionOperator(op, target, inclusive = false, linewise = false)
                true
            }
            'h' -> {
                val target = VimMotions.clampNormalOffset(host, host.cursor - count)
                applyMotionOperator(op, target, inclusive = false, linewise = false)
                true
            }
            'l' -> {
                val lineEnd = VimMotions.lineEndExclusive(host, curLine)
                val target = min(lineEnd, host.cursor + count)
                applyRangeOperator(op, host.cursor, target, linewise = false)
                true
            }
            'j' -> {
                val endLine = (curLine + count).coerceAtMost(max(0, host.lineCount - 1))
                recordMotionOpKeys(op, count, ch)
                applyLinewiseOperator(op, curLine, endLine)
                true
            }
            'k' -> {
                val startLine = (curLine - count).coerceAtLeast(0)
                recordMotionOpKeys(op, count, ch)
                applyLinewiseOperator(op, startLine, curLine)
                true
            }
            '0' -> {
                applyRangeOperator(op, host.lineStart(curLine), host.cursor, linewise = false)
                true
            }
            '^', '_' -> {
                applyRangeOperator(op, VimMotions.firstNonBlankOffset(host, curLine), host.cursor, linewise = false)
                true
            }
            '$' -> {
                val endLine = (curLine + count - 1).coerceAtMost(max(0, host.lineCount - 1))
                val end = VimMotions.lineEndExclusive(host, endLine)
                recordMotionOpKeys(op, count, ch)
                applyRangeOperator(op, host.cursor, end, linewise = false)
                true
            }
            'G' -> {
                val explicitCount = countText.toIntOrNull()
                val targetLine = if (explicitCount == null) max(0, host.lineCount - 1) else (explicitCount - 1).coerceIn(0, max(0, host.lineCount - 1))
                applyLinewiseOperator(op, curLine, targetLine)
                true
            }
            '{' -> {
                val target = repeatedOffset(count) { VimMotions.paragraphMove(host, it, forward = false) }
                applyLinewiseOperator(op, host.lineOf(target), curLine)
                true
            }
            '}' -> {
                val target = repeatedOffset(count) { VimMotions.paragraphMove(host, it, forward = true) }
                applyLinewiseOperator(op, curLine, host.lineOf(target))
                true
            }
            '%' -> {
                val target = VimMotions.matchingBracket(host, host.cursor)
                if (target != null) {
                    applyMotionOperator(op, target, inclusive = true, linewise = false)
                } else {
                    clearPending()
                }
                true
            }
            else -> {
                clearPending()
                true
            }
        }
    }

    private fun operatorPrefixKeys(op: Operator): List<VimKey> = when (op) {
        Operator.Delete -> listOf(VimKey.CharKey('d'))
        Operator.Change -> listOf(VimKey.CharKey('c'))
        Operator.Yank -> listOf(VimKey.CharKey('y'))
        Operator.Indent -> listOf(VimKey.CharKey('>'))
        Operator.Unindent -> listOf(VimKey.CharKey('<'))
        Operator.Comment -> listOf(VimKey.CharKey('g'), VimKey.CharKey('c'))
        Operator.ToggleCase -> listOf(VimKey.CharKey('g'), VimKey.CharKey('~'))
        Operator.Lowercase -> listOf(VimKey.CharKey('g'), VimKey.CharKey('u'))
        Operator.Uppercase -> listOf(VimKey.CharKey('g'), VimKey.CharKey('U'))
    }

    private fun recordMotionOpKeys(op: Operator, count: Int, motion: Char) {
        if (replaying || op == Operator.Yank || op == Operator.Change) return
        lastChangeKeys = operatorPrefixKeys(op) + countKeys(count) + VimKey.CharKey(motion)
    }

    private fun handleVisualKey(key: VimKey): Boolean {
        val isLinewise = mode == VimMode.VisualLine

        if (key == VimKey.Escape) {
            exitVisualMode(saveLast = true)
            return true
        }

        if (key is VimKey.CharKey && key.ctrl) {
            return when (key.char) {
                'd' -> {
                    val half = max(1, host.viewportLines() / 2) * consumeCount()
                    host.scrollLines(half)
                    moveVisualVertical(half)
                    true
                }
                'u' -> {
                    val half = max(1, host.viewportLines() / 2) * consumeCount()
                    host.scrollLines(-half)
                    moveVisualVertical(-half)
                    true
                }
                else -> true
            }
        }

        when (key) {
            VimKey.Left -> { moveVisualHorizontal(-consumeCount()); return true }
            VimKey.Right -> { moveVisualHorizontal(consumeCount()); return true }
            VimKey.Up -> { moveVisualVertical(-consumeCount()); return true }
            VimKey.Down -> { moveVisualVertical(consumeCount()); return true }
            VimKey.Home -> { moveVisualToOffset(host.lineStart(host.lineOf(visualCursor))); return true }
            VimKey.End -> {
                val line = host.lineOf(visualCursor)
                moveVisualToOffset(VimMotions.clampNormalOffset(host, VimMotions.lineEndExclusive(host, line)))
                return true
            }
            VimKey.Enter -> {
                val targetLine = (host.lineOf(visualCursor) + consumeCount()).coerceAtMost(max(0, host.lineCount - 1))
                moveVisualToOffset(VimMotions.firstNonBlankOffset(host, targetLine))
                return true
            }
            VimKey.Backspace, VimKey.Delete -> {
                applyVisualOperator(Operator.Delete)
                return true
            }
            VimKey.PageUp -> { moveVisualVertical(-max(1, host.viewportLines() - 1) * consumeCount()); return true }
            VimKey.PageDown -> { moveVisualVertical(max(1, host.viewportLines() - 1) * consumeCount()); return true }
            VimKey.Tab, VimKey.ShiftTab -> return true
            is VimKey.CharKey -> Unit
            VimKey.Escape -> return true
        }

        val ch = key.char

        // Handle pending text-object or find prefixes in Visual mode
        when (pendingPrefix) {
            "i", "a" -> {
                val around = pendingPrefix == "a"
                pendingPrefix = ""
                val resolved = VimMotions.resolveTextObject(host, visualCursor, ch, around)
                if (resolved != null) {
                    val [range, objLinewise] = resolved
                    if (objLinewise) setMode(VimMode.VisualLine)
                    visualAnchor = range.first
                    visualCursor = max(range.first, range.last)
                    syncVisualSelection()
                }
                clearPending()
                return true
            }
            "f", "F", "t", "T" -> {
                val prefix = pendingPrefix
                pendingPrefix = ""
                val forward = prefix == "f" || prefix == "t"
                val till = prefix == "t" || prefix == "T"
                val target = VimMotions.findCharOnLine(host, visualCursor, ch, forward, till, consumeCount())
                if (target != null) {
                    lastFind = FindState(ch, forward, till)
                    moveVisualToOffset(target)
                }
                return true
            }
            "g" -> {
                pendingPrefix = ""
                return when (ch) {
                    'g' -> {
                        val rawCount = countText.toIntOrNull()
                        clearPending()
                        val targetLine = if (rawCount == null) 0 else (rawCount - 1).coerceIn(0, max(0, host.lineCount - 1))
                        moveVisualToOffset(VimMotions.firstNonBlankOffset(host, targetLine))
                        true
                    }
                    'c' -> { applyVisualOperator(Operator.Comment); true }
                    'J' -> {
                        val [sLine, eLine] = visualLineRange()
                        exitVisualMode(saveLast = true)
                        joinLines(max(1, eLine - sLine + 1), insertSpace = false, startLineOverride = sLine)
                        true
                    }
                    else -> { clearPending(); true }
                }
            }
        }

        if (ch in '1'..'9' || (ch == '0' && countText.isNotEmpty())) {
            countText += ch
            return true
        }

        return when (ch) {
            'v' -> {
                if (isLinewise) {
                    setMode(VimMode.Visual)
                    syncVisualSelection()
                } else {
                    exitVisualMode(saveLast = true)
                }
                true
            }
            'V' -> {
                if (!isLinewise) {
                    setMode(VimMode.VisualLine)
                    syncVisualSelection()
                } else {
                    exitVisualMode(saveLast = true)
                }
                true
            }
            'o' -> {
                val tmp = visualAnchor
                visualAnchor = visualCursor
                visualCursor = tmp
                syncVisualSelection()
                true
            }
            'h' -> { moveVisualHorizontal(-consumeCount()); true }
            'l', ' ' -> { moveVisualHorizontal(consumeCount()); true }
            'j' -> { moveVisualVertical(consumeCount()); true }
            'k' -> { moveVisualVertical(-consumeCount()); true }
            '0' -> { moveVisualToOffset(host.lineStart(host.lineOf(visualCursor))); true }
            '^', '_' -> { moveVisualToOffset(VimMotions.firstNonBlankOffset(host, host.lineOf(visualCursor))); true }
            '$' -> {
                val line = host.lineOf(visualCursor)
                moveVisualToOffset(VimMotions.clampNormalOffset(host, VimMotions.lineEndExclusive(host, line)))
                true
            }
            'w' -> { moveVisualRepeated(consumeCount()) { VimMotions.wordForward(host, it, bigWord = false) }; true }
            'W' -> { moveVisualRepeated(consumeCount()) { VimMotions.wordForward(host, it, bigWord = true) }; true }
            'b' -> { moveVisualRepeated(consumeCount()) { VimMotions.wordBackward(host, it, bigWord = false) }; true }
            'B' -> { moveVisualRepeated(consumeCount()) { VimMotions.wordBackward(host, it, bigWord = true) }; true }
            'e' -> { moveVisualRepeated(consumeCount()) { VimMotions.wordEnd(host, it, bigWord = false) }; true }
            'E' -> { moveVisualRepeated(consumeCount()) { VimMotions.wordEnd(host, it, bigWord = true) }; true }
            '{' -> { moveVisualRepeated(consumeCount()) { VimMotions.paragraphMove(host, it, forward = false) }; true }
            '}' -> { moveVisualRepeated(consumeCount()) { VimMotions.paragraphMove(host, it, forward = true) }; true }
            '%' -> {
                val target = VimMotions.matchingBracket(host, visualCursor)
                if (target != null) moveVisualToOffset(target)
                clearPending()
                true
            }
            'G' -> {
                val rawCount = countText.toIntOrNull()
                clearPending()
                val targetLine = if (rawCount == null) max(0, host.lineCount - 1) else (rawCount - 1).coerceIn(0, max(0, host.lineCount - 1))
                moveVisualToOffset(VimMotions.firstNonBlankOffset(host, targetLine))
                true
            }
            'i', 'a', 'g', 'f', 'F', 't', 'T' -> {
                pendingPrefix = ch.toString()
                true
            }
            'd', 'x', 'X' -> { applyVisualOperator(Operator.Delete); true }
            'c', 's', 'S' -> { applyVisualOperator(Operator.Change); true }
            'y', 'Y' -> { applyVisualOperator(Operator.Yank); true }
            '>' -> { applyVisualOperator(Operator.Indent); true }
            '<' -> { applyVisualOperator(Operator.Unindent); true }
            '~' -> { applyVisualOperator(Operator.ToggleCase); true }
            'u' -> { applyVisualOperator(Operator.Lowercase); true }
            'U' -> { applyVisualOperator(Operator.Uppercase); true }
            'J' -> {
                val [sLine, eLine] = visualLineRange()
                exitVisualMode(saveLast = true)
                joinLines(max(1, eLine - sLine + 1), insertSpace = true, startLineOverride = sLine)
                true
            }
            'p', 'P' -> {
                if (!ensureWritable()) return true
                val [start, end, linewise] = visualRange()
                val reg = readRegister(selectedRegister)
                saveLastVisual()
                exitVisualMode(saveLast = false)
                if (reg != null) {
                    val replaced = host.substring(start, end)
                    writeRegister(selectedRegister, RegisterEntry(replaced, linewise))
                    val replacement = if (reg.linewise && !reg.text.endsWith('\n')) reg.text + "\n" else reg.text
                    beginUndoGroup()
                    host.replace(start, end, replacement, cursorAfter = start)
                    closeUndoGroupIfOpen()
                    clampAndSyncNormalCursor()
                }
                true
            }
            else -> true
        }
    }

    private fun visualRange(): Triple<Int, Int, Boolean> {
        val len = host.length
        if (len == 0) return Triple(0, 0, mode == VimMode.VisualLine)
        return if (mode == VimMode.VisualLine) {
            val [sLine, eLine] = visualLineRange()
            val start = host.lineStart(sLine)
            val end = VimMotions.lineEndWithNewline(host, eLine)
            Triple(start, end, true)
        } else {
            val lo = min(visualAnchor, visualCursor).coerceIn(0, len)
            val hi = (max(visualAnchor, visualCursor) + 1).coerceIn(lo, len)
            Triple(lo, hi, false)
        }
    }

    private fun visualLineRange(): Pair<Int, Int> {
        val a = host.lineOf(visualAnchor.coerceIn(0, host.length))
        val b = host.lineOf(visualCursor.coerceIn(0, host.length))
        return min(a, b) to max(a, b)
    }

    private fun syncVisualSelection() {
        val [lo, hi, _] = visualRange()
        if (visualAnchor <= visualCursor) {
            host.setSelection(lo, hi)
        } else {
            host.setSelection(hi, lo)
        }
        host.setVisualCaretOffset(VimMotions.clampNormalOffset(host, visualCursor))
    }

    private fun saveLastVisual() {
        lastVisual = VisualSelection(visualAnchor, visualCursor, mode == VimMode.VisualLine)
    }

    private fun exitVisualMode(saveLast: Boolean) {
        if (saveLast) saveLastVisual()
        clearPending()
        val target = VimMotions.clampNormalOffset(host, visualCursor)
        setMode(VimMode.Normal)
        host.setCursor(target)
    }

    private fun applyVisualOperator(op: Operator) {
        val [start, end, linewise] = visualRange()
        val [sLine, eLine] = visualLineRange()
        saveLastVisual()
        if (op == Operator.Yank) {
            applyRangeOperator(op, start, end, linewise = linewise, recordKeys = false)
            exitVisualMode(saveLast = false)
            host.setCursor(VimMotions.clampNormalOffset(host, start))
            return
        }
        val wasLinewise = mode == VimMode.VisualLine
        setMode(VimMode.Normal)
        applyRangeOperator(op, start, end, linewise = linewise || wasLinewise, recordKeys = false)
        if (wasLinewise && (op == Operator.Indent || op == Operator.Unindent || op == Operator.Comment)) {
            val safeS = sLine.coerceIn(0, max(0, host.lineCount - 1))
            val safeE = eLine.coerceIn(safeS, max(0, host.lineCount - 1))
            lastVisual = VisualSelection(
                anchor = host.lineStart(safeS),
                cursor = host.lineStart(safeE),
                linewise = true,
            )
        }
    }

    private fun moveVisualToOffset(offset: Int) {
        visualCursor = VimMotions.clampNormalOffset(host, offset)
        preferredCol = null
        clearPending()
        syncVisualSelection()
    }

    private fun moveVisualHorizontal(delta: Int) {
        if (host.length == 0) return
        val line = host.lineOf(visualCursor)
        val start = host.lineStart(line)
        val lineLen = host.lineText(line).length
        val maxCol = if (lineLen > 0) lineLen - 1 else 0
        val newCol = (visualCursor - start + delta).coerceIn(0, maxCol)
        visualCursor = start + newCol
        preferredCol = null
        syncVisualSelection()
    }

    private fun moveVisualVertical(delta: Int) {
        if (host.lineCount == 0) return
        val curLine = host.lineOf(visualCursor)
        val curCol = preferredCol ?: (visualCursor - host.lineStart(curLine))
        preferredCol = curCol
        val targetLine = (curLine + delta).coerceIn(0, max(0, host.lineCount - 1))
        val lineLen = host.lineText(targetLine).length
        val maxCol = if (lineLen > 0) lineLen - 1 else 0
        visualCursor = host.lineStart(targetLine) + curCol.coerceIn(0, maxCol)
        syncVisualSelection()
    }

    private fun moveVisualRepeated(count: Int, step: (Int) -> Int) {
        var pos = visualCursor
        repeat(count.coerceAtLeast(1)) { pos = step(pos) }
        moveVisualToOffset(pos)
    }

    private fun handleCommandLineKey(key: VimKey): Boolean {
        val isSearch = mode.isSearch
        return when (key) {
            VimKey.Escape -> {
                val restoreCursor = searchOriginCursor
                val restoreAnchor = searchOriginAnchor
                commandBuffer = ""
                if (isSearch) {
                    host.clearSearchHighlight()
                    host.setSelection(restoreAnchor, restoreCursor)
                }
                setMode(VimMode.Normal)
                true
            }
            VimKey.Enter -> {
                val cmd = commandBuffer
                commandBuffer = ""
                if (isSearch) {
                    val forward = mode == VimMode.SearchForward
                    searchForward = forward
                    if (cmd.isNotEmpty()) {
                        searchQuery = cmd
                        addToHistory(searchHistory, cmd)
                    }
                    setMode(VimMode.Normal)
                    if (searchQuery.isNotEmpty()) {
                        executeSearch(searchQuery, forward = forward, fromOffset = searchOriginCursor, livePreview = false)
                    }
                } else {
                    if (cmd.isNotEmpty()) addToHistory(commandHistory, cmd)
                    setMode(VimMode.Normal)
                    executeExCommand(cmd)
                }
                true
            }
            VimKey.Backspace -> {
                if (commandBuffer.isEmpty()) {
                    if (isSearch) {
                        host.clearSearchHighlight()
                        host.setSelection(searchOriginAnchor, searchOriginCursor)
                    }
                    setMode(VimMode.Normal)
                } else {
                    commandBuffer = commandBuffer.dropLast(1)
                    if (isSearch) previewSearch()
                }
                true
            }
            VimKey.Up -> {
                val history = if (isSearch) searchHistory else commandHistory
                if (history.isNotEmpty()) {
                    val nextIdx = (if (isSearch) searchHistoryIndex else commandHistoryIndex) + 1
                    val clamped = nextIdx.coerceAtMost(history.lastIndex)
                    if (isSearch) searchHistoryIndex = clamped else commandHistoryIndex = clamped
                    commandBuffer = history[history.lastIndex - clamped]
                    if (isSearch) previewSearch()
                }
                true
            }
            VimKey.Down -> {
                val history = if (isSearch) searchHistory else commandHistory
                val curIdx = if (isSearch) searchHistoryIndex else commandHistoryIndex
                if (curIdx > 0) {
                    val nextIdx = curIdx - 1
                    if (isSearch) searchHistoryIndex = nextIdx else commandHistoryIndex = nextIdx
                    commandBuffer = history[history.lastIndex - nextIdx]
                } else {
                    if (isSearch) searchHistoryIndex = -1 else commandHistoryIndex = -1
                    commandBuffer = ""
                }
                if (isSearch) previewSearch()
                true
            }
            is VimKey.CharKey -> {
                if (!key.ctrl && !key.alt) {
                    commandBuffer += key.char
                    if (isSearch) previewSearch()
                }
                true
            }
            else -> true
        }
    }

    private fun addToHistory(history: ArrayList<String>, entry: String) {
        if (history.lastOrNull() != entry) {
            history.add(entry)
            if (history.size > 50) history.removeAt(0)
        }
    }

    private fun effectiveIgnoreCase(query: String): Boolean {
        if (!host.options.ignoreCase) return false
        if (host.options.smartCase && query.any { it.isUpperCase() }) return false
        return true
    }

    private fun previewSearch() {
        val q = commandBuffer
        if (q.isEmpty()) {
            host.clearSearchHighlight()
            host.setCursor(searchOriginCursor)
            return
        }
        val forward = mode == VimMode.SearchForward
        val ic = effectiveIgnoreCase(q)
        host.highlightSearch(q, ic)
        val match = host.findMatch(q, ic, searchOriginCursor, forward)
        if (match != null) {
            host.setCursor(VimMotions.clampNormalOffset(host, match.first))
            host.syncActiveSearchMatch(match.first)
        }
    }

    private fun executeSearch(query: String, forward: Boolean, fromOffset: Int, livePreview: Boolean) {
        val ic = effectiveIgnoreCase(query)
        host.highlightSearch(query, ic)
        val startOffset = if (!livePreview && forward) (fromOffset + 1).coerceAtMost(host.length)
        else if (!livePreview) (fromOffset - 1).coerceAtLeast(0)
        else fromOffset
        val match = host.findMatch(query, ic, startOffset, forward)
        if (match != null) {
            recordJump()
            moveCursorNormal(match.first, resetCol = true)
            host.syncActiveSearchMatch(match.first)
            lastError = null
        } else {
            lastError = "Pattern not found: $query"
        }
    }

    private fun executeSearchNext(forward: Boolean) {
        if (searchQuery.isEmpty()) {
            lastError = "No previous search pattern"
            return
        }
        executeSearch(searchQuery, forward = forward, fromOffset = host.cursor, livePreview = false)
    }

    private fun searchWordUnderCursor(forward: Boolean) {
        val word = VimMotions.wordUnderCursor(host, host.cursor)
        if (word.isNullOrEmpty()) {
            lastError = "No word under cursor"
            return
        }
        searchQuery = word
        searchForward = forward
        executeSearch(word, forward = forward, fromOffset = host.cursor, livePreview = false)
    }

    private fun executeExCommand(raw: String) {
        val cmd = raw.trim()
        if (cmd.isEmpty()) return
        lastError = null
        statusMessage = null

        // Jump to line number: `:42`
        val lineNum = cmd.toIntOrNull()
        if (lineNum != null) {
            recordJump()
            val targetLine = (lineNum - 1).coerceIn(0, max(0, host.lineCount - 1))
            moveCursorNormal(VimMotions.firstNonBlankOffset(host, targetLine), resetCol = true)
            return
        }

        // Substitute: `:s/old/new/[gi]`, `:%s/old/new/[gi]`, `:'<,'>s/old/new/[gi]`
        if (tryExecuteSubstitute(cmd)) return

        when {
            cmd == "noh" || cmd == "nohlsearch" -> {
                host.clearSearchHighlight()
            }
            cmd == "set" -> {
                statusMessage = host.applySetOption("")
            }
            cmd.startsWith("set ") -> {
                val result = host.applySetOption(cmd.removePrefix("set ").trim())
                if (result.startsWith("E:")) lastError = result.removePrefix("E:").trim()
                else statusMessage = result
            }
            cmd == "w" || cmd == "write" || cmd == "wq" || cmd == "x" || cmd == "q" || cmd == "quit" || cmd == "q!" || cmd == "wq!" || cmd.startsWith("w ") || cmd.startsWith("e ") || cmd == "e" -> {
                statusMessage = ":$cmd"
                host.onCommand(cmd)
            }
            cmd == "$" -> {
                recordJump()
                val last = max(0, host.lineCount - 1)
                moveCursorNormal(VimMotions.firstNonBlankOffset(host, last), resetCol = true)
            }
            else -> {
                // Delegate unknown ex commands to the host so apps can extend `:commands`
                lastError = "Not an editor command: $cmd"
                host.onCommand(cmd)
            }
        }
    }

    private fun tryExecuteSubstitute(cmd: String): Boolean {
        val [scope, rest] = when {
            cmd.startsWith("%s") -> "all" to cmd.removePrefix("%s")
            cmd.startsWith("'<,'>s") -> "visual" to cmd.removePrefix("'<,'>s")
            cmd.startsWith("s") && cmd.length > 1 && !cmd[1].isLetterOrDigit() -> "line" to cmd.removePrefix("s")
            else -> return false
        }
        if (rest.isEmpty()) return false
        val delim = rest[0]
        val parts = splitByDelimiter(rest.substring(1), delim)
        if (parts.size < 2) {
            lastError = "Invalid substitute command: $cmd"
            return true
        }
        val pattern = parts[0]
        val replacement = parts[1]
        val flags = parts.getOrNull(2).orEmpty()
        val global = 'g' in flags
        val ignoreCase = if ('I' in flags) false else if ('i' in flags) true else effectiveIgnoreCase(pattern)

        if (!ensureWritable()) return true

        val regex = try {
            val opts = if (ignoreCase) setOf(RegexOption.IGNORE_CASE) else emptySet()
            Regex(pattern, opts)
        } catch (e: Exception) {
            lastError = "Invalid regex: ${e.message}"
            return true
        }

        val [startLine, endLine] = when (scope) {
            "all" -> 0 to max(0, host.lineCount - 1)
            "visual" -> {
                val lv = lastVisual
                if (lv != null) {
                    min(host.lineOf(lv.anchor), host.lineOf(lv.cursor)) to max(host.lineOf(lv.anchor), host.lineOf(lv.cursor))
                } else {
                    val l = host.lineOf(host.cursor)
                    l to l
                }
            }
            else -> {
                val l = host.lineOf(host.cursor)
                l to l
            }
        }

        val startOff = host.lineStart(startLine)
        val endOff = VimMotions.lineEndExclusive(host, endLine)
        val original = host.substring(startOff, endOff)
        var count = 0
        val lines = original.split('\n')
        val updated = lines.joinToString("\n") { line ->
            if (global) {
                regex.replace(line) {
                    count++
                    replacement
                }
            } else {
                var replacedOnce = false
                regex.replace(line) { m ->
                    if (!replacedOnce) {
                        replacedOnce = true
                        count++
                        replacement
                    } else m.value
                }
            }
        }
        if (count > 0) {
            beginUndoGroup()
            host.replace(startOff, endOff, updated, cursorAfter = startOff)
            closeUndoGroupIfOpen()
            clampAndSyncNormalCursor()
            statusMessage = "$count substitution${if (count == 1) "" else "s"}"
        } else {
            lastError = "Pattern not found: $pattern"
        }
        return true
    }

    private fun splitByDelimiter(input: String, delim: Char): List<String> {
        val result = ArrayList<String>()
        val cur = StringBuilder()
        var i = 0
        while (i < input.length) {
            val ch = input[i]
            if (ch == '\\' && i + 1 < input.length && input[i + 1] == delim) {
                cur.append(delim)
                i += 2
                continue
            }
            if (ch == delim) {
                result.add(cur.toString())
                cur.clear()
                i++
                continue
            }
            cur.append(ch)
            i++
        }
        result.add(cur.toString())
        return result
    }

    private fun applyMotionOperator(
        op: Operator,
        targetOffset: Int,
        inclusive: Boolean,
        linewise: Boolean,
        changeEntryKeys: List<VimKey>? = null,
    ) {
        val cur = host.cursor
        val lo = min(cur, targetOffset)
        var hi = max(cur, targetOffset)
        if (inclusive && hi < host.length) hi++
        applyRangeOperator(op, lo, hi, linewise = linewise, recordKeys = false, changeEntryKeys = changeEntryKeys)
    }

    private fun applyLinewiseOperator(
        op: Operator,
        rawLineA: Int,
        rawLineB: Int,
        changeEntryKeys: List<VimKey>? = null,
    ) {
        val sLine = min(rawLineA, rawLineB).coerceIn(0, max(0, host.lineCount - 1))
        val eLine = max(rawLineA, rawLineB).coerceIn(sLine, max(0, host.lineCount - 1))
        val start = host.lineStart(sLine)
        val end = VimMotions.lineEndWithNewline(host, eLine)
        applyRangeOperator(op, start, end, linewise = true, recordKeys = false, changeEntryKeys = changeEntryKeys)
    }

    private fun applyRangeOperator(
        op: Operator,
        rawStart: Int,
        rawEnd: Int,
        linewise: Boolean,
        recordKeys: Boolean = false,
        changeEntryKeys: List<VimKey>? = null,
    ) {
        val start = rawStart.coerceIn(0, host.length)
        val end = rawEnd.coerceIn(start, host.length)
        val reg = selectedRegister
        clearPending()

        when (op) {
            Operator.Yank -> {
                val text = host.substring(start, end)
                writeRegister(reg, RegisterEntry(text, linewise))
                val lines = if (linewise) countLines(text) else 0
                if (lines > 1) statusMessage = "$lines lines yanked"
                host.setCursor(VimMotions.clampNormalOffset(host, start))
            }

            Operator.Delete -> {
                if (!ensureWritable()) return
                if (start == end && !linewise) return
                val text = host.substring(start, end)
                writeRegister(reg, RegisterEntry(text, linewise))
                beginUndoGroup()
                if (linewise && start > 0 && end == host.length && host.substring(start - 1, start) == "\n") {
                    // Deleting the final line removes the preceding newline too
                    host.replace(start - 1, end, "", cursorAfter = start - 1)
                    val newLine = host.lineOf(host.cursor)
                    host.setCursor(VimMotions.firstNonBlankOffset(host, newLine))
                } else {
                    host.replace(start, end, "", cursorAfter = start)
                    if (linewise) {
                        val newLine = host.lineOf(host.cursor)
                        host.setCursor(VimMotions.firstNonBlankOffset(host, newLine))
                    } else {
                        clampAndSyncNormalCursor()
                    }
                }
                closeUndoGroupIfOpen()
                if (recordKeys && !replaying) {
                    lastChangeKeys = listOf(VimKey.CharKey('d'))
                }
            }

            Operator.Change -> {
                if (!ensureWritable()) return
                val text = host.substring(start, end)
                writeRegister(reg, RegisterEntry(text, linewise))
                beginUndoGroup()
                if (linewise) {
                    val sLine = host.lineOf(start)
                    val eLine = host.lineOf(max(start, end - 1))
                    val indent = host.lineText(sLine).takeWhile { it == ' ' || it == '\t' }
                    val blockEnd = VimMotions.lineEndExclusive(host, eLine)
                    host.replace(start, blockEnd, indent, cursorAfter = start + indent.length)
                } else {
                    host.replace(start, end, "", cursorAfter = start)
                }
                if (!replaying && changeEntryKeys != null) {
                    recordingChange = true
                    currentChangeKeys.clear()
                    currentChangeKeys.addAll(changeEntryKeys)
                }
                setMode(VimMode.Insert)
            }

            Operator.Indent -> {
                if (!ensureWritable()) return
                indentLines(start, end, indent = true)
            }

            Operator.Unindent -> {
                if (!ensureWritable()) return
                indentLines(start, end, indent = false)
            }

            Operator.Comment -> {
                if (!ensureWritable()) return
                val sLine = host.lineOf(start)
                val eLine = host.lineOf(max(start, end - if (linewise && end > start) 1 else 0))
                beginUndoGroup()
                host.toggleLineComment(sLine, eLine)
                closeUndoGroupIfOpen()
                clampAndSyncNormalCursor()
            }

            Operator.ToggleCase -> transformRange(start, end) { toggleCaseString(it) }
            Operator.Lowercase -> transformRange(start, end) { it.lowercase() }
            Operator.Uppercase -> transformRange(start, end) { it.uppercase() }
        }
    }

    private fun indentLines(start: Int, end: Int, indent: Boolean) {
        val sLine = host.lineOf(start)
        val eLine = host.lineOf(max(start, if (end > start && host.substring(end - 1, end) == "\n") end - 1 else end))
        val blockStart = host.lineStart(sLine)
        val blockEnd = VimMotions.lineEndExclusive(host, eLine)
        val unit = if (host.useTabs) "\t" else " ".repeat(host.indentSize.coerceAtLeast(1))
        val lines = host.substring(blockStart, blockEnd).split('\n')
        val out = lines.joinToString("\n") { line ->
            if (indent) {
                if (line.isEmpty()) line else unit + line
            } else {
                var remove = 0
                if (line.startsWith('\t')) {
                    remove = 1
                } else {
                    val limit = host.indentSize.coerceAtLeast(1)
                    while (remove < line.length && remove < limit && line[remove] == ' ') remove++
                }
                line.substring(remove)
            }
        }
        beginUndoGroup()
        host.replace(blockStart, blockEnd, out, cursorAfter = VimMotions.firstNonBlankOffset(host, sLine))
        closeUndoGroupIfOpen()
        host.setCursor(VimMotions.firstNonBlankOffset(host, sLine))
    }

    private fun transformRange(start: Int, end: Int, transform: (String) -> String) {
        if (!ensureWritable()) return
        if (start >= end) return
        val original = host.substring(start, end)
        val updated = transform(original)
        if (updated != original) {
            beginUndoGroup()
            host.replace(start, end, updated, cursorAfter = start)
            closeUndoGroupIfOpen()
        } else {
            host.setCursor(VimMotions.clampNormalOffset(host, start))
        }
    }

    private fun deleteCharsAtCursor(count: Int, forward: Boolean) {
        if (!ensureWritable()) return
        val cur = host.cursor
        val line = host.lineOf(cur)
        val lineStart = host.lineStart(line)
        val lineEnd = VimMotions.lineEndExclusive(host, line)
        val start: Int
        val end: Int
        if (forward) {
            start = cur
            end = min(lineEnd, cur + count)
        } else {
            start = max(lineStart, cur - count)
            end = cur
        }
        if (start < end) {
            val text = host.substring(start, end)
            writeRegister(selectedRegister, RegisterEntry(text, linewise = false))
            beginUndoGroup()
            host.replace(start, end, "", cursorAfter = start)
            closeUndoGroupIfOpen()
            clampAndSyncNormalCursor()
        }
        clearPending()
    }

    private fun replaceChars(count: Int, replacement: Char, opKeys: List<VimKey>) {
        if (!ensureWritable()) return
        val cur = host.cursor
        val line = host.lineOf(cur)
        val lineEnd = VimMotions.lineEndExclusive(host, line)
        val end = min(lineEnd, cur + count)
        if (cur < end) {
            val text = replacement.toString().repeat(end - cur)
            beginUndoGroup()
            host.replace(cur, end, text, cursorAfter = (end - 1).coerceAtLeast(cur))
            closeUndoGroupIfOpen()
            if (!replaying) lastChangeKeys = countKeys(count) + opKeys
        }
    }

    private fun toggleCaseChars(count: Int) {
        if (!ensureWritable()) return
        val cur = host.cursor
        val line = host.lineOf(cur)
        val lineEnd = VimMotions.lineEndExclusive(host, line)
        val end = min(lineEnd, cur + count)
        if (cur < end) {
            val updated = toggleCaseString(host.substring(cur, end))
            beginUndoGroup()
            host.replace(cur, end, updated, cursorAfter = end)
            closeUndoGroupIfOpen()
            clampAndSyncNormalCursor()
        }
    }

    private fun toggleCaseString(s: String): String = buildString(s.length) {
        for (ch in s) {
            append(
                when {
                    ch.isLowerCase() -> ch.uppercaseChar()
                    ch.isUpperCase() -> ch.lowercaseChar()
                    else -> ch
                }
            )
        }
    }

    private fun joinLines(count: Int, insertSpace: Boolean, startLineOverride: Int? = null) {
        if (!ensureWritable()) return
        val sLine = startLineOverride ?: host.lineOf(host.cursor)
        val joins = if (count <= 1) 1 else count - 1
        val eLine = (sLine + joins).coerceAtMost(max(0, host.lineCount - 1))
        if (sLine >= eLine) return

        val start = host.lineStart(sLine)
        val end = VimMotions.lineEndExclusive(host, eLine)
        val lines = host.substring(start, end).split('\n')
        val out = StringBuilder(lines.first())
        var joinCursorOffset = start + lines.first().length
        for (i in 1 until lines.size) {
            val next = if (insertSpace) lines[i].trimStart() else lines[i]
            if (insertSpace && out.isNotEmpty() && !out.last().isWhitespace() && next.isNotEmpty()) {
                joinCursorOffset = start + out.length
                out.append(' ')
            } else {
                joinCursorOffset = start + out.length
            }
            out.append(next)
        }
        beginUndoGroup()
        host.replace(start, end, out.toString(), cursorAfter = joinCursorOffset)
        closeUndoGroupIfOpen()
        clampAndSyncNormalCursor()
    }

    private fun paste(after: Boolean, count: Int) {
        if (!ensureWritable()) return
        val reg = readRegister(selectedRegister) ?: return
        val repeatCount = count.coerceAtLeast(1)
        beginUndoGroup()
        if (reg.linewise) {
            val body = if (reg.text.endsWith('\n')) reg.text else reg.text + "\n"
            val full = body.repeat(repeatCount)
            val line = host.lineOf(host.cursor)
            if (after) {
                val end = VimMotions.lineEndWithNewline(host, line)
                val needsLeadingNewline = end == host.length && host.length > 0 && !host.substring(host.length - 1, host.length).endsWith('\n')
                val insertText = if (needsLeadingNewline) "\n" + full.removeSuffix("\n") else full
                val targetLine = line + 1
                host.replace(end, end, insertText)
                host.setCursor(VimMotions.firstNonBlankOffset(host, targetLine.coerceAtMost(max(0, host.lineCount - 1))))
            } else {
                val start = host.lineStart(line)
                host.replace(start, start, full)
                host.setCursor(VimMotions.firstNonBlankOffset(host, line))
            }
        } else {
            val full = reg.text.repeat(repeatCount)
            val cur = host.cursor
            val line = host.lineOf(cur)
            val lineEnd = VimMotions.lineEndExclusive(host, line)
            val insertAt = if (after && cur < lineEnd) cur + 1 else cur
            host.replace(insertAt, insertAt, full, cursorAfter = (insertAt + full.length - 1).coerceAtLeast(insertAt))
            clampAndSyncNormalCursor()
        }
        closeUndoGroupIfOpen()
    }

    private fun adjustNumberAtCursor(delta: Int) {
        if (!ensureWritable()) return
        val cur = host.cursor
        val line = host.lineOf(cur)
        val lineStart = host.lineStart(line)
        val text = host.lineText(line)
        if (text.isEmpty()) return
        val col = (cur - lineStart).coerceIn(0, text.length - 1)
        val regex = Regex("-?\\d+")
        val match = regex.findAll(text).firstOrNull { col in it.range || it.range.first > col } ?: return
        val num = match.value.toLongOrNull() ?: return
        val next = (num + delta).toString()
        val s = lineStart + match.range.first
        val e = lineStart + match.range.last + 1
        beginUndoGroup()
        host.replace(s, e, next, cursorAfter = s + next.length - 1)
        closeUndoGroupIfOpen()
        clampAndSyncNormalCursor()
    }

    private fun writeRegister(reg: Char, entry: RegisterEntry) {
        if (reg == '_') return // black hole register
        val lower = reg.lowercaseChar()
        if (reg in 'A'..'Z') {
            val prev = registers[lower]
            registers[lower] = if (prev != null) {
                RegisterEntry(prev.text + entry.text, prev.linewise || entry.linewise)
            } else entry
        } else if (reg in 'a'..'z') {
            registers[reg] = entry
        } else {
            registers['"'] = entry
            if (entry.text.contains('\n') || entry.linewise) {
                registers['0'] = entry
            }
        }
        if (reg == '+' || reg == '*' || (host.options.useSystemClipboard && !explicitRegister)) {
            host.writeSystemClipboard(entry.text)
        }
    }

    private fun readRegister(reg: Char): RegisterEntry? {
        if (reg == '_') return null
        if (reg == '+' || reg == '*') {
            val text = host.readSystemClipboard() ?: return null
            return RegisterEntry(text, text.endsWith('\n'))
        }
        if (!explicitRegister && host.options.useSystemClipboard) {
            val clip = host.readSystemClipboard()
            if (clip != null) return RegisterEntry(clip, clip.endsWith('\n'))
        }
        val key = if (reg in 'A'..'Z') reg.lowercaseChar() else reg
        return registers[key] ?: registers['"']
    }

    private fun jumpToMark(ch: Char, linewise: Boolean) {
        val target = when (ch) {
            '\'', '`' -> lastJumpOffset
            else -> marks[ch]
        }
        if (target == null) {
            lastError = "Mark not set: $ch"
            return
        }
        recordJump()
        val clamped = target.coerceIn(0, host.length)
        val dest = if (linewise) VimMotions.firstNonBlankOffset(host, host.lineOf(clamped)) else clamped
        moveCursorNormal(dest, resetCol = true)
    }

    private fun recordJump() {
        lastJumpOffset = host.cursor
    }

    private fun moveHorizontal(delta: Int) {
        if (host.length == 0) return
        val cur = VimMotions.clampNormalOffset(host, host.cursor)
        val line = host.lineOf(cur)
        val start = host.lineStart(line)
        val lineLen = host.lineText(line).length
        val maxCol = if (lineLen > 0) lineLen - 1 else 0
        val newCol = (cur - start + delta).coerceIn(0, maxCol)
        moveCursorNormal(start + newCol, resetCol = true)
    }

    private fun moveVertical(delta: Int) {
        if (host.lineCount == 0) return
        val curLine = host.lineOf(host.cursor)
        val curCol = preferredCol ?: (host.cursor - host.lineStart(curLine))
        preferredCol = curCol
        val targetLine = (curLine + delta).coerceIn(0, max(0, host.lineCount - 1))
        val lineLen = host.lineText(targetLine).length
        val maxCol = if (lineLen > 0) lineLen - 1 else 0
        host.setCursor(host.lineStart(targetLine) + curCol.coerceIn(0, maxCol))
    }

    private fun moveRepeated(count: Int, step: (Int) -> Int) {
        var pos = host.cursor
        repeat(count.coerceAtLeast(1)) { pos = step(pos) }
        moveCursorNormal(pos, resetCol = true)
    }

    private fun repeatedOffset(count: Int, step: (Int) -> Int): Int {
        var pos = host.cursor
        repeat(count.coerceAtLeast(1)) { pos = step(pos) }
        return pos
    }

    private fun handleZeroMotion() {
        val line = host.lineOf(host.cursor)
        val start = host.lineStart(line)
        if (pendingOperator != null) {
            applyRangeOperator(pendingOperator!!, start, host.cursor, linewise = false)
        } else {
            moveCursorNormal(start, resetCol = true)
        }
        clearPending()
    }

    private fun handleDollarMotion(count: Int) {
        val line = (host.lineOf(host.cursor) + count - 1).coerceIn(0, max(0, host.lineCount - 1))
        val end = VimMotions.lineEndExclusive(host, line)
        if (pendingOperator != null) {
            applyRangeOperator(pendingOperator!!, host.cursor, end, linewise = false)
        } else {
            moveCursorNormal(VimMotions.clampNormalOffset(host, end), resetCol = true)
        }
        clearPending()
    }

    private fun moveCursorNormal(offset: Int, resetCol: Boolean) {
        if (resetCol) preferredCol = null
        host.setCursor(VimMotions.clampNormalOffset(host, offset))
    }

    private fun clampAndSyncNormalCursor() {
        host.setCursor(VimMotions.clampNormalOffset(host, host.cursor))
    }

    private fun replayLastChange() {
        if (lastChangeKeys.isEmpty() || replaying) return
        if (replayDepth > 4) return
        replaying = true
        replayDepth++
        try {
            for (k in lastChangeKeys) handleKey(k)
        } finally {
            replayDepth--
            replaying = replayDepth > 0
            closeUndoGroupIfOpen()
        }
    }

    private fun playMacro(reg: Char, count: Int) {
        val keys = macros[reg]
        if (keys.isNullOrEmpty()) {
            lastError = "Register @$reg is empty"
            return
        }
        if (replayDepth > 4) return
        lastMacroReg = reg
        replaying = true
        replayDepth++
        var steps = 0
        try {
            repeat(count.coerceAtLeast(1)) {
                for (k in keys) {
                    if (++steps > 5000) return
                    handleKey(k)
                }
            }
        } finally {
            replayDepth--
            replaying = replayDepth > 0
            closeUndoGroupIfOpen()
        }
    }

    private fun recordIfActive(key: VimKey) {
        if (recordingChange && !replaying) {
            currentChangeKeys.add(key)
        }
    }

    private fun consumeCount(): Int {
        val c = countText.toIntOrNull()?.coerceAtLeast(1) ?: 1
        countText = ""
        return c
    }

    private fun countKeys(count: Int): List<VimKey> =
        if (count <= 1) emptyList() else count.toString().map { VimKey.CharKey(it) }

    private fun clearPending() {
        countText = ""
        operatorCount = null
        pendingOperator = null
        pendingPrefix = ""
        selectedRegister = '"'
        explicitRegister = false
    }

    private fun ensureWritable(): Boolean {
        if (host.readOnly) {
            lastError = "Buffer is read-only"
            clearPending()
            return false
        }
        return true
    }

    private fun beginUndoGroup() {
        if (!undoGroupOpen) {
            undoGroupOpen = true
            host.beginUndoGroup()
        }
    }

    private fun closeUndoGroupIfOpen() {
        if (undoGroupOpen) {
            undoGroupOpen = false
            host.endUndoGroup()
        }
    }

    private fun setMode(next: VimMode) {
        if (mode == next) return
        mode = next
        if (!next.isVisual) {
            host.setVisualCaretOffset(-1)
        }
        host.onModeChanged(next)
    }

    private fun countLines(text: String): Int {
        if (text.isEmpty()) return 0
        val nl = text.count { it == '\n' }
        return if (text.endsWith('\n')) nl else nl + 1
    }

    private fun formatPendingKeys(): String {
        val sb = StringBuilder()
        if (explicitRegister) sb.append('"').append(selectedRegister)
        operatorCount?.let { sb.append(it) }
        when (pendingOperator) {
            Operator.Delete -> sb.append('d')
            Operator.Change -> sb.append('c')
            Operator.Yank -> sb.append('y')
            Operator.Indent -> sb.append('>')
            Operator.Unindent -> sb.append('<')
            Operator.Comment -> sb.append("gc")
            Operator.ToggleCase -> sb.append("g~")
            Operator.Lowercase -> sb.append("gu")
            Operator.Uppercase -> sb.append("gU")
            null -> Unit
        }
        if (countText.isNotEmpty()) sb.append(countText)
        when (pendingPrefix) {
            "op_i" -> sb.append('i')
            "op_a" -> sb.append('a')
            "\"" -> sb.append('"')
            else -> sb.append(pendingPrefix)
        }
        return sb.toString()
    }

    private fun publishUiState() {
        val prefix = when (mode) {
            VimMode.Command -> ":"
            VimMode.SearchForward -> "/"
            VimMode.SearchBackward -> "?"
            else -> ""
        }
        val next = VimUiState(
            mode = mode,
            pendingKeys = formatPendingKeys(),
            commandPrefix = prefix,
            commandText = commandBuffer,
            statusMessage = statusMessage,
            lastError = lastError,
            activeRegister = selectedRegister,
            recordingMacro = recordingMacroReg,
        )
        if (next != uiState) {
            uiState = next
            host.onUiStateChanged(next)
        }
    }
}
