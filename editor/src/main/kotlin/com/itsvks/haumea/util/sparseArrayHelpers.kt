package com.itsvks.haumea.util

import android.util.SparseArray
import androidx.core.util.size

internal fun <T> copySparseOrNull(src: SparseArray<T>): SparseArray<T>? {
    val n = src.size
    if (n == 0) return null

    val copy = SparseArray<T>(n)
    for (i in 0 until n) {
        copy.put(src.keyAt(i), src.valueAt(i))
    }
    return copy
}

internal fun <T> restoreSparse(dst: SparseArray<T>, src: SparseArray<T>?) {
    dst.clear()
    if (src == null) return

    for (i in 0 until src.size) {
        dst.put(src.keyAt(i), src.valueAt(i))
    }
}
