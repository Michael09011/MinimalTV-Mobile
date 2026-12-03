package com.example.minimaltv.data

import com.example.minimaltv.data.model.Channel
import com.example.minimaltv.data.parser.EpgParser
import com.example.minimaltv.data.parser.PlaylistParser
import org.junit.Assert.*
import org.junit.Assume.assumeNotNull
import org.junit.Test
import org.kxml2.io.KXmlParser
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.Instant
import java.util.zip.GZIPOutputStream

class EpgFeedTest {
    private val now = Instant.parse("2026-12-03T01:15:00Z").toEpochMilli()

    @Test fun xmlAndGzipGiveTheSameGuide() {
        val fixture = """
            <?xml version="1.0"?>
            <tv>
                <channel id="channel.test"><display-name>Fixture News</display-name></channel>
                <programme channel="channel.test" start="20261203100000 +0900" stop="20261203103000 +0900">
                    <title>Current</title><desc>Ignored</desc>
                </programme>
                <programme channel="channel.test" start="20261203103000 +0900" stop="20261203110000 +0900">
                    <title>Next</title>
                </programme>
                <programme channel="channel.test" start="invalid"><title>Invalid</title></programme>
            </tv>
        """.trimIndent().toByteArray()
        val compressed = ByteArrayOutputStream()
        GZIPOutputStream(compressed).use { it.write(fixture) }
        val plain = EpgParser.parse(fixture.inputStream(), now, KXmlParser()) {}
        assertEquals(plain, EpgParser.parse(compressed.toByteArray().inputStream(), now, KXmlParser()) {})
        val channel = Channel("c", "p", "Fixture News HD", category = "", streamUrl = "https://example.org/live")
        val guide = requireNotNull(EpgGuide(plain).lookup(channel, now))
        assertEquals("Current", guide.current?.title)
        assertEquals("Next", guide.next?.title)
        assertEquals(0.5f, guide.progress)
    }

    @Test fun malformedGuideFails() {
        assertThrows(Exception::class.java) {
            EpgParser.parse("<not-a-guide/>".byteInputStream(), now, KXmlParser()) {}
        }
        assertThrows(Exception::class.java) {
            EpgParser.parse(byteArrayOf(0x1f, 0x8b.toByte()).inputStream(), now, KXmlParser()) {}
        }
    }

    @Test fun importsBothPlaylistFormatsWithGuideMetadata() {
        val m3u = """
            #EXTM3U url-tvg="guide.xml"
            #EXTINF:-1 tvg-id="channel.test" tvg-name="Fixture News",Fixture HD
            stream.m3u8
        """.trimIndent()
        val json = """
            {"epg_url":"guide.xml","channels":[
                {"id":"one","name":"Fixture HD","tvg_id":"channel.test","tvg_name":"Fixture News","stream_url":"stream.m3u8"}
            ]}
        """.trimIndent()
        for (input in listOf(m3u, json)) {
            val playlist = PlaylistParser.parse(input, "playlist", "https://example.org/playlist")
            assertEquals("https://example.org/guide.xml", playlist.epgUrl)
            val channel = playlist.channels.single()
            assertEquals("channel.test", channel.tvgId)
            assertEquals("Fixture News", channel.tvgName)
            assertEquals("https://example.org/stream.m3u8", channel.streamUrl)
        }
    }

    @Test fun parsesOptionalExternalSample() {
        val samplePath = System.getenv("MINIMALTV_EPG_SAMPLE")
        assumeNotNull(samplePath)
        val time = System.currentTimeMillis()
        val schedule = File(requireNotNull(samplePath)).inputStream().use {
            EpgParser.parse(it, time, KXmlParser()) {}
        }
        val current = schedule.programs.first { it.startTime <= time && time < it.endTime }
        val channel = Channel("c", "p", "External", category = "", streamUrl = "https://example.org/live",
            tvgId = current.channelId)
        val mapped = requireNotNull(EpgGuide(schedule).lookup(channel, time))
        assertNotNull(mapped.current)
        assertTrue(mapped.progress in 0f..1f)
        println("External sample: ${schedule.names.size} channel IDs; ${schedule.programs.size} retained rows")
    }
}
