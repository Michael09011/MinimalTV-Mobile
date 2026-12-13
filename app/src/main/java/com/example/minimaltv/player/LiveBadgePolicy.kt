package com.example.minimaltv.player

// VLC doesn't expose Media3's isLive flag. Wait for playback metadata before inferring live.
internal fun likelyVlcLive(videoElapsedMs: Long, durationMs: Long, seekable: Boolean): Boolean =
    videoElapsedMs >= 2_000L && durationMs <= 0L && !seekable

internal fun showVlcLiveBadge(declaredLive: Boolean?, media3WasLive: Boolean, hls: Boolean, likelyLive: Boolean): Boolean =
    declaredLive ?: (media3WasLive || (hls && likelyLive))
