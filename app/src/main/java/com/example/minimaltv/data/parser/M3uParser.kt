package com.example.minimaltv.data.parser

import com.example.minimaltv.data.model.Channel

object M3uParser {
    private val extinf = Regex("""^#EXTINF:((?:[^",]|"[^"]*")*),(.*)$""")
    private val attribute = Regex("""([\w-]+)="([^"]*)"""")

    fun epgUrl(content: String, baseUrl: String?): String? {
        val header = content.lineSequence().firstOrNull()?.trim().orEmpty()
        if (!header.startsWith("#EXTM3U", ignoreCase = true)) return null
        return attribute.findAll(header)
            .filter { it.groupValues[1].lowercase() in setOf("url-tvg", "x-tvg-url") }
            .flatMap { it.groupValues[2].split(',').asSequence() }
            .firstNotNullOfOrNull { PlaylistParser.httpUrl(it, baseUrl) }
    }

    fun parse(content: String, playlistId: String, baseUrl: String? = null): List<Channel> {
        val channels = mutableListOf<Channel>()
        var name = ""
        var attributes = emptyMap<String, String>()
        var referer = ""
        var userAgent = ""
        val extended = content.startsWith("#EXTM3U", ignoreCase = true) ||
            content.lineSequence().any { it.trimStart().startsWith("#EXTINF:") }

        content.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.forEach { line ->
            if (line.startsWith("#EXTINF:")) {
                val match = extinf.matchEntire(line)
                name = match?.groupValues?.get(2)?.trim().orEmpty()
                attributes = attribute.findAll(match?.groupValues?.get(1).orEmpty())
                    .associate { it.groupValues[1].lowercase() to it.groupValues[2] }
            } else if (line.startsWith("#EXTVLCOPT:", ignoreCase = true)) {
                val option = line.substringAfter(':')
                val value = option.substringAfter('=', "").trim().removeSurrounding("\"")
                if (value.length <= 512 && value.none { it !in ' '..'~' }) {
                    when (option.substringBefore('=').trim().lowercase()) {
                        "http-referrer", "http-referer" ->
                            referer = PlaylistParser.httpUrl(value)
                                ?.takeIf { runCatching { java.net.URI(it).userInfo == null }.getOrDefault(false) }.orEmpty()
                        "http-user-agent" -> userAgent = value
                    }
                }
            } else if (!line.startsWith("#")) {
                val stream = PlaylistParser.httpUrl(line, if (extended) baseUrl else null)
                if (stream != null) {
                    channels.add(Channel(
                        id = PlaylistParser.id(playlistId, stream),
                        playlistId = playlistId,
                        name = name.ifBlank { stream },
                        thumbnail = PlaylistParser.httpUrl(attributes["tvg-logo"].orEmpty(), baseUrl),
                        category = attributes["group-title"].orEmpty().ifEmpty { "기타" },
                        streamUrl = stream,
                        tvgName = attributes["tvg-name"].orEmpty(),
                        tvgId = attributes["tvg-id"].orEmpty(),
                        sourceFormat = "m3u",
                        httpReferer = referer,
                        httpUserAgent = userAgent
                    ))
                }
                name = ""
                attributes = emptyMap()
                referer = ""
                userAgent = ""
            }
        }
        return channels.distinctBy { it.id }
    }
}
