package com.itsvks.haumea.native

@JvmInline
internal value class SyntaxTree(val ptr: Long) {

    val isValid: Boolean get() = ptr != 0L

    fun free() {
        SyntaxEngine.freeTree(ptr)
    }

    companion object {
        val Invalid = SyntaxTree(0L)
    }
}
