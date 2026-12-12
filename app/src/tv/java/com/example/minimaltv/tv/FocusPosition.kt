package com.example.minimaltv.tv

/** Stable-ID restoration first; preserve the nearest old position if that row was removed. */
internal fun rowIndex(id: String?, ids: List<String>, fallback: Int = 0): Int {
    if (ids.isEmpty()) return -1
    val first = ids.indexOf(id)
    return if (first >= 0) first else fallback.coerceIn(ids.indices)
}

/** Adjacent channel in the source that opened playback; wrap at its edges. */
internal fun adjacentChannelIndex(currentId: String?, ids: List<String>, direction: Int): Int {
    val current = ids.indexOf(currentId)
    if (current < 0 || ids.size < 2 || (direction != -1 && direction != 1)) return -1
    return (current + direction + ids.size) % ids.size
}
