package com.example.minimaltv.tv

import android.content.ComponentName
import android.content.ContentProviderOperation
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.media.tv.TvContract
import android.media.tv.TvContract.Channels
import android.net.Uri
import com.example.minimaltv.data.model.Channel

/** Publish channel metadata to this TV input only; stream URLs stay in Minimal TV. */
internal class LiveInputChannels(private val context: Context) {
    private val resolver = context.contentResolver
    private val inputId = TvContract.buildInputId(ComponentName(context, MinimalLiveInputService::class.java))

    fun synchronize(channels: List<Channel>) {
        val old = resolver.query(
            TvContract.buildChannelsUriForInput(inputId),
            arrayOf(Channels._ID, Channels.COLUMN_INTERNAL_PROVIDER_DATA), null, null, null
        )?.use { rows ->
            val records = mutableListOf<Pair<Long, String?>>()
            while (rows.moveToNext()) {
                records.add(rows.getLong(0) to rows.getBlob(1)?.toString(Charsets.UTF_8))
            }
            records
        } ?: error("TV channel provider unavailable")

        val retained = mutableSetOf<Long>()
        val byId = old.filter { it.second != null }.associate { (row, id) -> id to row }
        val operations = arrayListOf<ContentProviderOperation>()
        channels.forEachIndexed { index, channel ->
            val values = ContentValues().apply {
                put(Channels.COLUMN_INPUT_ID, inputId)
                put(Channels.COLUMN_DISPLAY_NUMBER, (index + 1).toString())
                put(Channels.COLUMN_DISPLAY_NAME, channel.name.take(160))
                put(Channels.COLUMN_TYPE, Channels.TYPE_OTHER)
                put(Channels.COLUMN_SERVICE_TYPE, Channels.SERVICE_TYPE_AUDIO_VIDEO)
                put(Channels.COLUMN_INTERNAL_PROVIDER_DATA, channel.id.toByteArray(Charsets.UTF_8))
            }
            val row = byId[channel.id]
            if (row != null) {
                retained += row
                operations += ContentProviderOperation.newUpdate(TvContract.buildChannelUri(row))
                    .withValues(values).build()
            } else {
                operations += ContentProviderOperation.newInsert(Channels.CONTENT_URI)
                    .withValues(values).build()
            }
        }
        (old.map { it.first }.toSet() - retained).forEach { row ->
            operations += ContentProviderOperation.newDelete(TvContract.buildChannelUri(row)).build()
        }
        if (operations.isNotEmpty()) resolver.applyBatch(TvContract.AUTHORITY, operations)
    }

    fun channelId(uri: Uri): String? {
        if (uri.scheme != "content" || uri.authority != TvContract.AUTHORITY ||
            uri.pathSegments.firstOrNull() != "channel" || uri.pathSegments.size != 2) return null
        val row = uri.lastPathSegment?.toLongOrNull() ?: return null
        return resolver.query(
            ContentUris.withAppendedId(Channels.CONTENT_URI, row),
            arrayOf(Channels.COLUMN_INPUT_ID, Channels.COLUMN_INTERNAL_PROVIDER_DATA), null, null, null
        )?.use { result ->
            if (result.moveToFirst() && result.getString(0) == inputId) {
                result.getBlob(1)?.toString(Charsets.UTF_8)
            } else null
        }
    }

    companion object {
        const val MAX_CHANNELS = 150
        fun isPlayable(channel: Channel): Boolean {
            val uri = Uri.parse(channel.streamUrl)
            return (uri.scheme == "https" || uri.scheme == "http") && !uri.host.isNullOrEmpty()
        }
    }
}
