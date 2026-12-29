package com.itsvks.haumea.editor.layout

import androidx.compose.ui.text.AnnotatedString
import com.itsvks.haumea.language.link.DocumentLink
import com.itsvks.haumea.style.LineInlayMap

internal class PreparedLine(
    val text: String,
    val annotated: AnnotatedString,
    val inlayMap: LineInlayMap? = null,
    val links: List<DocumentLink> = emptyList(),
    val indentSpaces: Int = CachedLine.computeIndentSpaces(text),
)
