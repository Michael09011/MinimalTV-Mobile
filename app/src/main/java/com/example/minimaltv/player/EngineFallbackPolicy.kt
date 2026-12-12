package com.example.minimaltv.player

/** Based on exception types and frames, never raw log text or stream URLs. */
internal fun maySwitchPlaybackEngine(
    enabled: Boolean,
    alreadyTried: Boolean,
    decoderFailure: Boolean,
    hlsSampleQueueFailure: Boolean,
    httpFailure: Boolean
): Boolean = enabled && !alreadyTried && !httpFailure && (decoderFailure || hlsSampleQueueFailure)
