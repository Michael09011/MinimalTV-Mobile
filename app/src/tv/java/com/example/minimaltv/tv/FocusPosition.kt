package com.example.minimaltv.tv

/** Stable-ID restoration first; preserve the nearest old position if that row was removed. */
internal fun rowIndex(id: String?, ids: List<String>, fallback: Int = 0): Int {
    if (ids.isEmpty()) return -1
    val first = ids.indexOf(id)
    return if (first >= 0) first else fallback.coerceIn(ids.indices)
}
