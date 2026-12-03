package com.example.minimaltv.data.parser

import android.util.Xml
import com.example.minimaltv.data.model.EpgProgram
import org.xmlpull.v1.XmlPullParser
import java.io.BufferedInputStream
import java.io.InputStream
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import java.util.Locale
import java.util.zip.GZIPInputStream

data class EpgSchedule(val names: Map<String, Set<String>>, val programs: List<EpgProgram>)

object EpgParser {
    private val timestamp = Regex("""(\d{14})(?:\s*(Z|[+-]\d{2}:?\d{2}))?""")
    private val format = DateTimeFormatter.ofPattern("uuuuMMddHHmmss", Locale.ROOT)
        .withResolverStyle(ResolverStyle.STRICT)

    internal fun time(value: String?): Long? = runCatching {
        val parts = requireNotNull(timestamp.matchEntire(value.orEmpty().trim()))
        val offset = parts.groupValues[2].ifEmpty { "Z" }
        LocalDateTime.parse(parts.groupValues[1], format).toInstant(ZoneOffset.of(offset)).toEpochMilli()
    }.getOrNull()

    fun parse(input: InputStream, now: Long, checkActive: () -> Unit): EpgSchedule =
        parse(input, now, Xml.newPullParser(), checkActive)

    internal fun parse(input: InputStream, now: Long, parser: XmlPullParser, checkActive: () -> Unit): EpgSchedule {
        val buffered = BufferedInputStream(input)
        buffered.mark(2)
        val gzip = buffered.read() == 0x1f && buffered.read() == 0x8b
        buffered.reset()
        val stream = if (gzip) GZIPInputStream(buffered) else buffered
        return stream.use {
            parser.setInput(it, null)
            require(parser.nextTag() == XmlPullParser.START_TAG && parser.name == "tv")
            val names = mutableMapOf<String, MutableSet<String>>()
            val programs = mutableListOf<EpgProgram>()
            while (parser.next() != XmlPullParser.END_DOCUMENT) {
                checkActive()
                if (parser.eventType != XmlPullParser.START_TAG || parser.depth != 2) continue
                when (parser.name) {
                    "channel" -> {
                        val id = parser.getAttributeValue(null, "id").orEmpty()
                        if (id.isBlank()) continue
                        val aliases = names.getOrPut(id) { mutableSetOf() }
                        require(names.size <= 40_000)
                        while (parser.next() != XmlPullParser.END_DOCUMENT) {
                            if (parser.eventType == XmlPullParser.END_TAG && parser.depth == 2) break
                            checkActive()
                            if (parser.eventType == XmlPullParser.START_TAG && parser.depth == 3 &&
                                parser.name == "display-name" && aliases.size < 16
                            ) aliases.add(parser.nextText().trim().take(512))
                        }
                    }
                    "programme" -> {
                        val id = parser.getAttributeValue(null, "channel").orEmpty()
                        val start = time(parser.getAttributeValue(null, "start")) ?: continue
                        val stop = time(parser.getAttributeValue(null, "stop")) ?: continue
                        if (id.isBlank() || stop <= start || stop <= now || start > now + 86_400_000) continue
                        var title = ""
                        while (parser.next() != XmlPullParser.END_DOCUMENT) {
                            if (parser.eventType == XmlPullParser.END_TAG && parser.depth == 2) break
                            checkActive()
                            if (parser.eventType == XmlPullParser.START_TAG && parser.depth == 3 &&
                                parser.name == "title" && title.isEmpty()
                            ) title = parser.nextText().trim().take(512)
                        }
                        if (title.isNotEmpty()) programs.add(EpgProgram(id, title, start, stop))
                        require(programs.size <= 100_000)
                    }
                }
            }
            EpgSchedule(names, programs)
        }
    }
}
