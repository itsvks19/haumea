package com.itsvks.haumea.style

import com.itsvks.haumea.language.inlay.InlayHint

/**
 * Display-space range of an inlay hint pill inside a laid-out line
 */
internal class InlaySpan(
    val documentColumn: Int,
    val pillStart: Int,
    val pillEnd: Int,
    val displayStart: Int,
    val displayEnd: Int,
    val hint: InlayHint,
)
