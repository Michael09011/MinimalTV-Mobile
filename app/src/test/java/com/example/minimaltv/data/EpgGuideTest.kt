package com.example.minimaltv.data

import com.example.minimaltv.data.model.Channel
import com.example.minimaltv.data.model.EpgProgram
import com.example.minimaltv.data.parser.EpgParser
import com.example.minimaltv.data.parser.EpgSchedule
import com.example.minimaltv.data.parser.M3uParser
import org.junit.Assert.*
import org.junit.Test

class EpgGuideTest {
    private val channel = Channel(id = "test", playlistId = "playlist", name = "Example HD",
        category = "", streamUrl = "https://example.org/live")
    private val first = EpgProgram("one", "First", 100, 200)
    private val second = EpgProgram("one", "Second", 200, 300)

    @Test fun exactIdWinsAndBoundaryStartsNextShow() {
        val guide = EpgGuide(EpgSchedule(mapOf("two" to setOf("Example HD")), listOf(first, second)))
        val explicit = channel.copy(tvgId = "one")
        assertEquals(ChannelGuide(first, second, 0.5f), guide.lookup(explicit, 150))
        assertEquals(ChannelGuide(second, null, 0f), guide.lookup(explicit, 200))
        assertNull(guide.lookup(explicit, 300))
    }

    @Test fun qualitySuffixRequiresUniqueBroadcaster() {
        val single = EpgGuide(EpgSchedule(mapOf("one" to setOf("Ｅｘａｍｐｌｅ")), listOf(first)))
        assertEquals(first, single.lookup(channel, 150)?.current)
        val ambiguous = EpgGuide(EpgSchedule(
            mapOf("one" to setOf("Example"), "two" to setOf("Example SD")), listOf(first)
        ))
        assertNull(ambiguous.lookup(channel, 150))
    }

    @Test fun xmltvTimestampsRespectOffsetsAndRejectInvalidDates() {
        val utc = EpgParser.time("20261203010000 Z")
        assertNotNull(utc)
        assertEquals(utc, EpgParser.time("20261203100000 +0900"))
        assertEquals(utc, EpgParser.time("20261203100000 +09:00"))
        assertEquals(utc, EpgParser.time("20261203010000"))
        assertNull(EpgParser.time("20260230010000 +0900"))
    }

    @Test fun m3uGuideHeaderResolvesRelativeHttpAddress() {
        assertEquals("https://example.org/feeds/guide.xml.gz",
            M3uParser.epgUrl("#EXTM3U x-tvg-url=\"guide.xml.gz\"", "https://example.org/feeds/list.m3u"))
        assertNull(M3uParser.epgUrl("#EXTM3U url-tvg=\"file:///guide.xml\"", null))
    }
}
