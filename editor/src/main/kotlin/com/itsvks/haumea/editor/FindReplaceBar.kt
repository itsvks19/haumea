package com.itsvks.haumea.editor

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.itsvks.haumea.editor.icons.ArrowDownward
import com.itsvks.haumea.editor.icons.ArrowUpward
import com.itsvks.haumea.editor.icons.ChevronRight
import com.itsvks.haumea.editor.icons.CloseSmall
import com.itsvks.haumea.style.EditorColors
import kotlinx.coroutines.flow.collectLatest

/**
 * Compact find-and-replace bar for [CodeEditor].
 *
 * @param state Editor state hosting the active search session.
 * @param colors Color palette matching the editor theme.
 * @param onClose Called when the user taps the close button.
 * @param modifier Modifier applied to the outer container.
 * @param initialShowReplace Whether the replace row starts expanded.
 * @param allowReplace Whether replace controls are available. Defaults to `!state.readOnly`.
 * @param onStatus Optional callback for brief feedback messages.
 */
@Composable
fun FindReplaceBar(
    state: EditorState,
    colors: EditorColors,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    initialShowReplace: Boolean = false,
    allowReplace: Boolean = !state.readOnly,
    onStatus: ((String) -> Unit)? = null,
) {
    val search = state.searchState
    val fontFamily = state.settings.fontFamily
    val focusRequester = remember { FocusRequester() }

    val queryState = rememberTextFieldState(search.query)
    val replaceState = rememberTextFieldState()
    var showReplace by remember(allowReplace) { mutableStateOf(allowReplace && initialShowReplace) }

    LaunchedEffect(Unit) {
        snapshotFlow { queryState.text }.collectLatest {
            state.find(it.toString())
        }
    }

    val chevronRotation by animateFloatAsState(
        targetValue = if (showReplace) 90f else 0f,
        label = "replaceToggleRotation",
    )

    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }

    val countLabel = when {
        search.error != null -> "!"
        !search.isActive -> ""
        search.isSearching -> "..."
        search.matchCount == 0 -> "0/0"
        else -> "${search.activeIndex + 1}/${search.matchCount}"
    }
    val hasErrorOrNoMatch = search.error != null || (!search.isSearching && search.matchCount == 0)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.gutterBackground),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (allowReplace) {
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .clickable { showReplace = !showReplace }
                            .semantics {
                                contentDescription = if (showReplace) "Hide replace" else "Show replace"
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = ChevronRight,
                            contentDescription = null,
                            tint = colors.text,
                            modifier = Modifier
                                .size(16.dp)
                                .graphicsLayer { rotationZ = chevronRotation },
                        )
                    }
                }

                SearchInputField(
                    state = queryState,
                    placeholder = "Find",
                    colors = colors,
                    fontFamily = fontFamily,
                    imeAction = ImeAction.Search,
                    onImeAction = { state.findNext() },
                    modifier = Modifier
                        .weight(1f)
                        .focusRequester(focusRequester),
                    trailingContent = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            if (countLabel.isNotEmpty()) {
                                Text(
                                    text = countLabel,
                                    color = if (hasErrorOrNoMatch) colors.diagnosticError else colors.gutterText,
                                    fontSize = 10.sp,
                                    fontFamily = fontFamily,
                                    modifier = Modifier.padding(end = 2.dp),
                                )
                            }

                            SearchTogglePill(
                                label = "Aa",
                                active = search.options.matchCase,
                                colors = colors,
                            ) {
                                state.setSearchOptions(search.options.copy(matchCase = !search.options.matchCase))
                            }

                            SearchTogglePill(
                                label = "W",
                                active = search.options.wholeWord,
                                colors = colors,
                            ) {
                                state.setSearchOptions(search.options.copy(wholeWord = !search.options.wholeWord))
                            }

                            SearchTogglePill(
                                label = ".*",
                                active = search.options.useRegex,
                                colors = colors,
                            ) {
                                state.setSearchOptions(search.options.copy(useRegex = !search.options.useRegex))
                            }

                            SearchTogglePill(
                                label = "Sel",
                                active = search.isScopedToSelection,
                                colors = colors,
                            ) {
                                val enable = !search.isScopedToSelection
                                if (!state.setSearchInSelection(enable) && enable) {
                                    onStatus?.invoke("Select text first to find in selection")
                                } else {
                                    onStatus?.invoke(
                                        if (enable) "Find scoped to selection" else "Find in entire file"
                                    )
                                }
                            }
                        }
                    },
                )

                SearchIconButton(
                    icon = ArrowUpward,
                    contentDescription = "Previous match",
                    colors = colors,
                    enabled = search.matchCount > 0,
                ) {
                    state.findPrevious()
                }

                SearchIconButton(
                    icon = ArrowDownward,
                    contentDescription = "Next match",
                    colors = colors,
                    enabled = search.matchCount > 0,
                ) {
                    state.findNext()
                }

                SearchIconButton(
                    icon = CloseSmall,
                    contentDescription = "Close find bar",
                    colors = colors,
                    onClick = onClose,
                )
            }

            AnimatedVisibility(
                visible = search.error != null,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                Text(
                    text = search.error.orEmpty(),
                    color = colors.diagnosticError,
                    fontSize = 10.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 30.dp, end = 6.dp),
                )
            }

            AnimatedVisibility(
                visible = allowReplace && showReplace,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 30.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    SearchInputField(
                        state = replaceState,
                        placeholder = "Replace",
                        colors = colors,
                        fontFamily = fontFamily,
                        imeAction = ImeAction.Done,
                        onImeAction = {
                            if (search.activeMatch != null && state.replaceCurrent(replaceState.text.toString())) {
                                onStatus?.invoke("Replaced match")
                            }
                        },
                        modifier = Modifier.weight(1f),
                    )

                    SearchActionButton(
                        label = "Replace",
                        colors = colors,
                        enabled = search.activeMatch != null,
                    ) {
                        if (state.replaceCurrent(replaceState.text.toString())) {
                            onStatus?.invoke("Replaced match")
                        }
                    }

                    SearchActionButton(
                        label = "All",
                        colors = colors,
                        enabled = search.matchCount > 0,
                    ) {
                        val n = state.replaceAll(replaceState.text.toString())
                        if (n > 0) onStatus?.invoke("Replaced $n matches")
                    }
                }
            }
        }
        HorizontalDivider(color = colors.gutterDivider, thickness = 1.dp)
    }
}

@Composable
private fun SearchInputField(
    state: TextFieldState,
    placeholder: String,
    colors: EditorColors,
    fontFamily: FontFamily,
    imeAction: ImeAction,
    onImeAction: () -> Unit,
    modifier: Modifier = Modifier,
    trailingContent: (@Composable () -> Unit)? = null,
) {
    BasicTextField(
        state = state,
        lineLimits = TextFieldLineLimits.SingleLine,
        cursorBrush = SolidColor(colors.cursor),
        textStyle = TextStyle(
            color = colors.text,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            fontFamily = fontFamily,
        ),
        keyboardOptions = KeyboardOptions(imeAction = imeAction),
        onKeyboardAction = { onImeAction() },
        modifier = modifier
            .height(28.dp)
            .background(colors.background, RoundedCornerShape(6.dp))
            .border(1.dp, colors.gutterDivider, RoundedCornerShape(6.dp)),
        decorator = { innerTextField ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (state.text.isEmpty()) {
                        Text(
                            text = placeholder,
                            color = colors.gutterText,
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                            fontFamily = fontFamily,
                            maxLines = 1,
                        )
                    }
                    innerTextField()
                }
                trailingContent?.invoke()
            }
        },
    )
}

@Composable
private fun SearchIconButton(
    icon: ImageVector,
    contentDescription: String,
    colors: EditorColors,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(28.dp)
            .clip(RoundedCornerShape(6.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (enabled) colors.text else colors.gutterText.copy(alpha = 0.35f),
            modifier = Modifier.size(16.dp),
        )
    }
}

@Composable
private fun SearchTogglePill(
    label: String,
    active: Boolean,
    colors: EditorColors,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .height(20.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(if (active) colors.popupSelectedBg else Color.Transparent)
            .border(
                width = 1.dp,
                color = if (active) colors.linkColor.copy(alpha = 0.45f) else Color.Transparent,
                shape = RoundedCornerShape(4.dp),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = if (active) colors.linkColor else colors.gutterText,
            fontSize = 10.sp,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
        )
    }
}

@Composable
private fun SearchActionButton(
    label: String,
    colors: EditorColors,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .height(28.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(colors.background.copy(alpha = 0.5f))
            .border(1.dp, colors.gutterDivider.copy(alpha = 0.6f), RoundedCornerShape(6.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = if (enabled) colors.text else colors.gutterText.copy(alpha = 0.4f),
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
        )
    }
}
