package com.itsvks.haumea.editor.internal

import com.itsvks.haumea.editor.EditorState
import com.itsvks.haumea.event.LanguageChanged
import com.itsvks.haumea.language.Language
import com.itsvks.haumea.native.SyntaxTree
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
        foldMap.clear()
        collapsedStarts.clear()
        rebuildHiddenRanges()
    }
    invalidateLayouts()
    if (hasNative && !parseNow) {
        scheduleAsyncParse()
    } else {
        parseJob?.cancel()
        parseJob = null
    }
}

internal fun EditorState.scheduleAsyncParse() {
    parseJob?.cancel()
    val lang = language
    if (!buffer.hasGrammar || closed) return
    val targetTextVersion = textVersion
    val snap = buffer.snapshot()
    parseJob = scope.launch {
        var tree = SyntaxTree.Invalid
        try {
            tree = withContext(Dispatchers.Default) {
                snap.parse(lang.id)
            }
            if (isActive && !closed && textVersion == targetTextVersion && language == lang && tree.isValid) {
                buffer.attachTree(tree)
                tree = SyntaxTree.Invalid // ownership transferred to Buffer
                if (settings.autoFoldEnabled && !useLspFolds) {
                    refreshAutoFolds()
                }
                invalidateLayouts()
            }
        } finally {
            tree.free()
            snap.free()
        }
    }
}
