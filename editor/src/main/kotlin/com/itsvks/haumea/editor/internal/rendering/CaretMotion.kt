package com.itsvks.haumea.editor.internal.rendering

import androidx.compose.animation.core.Animatable

/**
 * Animated unscaled document-space coordinates for the primary caret overlay.
 */
internal class CaretMotion {
    val x = Animatable(0f)
    val y = Animatable(0f)
    val width = Animatable(0f)
    var initialized = false
    var active = false
    var lastLine = -1
    var lastTextVersion = -1
}
