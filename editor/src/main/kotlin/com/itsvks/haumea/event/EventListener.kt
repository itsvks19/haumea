package com.itsvks.haumea.event

fun interface EventListener {
    fun onEvent(event: Event)
}
