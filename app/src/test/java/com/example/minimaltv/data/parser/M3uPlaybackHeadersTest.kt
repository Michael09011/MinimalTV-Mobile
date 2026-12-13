package com.example.minimaltv.data.parser

import org.junit.Assert.assertEquals
import org.junit.Test

class M3uPlaybackHeadersTest {
    @Test fun streamOptionsAreScopedToOneChannel() {
        val rows = M3uParser.parse("""
            #EXTM3U
            #EXTINF:-1,First
            #EXTVLCOPT:http-referrer=https://example.test/watch
            #EXTVLCOPT:http-user-agent=Example Player/1
            https://example.test/one.m3u8
            #EXTINF:-1,Second
            https://example.test/two.m3u8
        """.trimIndent(), "test")
        assertEquals(2, rows.size)
        assertEquals("https://example.test/watch", rows[0].httpReferer)
        assertEquals("Example Player/1", rows[0].httpUserAgent)
        assertEquals("", rows[1].httpReferer)
        assertEquals("", rows[1].httpUserAgent)
    }

    @Test fun unsupportedOrUnsafeOptionsAreNotStored() {
        val row = M3uParser.parse("""
            #EXTM3U
            #EXTINF:-1,Test
            #EXTVLCOPT:http-referrer=https://name:pass@example.test/
            #EXTVLCOPT:http-user-agent=bad	value
            #EXTVLCOPT:http-cookie=ignored
            https://example.test/one.m3u8
        """.trimIndent(), "test").single()
        assertEquals("", row.httpReferer)
        assertEquals("", row.httpUserAgent)
    }
}
