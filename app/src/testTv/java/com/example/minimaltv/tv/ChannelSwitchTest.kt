package com.example.minimaltv.tv

import org.junit.Assert.assertEquals
import org.junit.Test

class ChannelSwitchTest {
    private val channels = listOf("news", "music", "sports")

    @Test fun movesWithinSource() {
        assertEquals(0, adjacentChannelIndex("music", channels, -1))
        assertEquals(2, adjacentChannelIndex("music", channels, 1))
    }

    @Test fun wrapsAtSourceEdges() {
        assertEquals(2, adjacentChannelIndex("news", channels, -1))
        assertEquals(0, adjacentChannelIndex("sports", channels, 1))
    }

    @Test fun neverRetunesWhenThereIsNoValidNeighbor() {
        assertEquals(-1, adjacentChannelIndex("other", channels, 1))
        assertEquals(-1, adjacentChannelIndex("news", listOf("news"), 1))
        assertEquals(-1, adjacentChannelIndex(null, emptyList(), -1))
        assertEquals(-1, adjacentChannelIndex("news", channels, 0))
    }
}
