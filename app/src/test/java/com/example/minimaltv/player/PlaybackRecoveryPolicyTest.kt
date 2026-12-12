package com.example.minimaltv.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlaybackRecoveryPolicyTest {
    @Test fun retriesTransientErrorsWithBoundedBackoff() {
        assertEquals(1_500L, retryDelayMs(0, true, null, null))
        assertEquals(4_000L, retryDelayMs(1, true, null, null))
        assertEquals(8_000L, retryDelayMs(2, true, 503, null))
        assertNull(retryDelayMs(3, true, null, null))
    }

    @Test fun honorsThrottleAndRefusesLongCooldowns() {
        assertEquals(10_000L, retryDelayMs(0, false, 429, null))
        assertEquals(35_000L, retryDelayMs(0, false, 429, 35_000L))
        assertNull(retryDelayMs(0, false, 429, 121_000L))
        assertNull(retryDelayMs(0, true, 403, null))
        assertNull(retryDelayMs(0, false, null, null))
    }

    @Test fun parsesBothAllowedRetryAfterForms() {
        assertEquals(7_000L, parseRetryAfterMs("7", 0))
        assertEquals(9_000L, parseRetryAfterMs("Thu, 01 Jan 1970 00:00:10 GMT", 1_000L))
        assertEquals(0L, parseRetryAfterMs("Thu, 01 Jan 1970 00:00:10 GMT", 11_000L))
        assertNull(parseRetryAfterMs("bad", 0))
    }
}
