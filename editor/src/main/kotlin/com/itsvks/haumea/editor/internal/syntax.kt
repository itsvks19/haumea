package com.itsvks.haumea.editor.internal

import com.itsvks.haumea.editor.EditorState
import com.itsvks.haumea.event.LanguageChanged
import com.itsvks.haumea.language.Language
import com.itsvks.haumea.native.SyntaxEngine
import com.itsvks.haumea.native.SyntaxTree
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal fun EditorState.cancelActiveParse() {
    parseJob?.cancel()
    parseJob = null
    val tok = parseCancelHandle
    if (tok != 0L) {
        parseCancelHandle = 0L
        SyntaxEngine.cancelToken(tok)
    }
}

internal fun EditorState.setLanguageImpl(newLanguage: Language) {
    if (language == newLanguage) return
    language = newLanguage
    reloadSyntax()
    emitEvent { LanguageChanged(newLanguage) }
}

internal fun EditorState.reloadSyntaxImpl() {
    textVersion++
    val parseNow = !language.isPlainText && length <= EditorState.SYNC_PARSE_LIMIT
    val hasNative = buffer.setLanguage(language, parseNow = parseNow)
    if (parseNow && hasNative && settings.autoFoldEnabled && !useLspFolds) {
        refreshAutoFolds()
    } else if (!hasNative && !useLspFolds) {
        foldJob?.cancel()
        foldJob = null
        foldMap.clear()
        clearAutoFolds()
        collapsedStarts.clear()
        rebuildRegionFoldIndex()
        rebuildHiddenRanges()
    }
    invalidateLayouts()
    if (hasNative && !parseNow) {
        scheduleAsyncParse()
    } else {
        cancelActiveParse()
    }
}

internal fun EditorState.scheduleAsyncParse() {
    cancelActiveParse()
    val lang = language
    if (!buffer.hasGrammar || closed) return
    val targetTextVersion = textVersion
    val maxLine = (lineCount - 1).coerceAtLeast(0)
    val wantFolds = settings.autoFoldEnabled && !useLspFolds
    val snap = buffer.snapshot()
    val token = SyntaxEngine.createCancelToken()
    parseCancelHandle = token
    parseJob = scope.launch {
        var tree = SyntaxTree.Invalid
        try {
            val result = withContext(Dispatchers.Default) {
                val parsed = snap.parseCancellable(lang.id, token)
                val folds = if (parsed.isValid && wantFolds) {
                    buildPackedFoldSnapshot(snap.foldingRangesForTree(parsed), maxLine)
                } else {
                    null
                }
                parsed to folds
            }
            tree = result.first
            val folds = result.second
            if (isActive && !closed && textVersion == targetTextVersion && language == lang && tree.isValid) {
                buffer.attachTree(tree)
                tree = SyntaxTree.Invalid // ownership transferred to Buffer
                if (folds != null && settings.autoFoldEnabled && !useLspFolds) {
                    applyPackedFoldSnapshot(folds)
                }
                invalidateLayouts()
            }
        } finally {
            if (parseCancelHandle == token) {
                parseCancelHandle = 0L
            }
            SyntaxEngine.freeCancelToken(token)
            tree.free()
            snap.free()
        }
    }
}

internal fun EditorState.scheduleAsyncFolds() {
    foldJob?.cancel()
    if (!settings.autoFoldEnabled || useLspFolds || !buffer.hasGrammar || closed) return
    val targetTextVersion = textVersion
    val maxLine = (lineCount - 1).coerceAtLeast(0)
    val snap = buffer.snapshot()
    foldJob = scope.launch {
        try {
            val packed = withContext(Dispatchers.Default) {
                buildPackedFoldSnapshot(snap.foldingRanges(), maxLine)
            }
            if (isActive && !closed && textVersion == targetTextVersion && settings.autoFoldEnabled && !useLspFolds) {
                applyPackedFoldSnapshot(packed)
            }
        } finally {
            snap.free()
        }
    }
}
