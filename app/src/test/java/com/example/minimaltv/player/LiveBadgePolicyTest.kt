package com.example.minimaltv.player

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveBadgePolicyTest {
    @Test fun waitsForVideoAndDoesNotTreatFiniteOrSeekableMediaAsLive() {
        assertFalse(likelyVlcLive(0, 0, false))
        assertFalse(likelyVlcLive(2_000, 10_000, false))
        assertFalse(likelyVlcLive(2_000, 0, true))
        assertTrue(likelyVlcLive(2_000, -1, false))
    }

    @Test fun prefersExplicitMetadataAndLimitsHeuristicToHls() {
        assertFalse(showVlcLiveBadge(false, true, true, true))
        assertTrue(showVlcLiveBadge(true, false, false, false))
        assertTrue(showVlcLiveBadge(null, true, false, false))
        assertFalse(showVlcLiveBadge(null, false, false, true))
        assertTrue(showVlcLiveBadge(null, false, true, true))
    }
}
