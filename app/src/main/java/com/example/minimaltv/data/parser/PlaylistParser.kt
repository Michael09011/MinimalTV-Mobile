package com.example.minimaltv.data.parser

import com.example.minimaltv.data.model.Channel
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.net.URI
import java.text.Normalizer
import java.util.Locale
import java.util.UUID

data class StreamOption(val name: String, val quality: String, val url: String, val type: String)

data class PlaylistParseResult(val channels: List<Channel>, val failed: Int, val epgUrl: String? = null)

object PlaylistParser {
    private val hlsTypes = setOf("hls", "m3u8", "application/vnd.apple.mpegurl", "application/x-mpegurl")

    fun parse(content: String, playlistId: String, baseUrl: String? = null): PlaylistParseResult {
        val text = content.trim().removePrefix("\uFEFF").trim()
        if (!text.startsWith("{") && !text.startsWith("[")) {
            val channels = M3uParser.parse(text, playlistId, baseUrl)
            require(channels.isNotEmpty()) { "No valid playlist channels" }
            return PlaylistParseResult(channels, 0, M3uParser.epgUrl(text, baseUrl))
        }

        val tokenizer = JSONTokener(text)
        val payload = tokenizer.nextValue()
        require(tokenizer.nextClean() == '\u0000') { "Unexpected data after JSON" }
        val root = payload as? JSONObject
        val entries = (payload as? JSONArray) ?: root?.optJSONArray("channels")
            ?: error("Missing channels array")
        val categories = root?.optJSONArray("categories").objects()
            .mapNotNull { row -> row.text("id").takeIf { it.isNotEmpty() }?.let { it to row.text("name") } }
            .toMap()
        val channels = entries.objects().mapNotNull { row ->
            val name = row.text("name", "title", "tvg_name")
            if (name.isBlank()) return@mapNotNull null
            val metadata = !row.has("stream_url") && !row.has("stream_type") &&
                !row.has("category_id") && row.text("url", "file", "link", "stream").isEmpty() &&
                (root?.has("updated") == true || row.has("channels") || row.has("quality") ||
                    row.has("number") || row.has("epg"))
            val number = row.text("number")
            val tvgId = row.text("epg", "tvg_id", "tvgId")
            val identity = row.text("id").ifEmpty { number.ifEmpty { "$name/$tvgId" } }
            Channel(
                id = id(playlistId, "json_$identity"),
                playlistId = playlistId,
                name = name,
                thumbnail = httpUrl(row.text("logo", "tvg_logo", "icon"), baseUrl),
                category = categories[row.text("category_id")]?.takeIf { it.isNotEmpty() }
                    ?: row.text("category", "group", "groupTitle").ifEmpty { "기타" },
                streamUrl = httpUrl(row.text("stream_url", "url", "file", "link", "stream"), baseUrl).orEmpty(),
                streamType = row.text("stream_type", "streamType").lowercase(Locale.ROOT)
                    .let { if (it in hlsTypes) "hls" else it },
                tvgId = tvgId,
                tvgName = row.text("tvg_name", "tvgName"),
                number = number,
                country = row.text("country"),
                description = row.text("description"),
                live = row.opt("live") as? Boolean,
                featured = row.opt("featured") as? Boolean,
                sourceFormat = if (metadata) "metadata" else "json",
                aliasesJson = if (metadata) aliases(row, name).toString() else ""
            )
        }.distinctBy { it.id }
        require(channels.isNotEmpty()) { "No valid playlist channels" }
        return PlaylistParseResult(channels, entries.length() - channels.size,
            root?.text("epg_url", "epgUrl", "xmltv_url")?.let { httpUrl(it, baseUrl) })
    }

    private fun aliases(row: JSONObject, name: String): JSONArray {
        val result = JSONArray()
        fun add(value: Any?, quality: String) {
            val names = if (value is JSONArray) (0 until value.length()).map { value.opt(it) } else listOf(value)
            names.filterIsInstance<String>().filter { it.isNotBlank() }.forEach {
                result.put(JSONObject().put("name", it).put("quality", quality))
            }
        }
        row.optJSONObject("quality")?.let { quality ->
            quality.keys().forEach { label -> add(quality.opt(label), label) }
        }
        add(row.opt("channels"), "")
        add(name, "")
        return result
    }

    fun resolveMetadata(channels: List<Channel>, m3u: List<Channel>): List<Channel> {
        val byName = mutableMapOf<String, MutableList<Channel>>()
        for (channel in m3u) {
            for (name in setOf(normalized(channel.name), normalized(channel.tvgName)).filter { it.isNotEmpty() }) {
                byName.getOrPut(name) { mutableListOf() }.add(channel)
            }
        }
        return channels.map { channel ->
            val alternatives = linkedMapOf<String, StreamOption>()
            for (alias in JSONArray(channel.aliasesJson).objects()) {
                for (match in byName[normalized(alias.text("name"))].orEmpty()) {
                    alternatives.putIfAbsent(match.streamUrl, StreamOption(
                        match.name, alias.text("quality"), match.streamUrl, match.streamType
                    ))
                }
            }
            val options = JSONArray()
            alternatives.values.forEach {
                options.put(JSONObject().put("name", it.name).put("quality", it.quality)
                    .put("url", it.url).put("type", it.type))
            }
            val primary = alternatives.values.firstOrNull()
            channel.copy(streamUrl = primary?.url.orEmpty(), streamType = primary?.type.orEmpty(),
                alternativesJson = options.toString())
        }
    }

    fun alternatives(channel: Channel): List<StreamOption> =
        if (channel.alternativesJson.isEmpty()) emptyList() else JSONArray(channel.alternativesJson).objects().map {
            StreamOption(it.text("name"), it.text("quality"), it.text("url"), it.text("type"))
        }

    internal fun id(playlistId: String, key: String): String =
        UUID.nameUUIDFromBytes("${playlistId}_$key".toByteArray()).toString()

    internal fun httpUrl(input: String, base: String? = null): String? = runCatching {
        val raw = input.trim()
        require(raw.isNotEmpty() && raw.none { it.isISOControl() })
        val candidate = URI(raw)
        val resolved = if (candidate.isAbsolute) candidate else URI(requireNotNull(base)).resolve(candidate)
        require(resolved.scheme?.lowercase(Locale.ROOT) in setOf("http", "https") && resolved.host != null)
        resolved.toString()
    }.getOrNull()

    private fun normalized(name: String): String = Normalizer.normalize(name, Normalizer.Form.NFKC)
        .lowercase(Locale.ROOT).replace(Regex("[◉●○]"), "").replace(Regex("\\s+"), " ").trim()

    private fun JSONArray?.objects(): List<JSONObject> =
        if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }

    private fun JSONObject.text(vararg keys: String): String = keys.firstNotNullOfOrNull { key ->
        when (val value = opt(key)) {
            is String -> value.trim().takeIf { it.isNotEmpty() }
            is Number -> value.toString()
            else -> null
        }
    }.orEmpty()
}
