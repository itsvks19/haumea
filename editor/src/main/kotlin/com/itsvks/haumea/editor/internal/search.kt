package com.itsvks.haumea.editor.internal

import androidx.core.util.isEmpty
import com.itsvks.haumea.editor.EditorState
import com.itsvks.haumea.event.SelectionChanged
import com.itsvks.haumea.event.TextChanged
import com.itsvks.haumea.syntax.rebuildSearchMatchesByLine
import com.itsvks.haumea.syntax.unpackSearchMatches
import com.itsvks.haumea.text.search.DocumentSearcher
import com.itsvks.haumea.text.search.SearchMatch
import com.itsvks.haumea.text.search.SearchOptions
import com.itsvks.haumea.text.search.SearchState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.time.Duration.Companion.milliseconds

internal fun EditorState.rebuildSearchMatchesByLine(matches: List<SearchMatch>) =
    rebuildSearchMatchesByLine(searchMatchesByLine, matches, lineCount)

internal fun EditorState.selectSearchMatch(match: SearchMatch) {
    revealLine(match.range.startLine)
    anchor = match.startOffset.coerceIn(0, length)
    cursor = match.endOffset.coerceIn(0, length)
    composingStart = -1; composingEnd = -1
    version++
    touchCaret()
    emitEvent {
        val cLine = buffer.lineOf(cursor)
        SelectionChanged(selStart, selEnd, cLine, cursor - buffer.lineStart(cLine))
    }
    imeSync?.invoke()
}

/**
 * Keeps only [matches] inside [scope] (from `scope.first` inclusive to `scope.last` exclusive),
 * when non-null.
 */
internal fun filterMatchesInScope(matches: List<SearchMatch>, scope: IntRange?): List<SearchMatch> {
    if (scope == null) return matches
    val s = scope.first
    val e = scope.last
    if (e <= s) return emptyList()
    return matches.filter { it.startOffset >= s && it.endOffset <= e }
}

/**
 * Shifts a selection [scope] (from `first` inclusive to `last` exclusive) after replacing text
 * from [editStart] (inclusive) to [editEnd] (exclusive).
 */
internal fun adjustScopeAfterReplace(
    scope: IntRange,
    editStart: Int,
    editEnd: Int,
    replacementLength: Int,
): IntRange {
    val delta = replacementLength - (editEnd - editStart)
    val s = scope.first
    val e = scope.last
    val newStart = when {
        editEnd <= s -> (s + delta).coerceAtLeast(0)
        editStart < s -> editStart
        else -> s
    }
    val newEnd = when {
        editStart >= e -> e
        else -> (e + delta).coerceAtLeast(newStart)
    }
    return newStart..newEnd
}

internal fun EditorState.applySearchResults(
    query: String,
    options: SearchOptions,
    matches: List<SearchMatch>,
    error: String?,
    selectFirst: Boolean,
    fromOffset: Int,
    selectionScope: IntRange? = null,
): SearchState {
    val clampedScope = selectionScope?.let {
        val s = it.first.coerceIn(0, length)
        val e = it.last.coerceIn(s, length)
        s..e
    }
    val scopedMatches = filterMatchesInScope(matches, clampedScope)
    rebuildSearchMatchesByLine(scopedMatches)
    val activeIdx = if (scopedMatches.isEmpty()) {
        -1
    } else {
        val foundIdx = scopedMatches.indexOfFirst { it.startOffset >= fromOffset }
        if (foundIdx >= 0) foundIdx else 0
    }
    val nextState = SearchState(
        query = query,
        options = if (options.inSelection && clampedScope == null) options.copy(inSelection = false) else options,
        matches = scopedMatches,
        activeIndex = activeIdx,
        error = error,
        isSearching = false,
        selectionScope = if (options.inSelection) clampedScope else null,
    )
    searchState = nextState
    if (selectFirst && activeIdx >= 0) {
        selectSearchMatch(scopedMatches[activeIdx])
    } else {
        version++
    }
    return nextState
}

internal fun EditorState.scheduleAsyncSearch(
    query: String = searchState.query,
    options: SearchOptions = searchState.options,
    selectFirst: Boolean = false,
    fromOffset: Int = selStart,
    debounceMs: Long = 0L,
    selectionScope: IntRange? = if (options.inSelection) searchState.selectionScope else null,
) {
    searchJob?.cancel()
    if (closed || query.isEmpty()) {
        searchJob = null
        return
    }
    val reqId = ++searchRequestId
    val targetTextVersion = textVersion
    val snap = buffer.snapshot()
    searchState = searchState.copy(
        query = query,
        options = options,
        selectionScope = if (options.inSelection) selectionScope else null,
        isSearching = true,
        error = null,
    )
    searchJob = scope.launch {
        try {
            if (debounceMs > 0L) delay(debounceMs.milliseconds)
            val [matches, error] = withContext(Dispatchers.Default) {
                try {
                    val flat = snap.findAll(
                        query = query,
                        matchCase = options.matchCase,
                        wholeWord = options.wholeWord,
                        useRegex = options.useRegex,
                        maxMatches = EditorState.MAX_SEARCH_MATCHES,
                    )
                    unpackSearchMatches(flat) to null
                } catch (ex: IllegalArgumentException) {
                    emptyList<SearchMatch>() to (ex.message?.lineSequence()?.firstOrNull() ?: "Invalid regex")
                }
            }

            if (isActive && !closed && reqId == searchRequestId && targetTextVersion == textVersion) {
                applySearchResults(query, options, matches, error, selectFirst, fromOffset, selectionScope)
            }
        } finally {
            snap.free()
        }
    }
}

internal fun EditorState.findImpl(
    query: String,
    options: SearchOptions,
    selectFirst: Boolean,
    fromOffset: Int,
): SearchState {
    val scope = if (options.inSelection) {
        searchState.selectionScope ?: if (hasSelection) selStart..selEnd else null
    } else null
    val effectiveOptions = if (options.inSelection && scope == null) options.copy(inSelection = false) else options
    return findWithScope(query, effectiveOptions, scope, selectFirst, fromOffset)
}

internal fun EditorState.findWithScope(
    query: String,
    options: SearchOptions,
    selectionScope: IntRange?,
    selectFirst: Boolean,
    fromOffset: Int,
): SearchState {
    if (query.isEmpty()) {
        clearSearch()
        return searchState
    }

    if (length > EditorState.SYNC_SEARCH_LIMIT) {
        scheduleAsyncSearch(
            query = query,
            options = options,
            selectFirst = selectFirst,
            fromOffset = fromOffset,
            debounceMs = 0L,
            selectionScope = selectionScope,
        )
        return searchState
    }
    searchJob?.cancel()
    searchJob = null
    searchRequestId++

    val snap = buffer.snapshot()
    val [matches, error] = try {
        val flat = snap.findAll(
            query = query,
            matchCase = options.matchCase,
            wholeWord = options.wholeWord,
            useRegex = options.useRegex,
            maxMatches = EditorState.MAX_SEARCH_MATCHES,
        )
        unpackSearchMatches(flat) to null
    } catch (ex: IllegalArgumentException) {
        emptyList<SearchMatch>() to (ex.message?.lineSequence()?.firstOrNull() ?: "Invalid regex")
    } finally {
        snap.free()
    }
    return applySearchResults(query, options, matches, error, selectFirst, fromOffset, selectionScope)
}

internal fun EditorState.clearSearchImpl() {
    searchJob?.cancel()
    searchJob = null
    searchRequestId++

    if (
        !searchState.isActive &&
        searchMatchesByLine.isEmpty() &&
        searchState.error == null &&
        !searchState.isSearching &&
        searchState.selectionScope == null
    ) {
        return
    }

    searchMatchesByLine.clear()
    searchState = SearchState(options = searchState.options.copy(inSelection = false))
    version++
}

internal fun EditorState.findNextImpl(): SearchMatch? {
    val matches = searchState.matches
    if (matches.isEmpty()) return null

    val nextIdx = (searchState.activeIndex + 1) % matches.size
    searchState = searchState.copy(activeIndex = nextIdx)
    val match = matches[nextIdx]
    selectSearchMatch(match)
    return match
}

internal fun EditorState.findPreviousImpl(): SearchMatch? {
    val matches = searchState.matches
    if (matches.isEmpty()) return null

    val prevIdx = (searchState.activeIndex - 1 + matches.size) % matches.size
    searchState = searchState.copy(activeIndex = prevIdx)
    val match = matches[prevIdx]
    selectSearchMatch(match)
    return match
}

internal fun EditorState.replaceCurrentImpl(replacement: String): Boolean {
    val st = searchState
    (val range, val startOffset, val endOffset) = st.activeMatch ?: return false

    val resolved = if (st.options.useRegex) {
        val slice = buffer.substring(
            startOffset.coerceIn(0, length),
            endOffset.coerceIn(startOffset.coerceIn(0, length), length),
        )
        DocumentSearcher.resolveReplacement(
            text = slice,
            match = SearchMatch(range, 0, slice.length),
            query = st.query,
            replacement = replacement,
            options = st.options,
        )
    } else {
        replacement
    }

    val nextFrom = startOffset + resolved.length
    val nextScope = st.selectionScope?.let {
        adjustScopeAfterReplace(it, startOffset, endOffset, resolved.length)
    }
    updatingSearch = true

    try {
        replace(startOffset, endOffset, resolved)
    } finally {
        updatingSearch = false
    }
    findWithScope(st.query, st.options, nextScope, selectFirst = true, fromOffset = nextFrom)
    return true
}

internal fun EditorState.replaceAllImpl(replacement: String): Int {
    if (readOnly) return 0

    val st = searchState
    if (!st.isActive || st.error != null) return 0
    val scope = st.selectionScope
    val hasGrammar = buffer.hasGrammar
    val parseNow = hasGrammar && length <= EditorState.SYNC_PARSE_LIMIT
    val beforeSnap = buffer.snapshot()
    var nextScope = scope

    val count = if (scope != null && st.options.inSelection) {
        val matches = st.matches
        if (matches.isEmpty()) {
            beforeSnap.free()
            return 0
        }

        val descending = matches.sortedByDescending { it.startOffset }
        val starts = IntArray(descending.size)
        val ends = IntArray(descending.size)
        val texts = Array(descending.size) { "" }
        var totalDelta = 0
        for (i in descending.indices) {
            (val range, val startOffset, val endOffset) = descending[i]
            val s = startOffset.coerceIn(0, length)
            val e = endOffset.coerceIn(s, length)
            val resolved = if (st.options.useRegex) {
                val slice = buffer.substring(s, e)
                DocumentSearcher.resolveReplacement(
                    text = slice,
                    match = SearchMatch(range, 0, slice.length),
                    query = st.query,
                    replacement = replacement,
                    options = st.options,
                )
            } else {
                replacement
            }
            starts[i] = s
            ends[i] = e
            texts[i] = resolved
            totalDelta += resolved.length - (e - s)
        }
        buffer.replaceBatch(starts, ends, texts, parseNow = parseNow)
        nextScope = scope.first..(scope.last + totalDelta).coerceAtLeast(scope.first)
        descending.size
    } else {
        try {
            buffer.replaceAll(
                query = st.query,
                replacement = replacement,
                matchCase = st.options.matchCase,
                wholeWord = st.options.wholeWord,
                useRegex = st.options.useRegex,
                parseNow = parseNow,
            )
        } catch (ex: IllegalArgumentException) {
            beforeSnap.free()
            searchState = st.copy(error = ex.message?.lineSequence()?.firstOrNull() ?: "Invalid regex")
            return 0
        }
    }
    if (count <= 0) {
        beforeSnap.free()
        return 0
    }

    history.pushForced(captureSnap(beforeSnap))
    syncHistoryFlags()

    revision++
    textVersion++
    val oldLen = length
    length = buffer.length
    lineCount = buffer.lineCount
    cursor = cursor.coerceIn(0, length)
    anchor = cursor
    composingStart = -1
    composingEnd = -1
    invalidateLayouts()
    resetVisualIndex(lineCount)

    if (hasGrammar && parseNow && settings.autoFoldEnabled && !useLspFolds) {
        refreshAutoFolds()
    } else if (hasGrammar && !parseNow) {
        scheduleAsyncParse()
    }

    dismissInlineCompletion()
    dismissCompletions()
    version++
    touchCaret()

    if (hasEventListeners) {
        emit(TextChanged(0, oldLen, replacement, lineCount))
        val cLine = buffer.lineOf(cursor)
        emit(SelectionChanged(selStart, selEnd, cLine, cursor - buffer.lineStart(cLine)))
    }

    scheduleVcsDiff()
    imeSync?.invoke()
    findWithScope(st.query, st.options, nextScope, selectFirst = false, fromOffset = nextScope?.first ?: selStart)
    return count
}
