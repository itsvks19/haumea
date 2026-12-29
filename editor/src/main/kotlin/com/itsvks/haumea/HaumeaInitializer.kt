package com.itsvks.haumea

import android.content.Context
import androidx.startup.Initializer

internal class HaumeaInitializer : Initializer<Unit> {

    @Volatile
    private var initialized = false

    override fun create(context: Context) {
        if (initialized) return

        synchronized(this) {
            Runtime.getRuntime().loadLibrary("haumea_editor")
            initialized = true
        }
    }

    override fun dependencies(): List<Class<out Initializer<*>?>?> = emptyList()
}
