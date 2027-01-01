package com.itsvks.haumea.editor.internal.overlay

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.itsvks.haumea.editor.vim.VimMode
import com.itsvks.haumea.editor.vim.VimUiState
import com.itsvks.haumea.style.EditorColors

@Composable
internal fun VimCommandBar(
    vimState: VimUiState,
    colors: EditorColors,
    fontFamily: FontFamily,
    modifier: Modifier = Modifier,
) {
    if (!vimState.mode.isCommandLine) return

    val prefixColor = when (vimState.mode) {
        VimMode.SearchForward, VimMode.SearchBackward -> colors.diagnosticWarning
        else -> colors.linkColor
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.popupBg),
    ) {
        HorizontalDivider(color = colors.popupBorder, thickness = 1.dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = vimState.commandPrefix,
                color = prefixColor,
                fontFamily = fontFamily,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = vimState.commandText,
                color = colors.popupText,
                fontFamily = fontFamily,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Clip,
            )
            Spacer(Modifier.width(1.dp))
            Box(
                modifier = Modifier
                    .width(7.dp)
                    .height(15.dp)
                    .background(colors.cursor.copy(alpha = 0.75f)),
            )
        }
    }
}
