package com.itsvks.haumea.editor.internal

import com.itsvks.haumea.editor.EditorExtension
import com.itsvks.haumea.editor.EditorState

internal fun EditorState.addExtensionImpl(extension: EditorExtension) {
    if (extensions.any { it.id == extension.id }) return
    extensions.add(extension)
    extension.onAttach(this)
    invalidateLayouts()
}

internal fun EditorState.removeExtensionImpl(extension: EditorExtension): Boolean {
    val removed = extensions.removeAll { it.id == extension.id }
    if (removed) {
        extension.onDetach(this)
        invalidateLayouts()
    }
    return removed
}

internal fun EditorState.removeExtensionByIdImpl(id: String): Boolean {
    val idx = extensions.indexOfFirst { it.id == id }
    if (idx < 0) return false
    val ext = extensions.removeAt(idx)
    ext.onDetach(this)
    invalidateLayouts()
    return true
}
