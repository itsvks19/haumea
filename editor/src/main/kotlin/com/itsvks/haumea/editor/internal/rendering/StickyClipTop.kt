package com.itsvks.haumea.editor.internal.rendering

import androidx.compose.runtime.mutableFloatStateOf

internal class StickyClipTop {

    private var last = 0f

    val height = mutableFloatStateOf(0f)

    fun update(value: Float) {
        if (last != value) {
            last = value
            height.floatValue = value
        }
    }
}
