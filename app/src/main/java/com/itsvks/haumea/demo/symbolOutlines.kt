package com.itsvks.haumea.demo

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.itsvks.haumea.demo.ui.theme.JetBrainsMonoFontFamily
import com.itsvks.haumea.editor.EditorState
import com.itsvks.haumea.editor.InternalHaumeaApi
import com.itsvks.haumea.language.symbol.DocumentSymbol
import com.itsvks.haumea.language.symbol.DocumentSymbolKind
import com.itsvks.haumea.style.EditorColors
import kotlinx.coroutines.flow.collectLatest

@OptIn(InternalHaumeaApi::class)
@Composable
fun EditorBreadcrumbBar(
    state: EditorState,
    colors: EditorColors,
    onOpenOutline: () -> Unit,
    onJump: (DocumentSymbol) -> Unit,
) {
    val crumbs = remember(state, state.version, state.cursor) {
        state.symbolBreadcrumbs(state.cursor)
    }
    if (crumbs.isEmpty() && state.language.id == "plaintext") return

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.gutterBackground),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(28.dp)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier
                    .height(22.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(colors.popupSelectedBg.copy(alpha = 0.5f))
                    .clickable(onClick = onOpenOutline)
                    .padding(horizontal = 6.dp),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.FormatListBulleted,
                    contentDescription = "Open outline",
                    tint = colors.linkColor,
                    modifier = Modifier.size(13.dp),
                )
                Text(
                    text = "Outline",
                    color = colors.linkColor,
                    fontSize = 11.sp,
                    fontFamily = JetBrainsMonoFontFamily,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                )
            }

            if (crumbs.isEmpty()) {
                Text(
                    text = "Top level",
                    color = colors.gutterText,
                    fontSize = 11.sp,
                    fontFamily = JetBrainsMonoFontFamily,
                    modifier = Modifier.padding(start = 6.dp),
                )
            } else {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    crumbs.forEachIndexed { idx, sym ->
                        if (idx > 0) {
                            Icon(
                                imageVector = Icons.Rounded.ChevronRight,
                                contentDescription = null,
                                tint = colors.gutterText.copy(alpha = 0.7f),
                                modifier = Modifier.size(14.dp),
                            )
                        }
                        val isLast = idx == crumbs.lastIndex
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier
                                .height(22.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .clickable {
                                    state.jumpToSymbol(sym)
                                    onJump(sym)
                                }
                                .padding(horizontal = 4.dp),
                        ) {
                            SymbolKindBadge(sym.kind, colors)
                            Text(
                                text = sym.name,
                                color = if (isLast) colors.text else colors.popupMutedText,
                                fontSize = 11.sp,
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = if (isLast) FontWeight.SemiBold else FontWeight.Normal,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
        HorizontalDivider(color = colors.gutterDivider, thickness = 1.dp)
    }
}

@OptIn(InternalHaumeaApi::class)
@Composable
fun DocumentOutlineDialog(
    state: EditorState,
    colors: EditorColors,
    onDismiss: () -> Unit,
    onSelect: (DocumentSymbol) -> Unit,
) {
    val allSymbols = remember(state, state.version) { state.documentSymbols() }
    val activeLine = state.cursorPosition().line
    val focusRequester = remember { FocusRequester() }

    val filterState = rememberTextFieldState()
    val filtered by produceState(allSymbols) {
        snapshotFlow { filterState.text }.collectLatest { filter ->
            val query = filter.trim()
            value = if (query.isEmpty()) {
                allSymbols
            } else {
                allSymbols.filter { it.name.contains(query, ignoreCase = true) }
            }
        }
    }

    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 460.dp),
            shape = RoundedCornerShape(14.dp),
            color = colors.gutterBackground,
            border = BorderStroke(1.dp, colors.gutterDivider),
            shadowElevation = 0.dp,
        ) {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.FormatListBulleted,
                        contentDescription = null,
                        tint = colors.linkColor,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = "Outline",
                        color = colors.text,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "${filtered.size}/${allSymbols.size}",
                        color = colors.gutterText,
                        fontSize = 11.sp,
                        fontFamily = JetBrainsMonoFontFamily,
                        modifier = Modifier
                            .background(colors.background.copy(alpha = 0.7f), RoundedCornerShape(4.dp))
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                    Spacer(Modifier.weight(1f))
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(onClick = onDismiss)
                            .semantics { contentDescription = "Close outline" },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = null,
                            tint = colors.gutterText,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }

                // Filter input
                BasicTextField(
                    state = filterState,
                    lineLimits = TextFieldLineLimits.SingleLine,
                    textStyle = TextStyle(
                        color = colors.text,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        fontFamily = JetBrainsMonoFontFamily,
                    ),
                    cursorBrush = SolidColor(colors.cursor),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp)
                        .padding(bottom = 12.dp)
                        .height(34.dp)
                        .background(colors.background, RoundedCornerShape(8.dp))
                        .border(1.dp, colors.gutterDivider, RoundedCornerShape(8.dp))
                        .focusRequester(focusRequester),
                    decorator = { innerTextField ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = null,
                                tint = colors.gutterText,
                                modifier = Modifier.size(15.dp),
                            )
                            Box(
                                modifier = Modifier.weight(1f),
                                contentAlignment = Alignment.CenterStart,
                            ) {
                                if (filterState.text.isEmpty()) {
                                    Text(
                                        text = "Filter symbols...",
                                        color = colors.gutterText,
                                        fontSize = 12.sp,
                                        lineHeight = 16.sp,
                                        fontFamily = JetBrainsMonoFontFamily,
                                    )
                                }
                                innerTextField()
                            }
                            if (filterState.text.isNotEmpty()) {
                                Box(
                                    modifier = Modifier
                                        .size(20.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                        .clickable { filterState.clearText() }
                                        .semantics { contentDescription = "Clear filter" },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = null,
                                        tint = colors.gutterText,
                                        modifier = Modifier.size(13.dp),
                                    )
                                }
                            }
                        }
                    },
                )

                HorizontalDivider(color = colors.gutterDivider, thickness = 1.dp)

                if (filtered.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 28.dp, horizontal = 16.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = if (allSymbols.isEmpty()) "No symbols found in this file." else "No matching symbols.",
                            color = colors.gutterText,
                            fontSize = 12.sp,
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(colors.background.copy(alpha = 0.55f))
                            .padding(vertical = 6.dp),
                    ) {
                        items(
                            items = filtered,
                            key = { (val name, val kind, val startLine, val selectionLine) ->
                                "$name:$startLine:$selectionLine:$kind"
                            },
                        ) { sym ->
                            val isCurrent = activeLine in sym.startLine..sym.endLine
                            val indent = if (filterState.text.isBlank()) (sym.depth.coerceAtMost(6) * 14).dp else 0.dp
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp, vertical = 1.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(
                                        if (isCurrent) colors.popupSelectedBg else Color.Transparent,
                                    )
                                    .clickable {
                                        state.jumpToSymbol(sym)
                                        onSelect(sym)
                                        onDismiss()
                                    }
                                    .padding(start = 8.dp + indent, end = 10.dp, top = 7.dp, bottom = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                SymbolKindBadge(sym.kind, colors)
                                Text(
                                    text = sym.name,
                                    color = if (isCurrent) colors.text else colors.text.copy(alpha = 0.88f),
                                    fontSize = 12.sp,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    text = "L${sym.selectionLine + 1}",
                                    color = if (isCurrent) colors.linkColor else colors.gutterText,
                                    fontSize = 10.sp,
                                    fontFamily = JetBrainsMonoFontFamily,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SymbolKindBadge(
    kind: DocumentSymbolKind,
    colors: EditorColors,
) {
    val [glyph, tint] = when (kind) {
        DocumentSymbolKind.Function -> "fn" to colors.syntax.function
        DocumentSymbolKind.Method -> "m" to colors.syntax.function
        DocumentSymbolKind.Class -> "C" to colors.syntax.type
        DocumentSymbolKind.Struct -> "S" to colors.syntax.type
        DocumentSymbolKind.Interface -> "I" to colors.syntax.type
        DocumentSymbolKind.Trait -> "T" to colors.syntax.type
        DocumentSymbolKind.Enum -> "E" to colors.syntax.type
        DocumentSymbolKind.Impl -> "im" to colors.syntax.keyword
        DocumentSymbolKind.Object -> "O" to colors.syntax.type
        DocumentSymbolKind.Module -> "mod" to colors.syntax.namespace
        DocumentSymbolKind.Namespace -> "ns" to colors.syntax.namespace
        DocumentSymbolKind.Constant -> "K" to colors.syntax.constant
        DocumentSymbolKind.Property, DocumentSymbolKind.Field -> "p" to colors.syntax.property
        DocumentSymbolKind.Constructor -> "ct" to colors.syntax.function
        DocumentSymbolKind.Section -> "§" to colors.syntax.attribute
        else -> "•" to colors.popupMutedText
    }
    Text(
        text = glyph,
        color = tint,
        fontSize = 9.sp,
        fontFamily = JetBrainsMonoFontFamily,
        fontWeight = FontWeight.Bold,
        modifier = Modifier
            .background(tint.copy(alpha = 0.14f), RoundedCornerShape(3.dp))
            .padding(horizontal = 4.dp, vertical = 1.dp),
    )
}
