package com.example.minimaltv.data

import androidx.room.withTransaction
import com.example.minimaltv.data.local.AppDatabase
import com.example.minimaltv.data.model.Channel
import com.example.minimaltv.data.model.Playlist
import com.example.minimaltv.data.model.PlaylistType
import com.example.minimaltv.data.parser.PlaylistParser
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

class PlaylistRepository(private val db: AppDatabase) {
    private val playlists = db.playlistDao()
    private val channels = db.channelDao()

    data class ImportSummary(val imported: Int, val failed: Int, val unmatched: Int, val unavailable: Int)

    fun readFile(input: InputStream): String = input.use { stream ->
        val data = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val size = stream.read(buffer)
            if (size < 0) break
            require(data.size() + size <= MAX_BYTES) { "Playlist exceeds the size limit" }
            data.write(buffer, 0, size)
        }
        data.toString(Charsets.UTF_8.name())
    }

    suspend fun addPlaylist(playlist: Playlist, content: String? = null): ImportSummary {
        val (text, base) = if (content == null) fetch(playlist.url) else content to null
        val parsed = PlaylistParser.parse(text, playlist.id, base)
        return db.withTransaction {
            val order = (playlists.getMaxOrder() ?: 0) + 1
            playlists.insertPlaylist(playlist.copy(
                epgUrl = playlist.epgUrl.trim().ifEmpty { parsed.epgUrl.orEmpty() },
                channelCount = parsed.channels.size,
                displayOrder = order
            ))
            channels.insertChannels(parsed.channels)
            rematchMetadata()
            summary(channels.getPlaylistSnapshot(playlist.id), parsed.failed)
        }
    }

    fun canRefresh(playlist: Playlist): Boolean =
        playlist.type != PlaylistType.LOCAL && PlaylistParser.httpUrl(playlist.url) != null

    suspend fun refresh(playlist: Playlist): ImportSummary? {
        if (!canRefresh(playlist)) return null
        val (text, base) = fetch(playlist.url)
        val parsed = PlaylistParser.parse(text, playlist.id, base)
        return db.withTransaction {
            val latest = playlists.getPlaylist(playlist.id) ?: return@withTransaction null
            if (latest.url != playlist.url) return@withTransaction null
            val stored = channels.getPlaylistSnapshot(playlist.id).associateBy { it.id }
            val updated = parsed.channels.map { channel ->
                val old = stored[channel.id]
                channel.copy(isFavorite = old?.isFavorite ?: false, lastWatched = old?.lastWatched ?: 0)
            }
            val changed = updated.size != stored.size || updated.any { next ->
                val old = stored[next.id]
                val normalized = if (old != null && next.sourceFormat == "metadata" && old.aliasesJson == next.aliasesJson) {
                    old.copy(streamUrl = "", streamType = next.streamType, alternativesJson = "")
                } else old
                normalized != next
            }
            if (changed) {
                channels.deleteChannelsByPlaylist(playlist.id)
                channels.insertChannels(updated)
                if (latest.channelCount != updated.size) playlists.insertPlaylist(latest.copy(channelCount = updated.size))
                rematchMetadata()
            }
            summary(channels.getPlaylistSnapshot(playlist.id), parsed.failed)
        }
    }

    suspend fun delete(playlist: Playlist) = db.withTransaction {
        playlists.deletePlaylistById(playlist.id)
        channels.deleteChannelsByPlaylist(playlist.id)
        rematchMetadata()
    }

    private suspend fun rematchMetadata() {
        val metadata = channels.getMetadataChannels()
        if (metadata.isEmpty()) return
        val resolved = PlaylistParser.resolveMetadata(metadata, channels.getM3uChannels())
        for ((previous, next) in metadata.zip(resolved)) {
            if (previous != next) channels.updateChannel(next)
        }
    }

    private fun summary(rows: List<Channel>, failed: Int) = ImportSummary(
        imported = rows.size,
        failed = failed,
        unmatched = rows.count { it.sourceFormat == "metadata" && it.streamUrl.isBlank() },
        unavailable = rows.count { it.streamUrl.isBlank() }
    )

    private fun fetch(input: String): Pair<String, String> {
        var url = requireNotNull(PlaylistParser.httpUrl(input)) { "An HTTP(S) URL is required" }
        repeat(6) {
            val connection = URL(url).openConnection() as HttpURLConnection
            try {
                connection.instanceFollowRedirects = false
                connection.connectTimeout = 10_000
                connection.readTimeout = 15_000
                val status = connection.responseCode
                if (status in setOf(301, 302, 303, 307, 308)) {
                    val location = connection.getHeaderField("Location").orEmpty()
                    url = requireNotNull(PlaylistParser.httpUrl(location, url)) { "Invalid redirect URL" }
                } else {
                    require(status in 200..299) { "HTTP $status" }
                    require(connection.contentLengthLong <= MAX_BYTES) { "Playlist exceeds the size limit" }
                    return readFile(connection.inputStream) to url
                }
            } finally {
                connection.disconnect()
            }
        }
        error("Too many redirects")
    }

    private companion object {
        const val MAX_BYTES = 32 * 1024 * 1024
    }
}
