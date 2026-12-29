package com.itsvks.haumea.demo

import android.content.Context

internal object DemoSamples {
    fun readAsset(context: Context, path: String): String =
        context.assets.open(path).bufferedReader(Charsets.UTF_8).use { it.readText() }

    fun read(context: Context, path: String): String = readAsset(context, "samples/$path")

    fun rust(context: Context): String = read(context, "syntax.rs")
    fun toml(context: Context): String = read(context, "Cargo.toml")
    fun tomlHighlights(context: Context): String = readAsset(context, "queries/toml/highlights.scm")
    fun kotlin(context: Context): String = read(context, "Demo.kt")
    fun java(context: Context): String = read(context, "View.java")
    fun html(context: Context): String = read(context, "index.html")
    fun injections(context: Context): String = read(context, "injections.js")
    fun mergeBase(context: Context): String = read(context, "merge/base.rs")
    fun mergeOurs(context: Context): String = read(context, "merge/ours.rs")
    fun mergeTheirs(context: Context): String = read(context, "merge/theirs.rs")
}
