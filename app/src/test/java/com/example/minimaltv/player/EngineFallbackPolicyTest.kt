package com.example.minimaltv.player

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EngineFallbackPolicyTest {
    @Test fun alternateEngineIsOnlyTriedOnceForPlaybackCompatibilityErrors() {
        assertTrue(maySwitchPlaybackEngine(true, false, false, true, false))
        assertTrue(maySwitchPlaybackEngine(true, false, true, false, false))
        assertFalse(maySwitchPlaybackEngine(true, true, true, true, false))
        assertFalse(maySwitchPlaybackEngine(false, false, true, true, false))
    }

    @Test fun networkAndHttpFailuresDoNotSwitchEngine() {
        assertFalse(maySwitchPlaybackEngine(true, false, false, false, false))
        assertFalse(maySwitchPlaybackEngine(true, false, true, false, true))
        assertFalse(maySwitchPlaybackEngine(true, false, false, true, true))
    }
}
