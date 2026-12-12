package com.example.minimaltv.player

import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

internal const val PLAYBACK_RETRY_LIMIT = 3

/** Higher delays for repeated failures; never retry a server throttling request immediately. */
internal fun retryDelayMs(attempt: Int, temporary: Boolean, status: Int?, retryAfterMs: Long?): Long? {
    if (attempt !in 0 until PLAYBACK_RETRY_LIMIT) return null
    if (status != null && status !in setOf(408, 429, 500, 502, 503, 504)) return null
    if (!temporary && status == null) return null
    // Do not hold a TV session open waiting minutes or ignore an explicit server cooldown.
    if (retryAfterMs != null && retryAfterMs > 120_000) return null
    val backoff = listOf(1_500L, 4_000L, 8_000L)[attempt]
    val throttleBackoff = if (status == 429) backoff + 8_500L else backoff
    return maxOf(throttleBackoff, retryAfterMs ?: 0L)
}

internal fun parseRetryAfterMs(value: String?, nowMs: Long): Long? {
    val header = value?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    if (header.all(Char::isDigit)) {
        return header.toLongOrNull()?.coerceAtMost(Long.MAX_VALUE / 1_000L)?.times(1_000L)
            ?: Long.MAX_VALUE
    }
    return try {
        (ZonedDateTime.parse(header, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli() - nowMs)
            .coerceAtLeast(0L)
    } catch (_: java.time.DateTimeException) {
        null
    }
}
