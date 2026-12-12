package com.example.minimaltv.tv

import android.content.Context
import android.media.tv.TvInputManager
import android.media.tv.TvInputService
import android.net.Uri
import android.view.Surface
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.example.minimaltv.data.local.AppDatabase
import com.example.minimaltv.player.ExoPlayerManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MinimalLiveInputService : TvInputService() {
    override fun onCreateSession(inputId: String): Session = LiveSession(this)

    private class LiveSession(private val context: Context) : Session(context) {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        private val manager = ExoPlayerManager(context)
        private var engine: ExoPlayer? = null
        private var tuneJob: Job? = null
        private var surface: Surface? = null
        private var volume = 1f
        private var active = false

        override fun onTune(channelUri: Uri): Boolean {
            tuneJob?.cancel()
            active = false
            engine?.stop()
            notifyVideoUnavailable(TvInputManager.VIDEO_UNAVAILABLE_REASON_TUNING)
            tuneJob = scope.launch {
                try {
                    // Do not play unrated Internet streams through a restricted TV session.
                    val tv = context.getSystemService(TvInputManager::class.java)
                    val channel = if (tv?.isParentalControlsEnabled == true) null else withContext(Dispatchers.IO) {
                        val id = LiveInputChannels(context).channelId(channelUri)
                        id?.let { AppDatabase.getDatabase(context).channelDao().getChannel(it) }
                    }
                    if (channel == null || !LiveInputChannels.isPlayable(channel)) {
                        unavailable()
                        return@launch
                    }
                    val ready = engine ?: manager.initializePlayer().also {
                        engine = it
                        it.addListener(object : Player.Listener {
                            override fun onRenderedFirstFrame() {
                                if (active) notifyVideoAvailable()
                            }

                            override fun onPlayerError(error: PlaybackException) {
                                if (active) unavailable()
                            }
                        })
                    }
                    ready.setVideoSurface(surface)
                    ready.volume = volume
                    active = true
                    manager.play(channel.streamUrl, channel.streamType)
                    if (surface == null) ready.pause()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    unavailable()
                }
            }
            return true
        }

        private fun unavailable() {
            active = false
            notifyVideoUnavailable(TvInputManager.VIDEO_UNAVAILABLE_REASON_UNKNOWN)
        }

        override fun onSetSurface(surface: Surface?): Boolean {
            this.surface = surface
            engine?.apply {
                setVideoSurface(surface)
                if (surface == null) pause() else if (active) play()
            }
            return true
        }

        override fun onSetStreamVolume(volume: Float) {
            this.volume = volume.coerceIn(0f, 1f)
            engine?.volume = this.volume
        }

        override fun onSetCaptionEnabled(enabled: Boolean) = Unit

        override fun onRelease() {
            active = false
            scope.cancel()
            engine = null
            surface = null
            manager.release()
        }
    }
}
