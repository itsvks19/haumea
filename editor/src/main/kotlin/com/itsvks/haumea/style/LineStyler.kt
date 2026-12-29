package com.itsvks.haumea.style

import androidx.compose.ui.text.AnnotatedString

fun interface LineStyler {
    fun style(line: Int, text: String): AnnotatedString

    companion object {
        val Plain = LineStyler { _, text -> AnnotatedString(text) }
    }
}
