package com.itsvks.haumea.language.symbol

import androidx.compose.runtime.Immutable
import com.itsvks.haumea.text.TextPosition

@Immutable
data class DocumentSymbol(
    val name: String,
    val kind: DocumentSymbolKind,
    val depth: Int,
    val startLine: Int,
    val endLine: Int,
    val selectionLine: Int,
    val selectionCol: Int,
) {
    val selectionPosition: TextPosition get() = TextPosition(selectionLine, selectionCol)
}
