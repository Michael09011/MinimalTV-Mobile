package com.example.minimaltv.player

import android.content.Context
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.LoadControl
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.datasource.DefaultDataSource

class ExoPlayerManager(private val context: Context) {
    private var player: ExoPlayer? = null

    fun initializePlayer(hardwareAcceleration: Boolean = true, loadControl: LoadControl? = null): ExoPlayer {
        val renderersFactory = DefaultRenderersFactory(context)
            .setEnableDecoderFallback(true)
            .setMediaCodecSelector { mimeType, secure, tunneling ->
                val codecs = MediaCodecSelector.DEFAULT.getDecoderInfos(mimeType, secure, tunneling)
                if (hardwareAcceleration) codecs.sortedByDescending { it.hardwareAccelerated }
                else codecs.sortedByDescending { it.softwareOnly }
            }
            .setExtensionRendererMode(
                if (hardwareAcceleration) DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER 
                else DefaultRenderersFactory.EXTENSION_RENDERER_MODE_OFF
            )

        return ExoPlayer.Builder(context, renderersFactory)
            .apply { if (loadControl != null) setLoadControl(loadControl) }
            .build()
            .also { player = it }
    }

    fun play(url: String, streamType: String = "") {
        if (url.isBlank()) return
        val isHls = streamType == "hls" || (streamType.isEmpty() &&
            Uri.parse(url).path?.endsWith(".m3u8", ignoreCase = true) == true)
        val uri = Uri.parse(url)
        val mediaItem = MediaItem.Builder()
            .setUri(uri)
            .setMimeType(if (isHls) MimeTypes.APPLICATION_M3U8 else null)
            .build()

        // HLS(.m3u8)를 위한 전용 소스 빌더 사용 (안정성 강화)
        val mediaSource = if (isHls) {
            HlsMediaSource.Factory(DefaultDataSource.Factory(context))
                .createMediaSource(mediaItem)
        } else {
            null
        }

        player?.let {
            if (mediaSource != null) it.setMediaSource(mediaSource)
            else it.setMediaItem(mediaItem)
            
            it.prepare()
            it.play()
        }
    }

    fun release() {
        player?.stop()
        player?.release()
        player = null
    }
}
