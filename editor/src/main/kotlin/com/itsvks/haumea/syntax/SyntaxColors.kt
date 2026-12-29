package com.itsvks.haumea.syntax

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

@Immutable
data class SyntaxColors(
    val keyword: Color,
    val string: Color,
    val comment: Color,
    val number: Color,
    val constant: Color,
    val type: Color,
    val function: Color,
    val property: Color,
    val variable: Color,
    val operator: Color,
    val punctuation: Color,
    val attribute: Color,
    val escape: Color,
    val namespace: Color,
) {
    companion object {
        fun dark() = SyntaxColors(
            keyword = Color(0xFFCF8E6D),
            string = Color(0xFF6AAB73),
            comment = Color(0xFF7A7E85),
            number = Color(0xFF2AACB8),
            constant = Color(0xFFCF8E6D),
            type = Color(0xFF6FAFBD),
            function = Color(0xFF56A8F5),
            property = Color(0xFFC77DBB),
            variable = Color(0xFFBCBEC4),
            operator = Color(0xFFBCBEC4),
            punctuation = Color(0xFF9AA0A6),
            attribute = Color(0xFFB3AE60),
            escape = Color(0xFFCF8E6D),
            namespace = Color(0xFFA5C261),
        )

        fun light() = SyntaxColors(
            keyword = Color(0xFF0033B3),
            string = Color(0xFF067D17),
            comment = Color(0xFF8C8C8C),
            number = Color(0xFF1750EB),
            constant = Color(0xFF0033B3),
            type = Color(0xFF00627A),
            function = Color(0xFF00627A),
            property = Color(0xFF871094),
            variable = Color(0xFF080808),
            operator = Color(0xFF080808),
            punctuation = Color(0xFF5F6368),
            attribute = Color(0xFF9E880D),
            escape = Color(0xFF0037A6),
            namespace = Color(0xFF00627A),
        )
    }
}
