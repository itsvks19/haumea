package com.itsvks.haumea.style

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

@Immutable
data class CompletionKindColors(
    val function: Color,
    val type: Color,
    val `interface`: Color,
    val variable: Color,
    val keyword: Color,
    val constant: Color,
    val snippet: Color,
    val module: Color,
    val text: Color,
) {
    companion object {
        fun dark() = CompletionKindColors(
            function = Color(0xFF56A8F5),
            type = Color(0xFF6FAFBD),
            `interface` = Color(0xFF6AAB73),
            variable = Color(0xFFC77DBB),
            keyword = Color(0xFFCF8E6D),
            constant = Color(0xFF2AACB8),
            snippet = Color(0xFFB3AE60),
            module = Color(0xFFA5C261),
            text = Color(0xFF9AA0A6),
        )

        fun light() = CompletionKindColors(
            function = Color(0xFF0062D1),
            type = Color(0xFF0E6BA8),
            `interface` = Color(0xFF1F7A3E),
            variable = Color(0xFF871094),
            keyword = Color(0xFF0033B3),
            constant = Color(0xFF007A87),
            snippet = Color(0xFF7D6B00),
            module = Color(0xFF3E6B1E),
            text = Color(0xFF656D76),
        )
    }
}
