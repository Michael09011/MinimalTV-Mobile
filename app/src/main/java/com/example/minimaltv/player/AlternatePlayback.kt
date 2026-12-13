package com.example.minimaltv.player

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.annotation.OptIn
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import org.videolan.libvlc.LibVLC
import org.videolan.libvlc.Media
import org.videolan.libvlc.MediaPlayer
import kotlin.math.roundToInt

private const val SETTINGS = "minimal_tv_settings"
internal fun tvPrefersVlc(context: Context): Boolean =
    context.getSharedPreferences(SETTINGS, Context.MODE_PRIVATE).getBoolean("tv_vlc_first", false)
internal fun setTvPrefersVlc(context: Context, preferred: Boolean) {
    context.getSharedPreferences(SETTINGS, Context.MODE_PRIVATE).edit()
        .putBoolean("tv_vlc_first", preferred).apply()
}
internal fun alternateEngineEnabled(context: Context): Boolean =
    context.getSharedPreferences(SETTINGS, Context.MODE_PRIVATE).getBoolean("alternate_engine", true)
internal fun setAlternateEngineEnabled(context: Context, enabled: Boolean) {
    context.getSharedPreferences(SETTINGS, Context.MODE_PRIVATE).edit()
        .putBoolean("alternate_engine", enabled).apply()
}

@OptIn(UnstableApi::class)
internal fun shouldSwitchToVlc(context: Context, error: PlaybackException, tried: Boolean): Boolean {
    val chain = generateSequence<Throwable>(error) { t -> t.cause?.takeIf { it !== t } }.take(12).toList()
    val decoderFailure = error.errorCode in setOf(
        PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
        PlaybackException.ERROR_CODE_DECODING_FAILED
    )
    val queueFailure = error.errorCode == PlaybackException.ERROR_CODE_IO_UNSPECIFIED &&
        chain.filterIsInstance<IllegalArgumentException>().any { t ->
            t.stackTrace.any { it.className.endsWith(".H265Reader\$SampleReader") } &&
                t.stackTrace.any { it.className.endsWith(".SampleQueue") && it.methodName == "commitSample" }
        }
    return maySwitchPlaybackEngine(
        alternateEngineEnabled(context), tried, decoderFailure, queueFailure,
        chain.any { it is HttpDataSource.InvalidResponseCodeException }
    )
}

internal enum class AlternateState { BUFFERING, PLAYING, VIDEO, PAUSED, ERROR }

/** Main-thread owner of one native player. No second stream runs alongside Media3. */
internal class AlternatePlayer(context: Context) {
    private val app = context.applicationContext
    private val handler = Handler(Looper.getMainLooper())
    private var lib: LibVLC? = null
    private var player: MediaPlayer? = null
    private var surface: Surface? = null
    private var holder: SurfaceHolder? = null
    private var width = 0
    private var height = 0
    private var request: Request? = null
    private var volume = 1f
    private var videoSeen = false
    private var startup: Runnable? = null
    private data class Request(val uri: Uri, val preferHardware: Boolean, val referer: String,
        val userAgent: String, val onLiveChanged: (Boolean) -> Unit, val event: (AlternateState) -> Unit)

    fun play(url: String, preferHardware: Boolean, referer: String = "", userAgent: String = "",
        onLiveChanged: (Boolean) -> Unit = {}, event: (AlternateState) -> Unit) {
        stopNative()
        val uri = Uri.parse(url)
        if ((uri.scheme != "https" && uri.scheme != "http") || uri.host.isNullOrBlank()) {
            request = null
            event(AlternateState.ERROR)
            return
        }
        request = Request(uri, preferHardware, referer, userAgent, onLiveChanged, event)
        event(AlternateState.BUFFERING)
        startIfReady()
    }

    fun surfaceView(context: Context) = SurfaceView(context).apply {
        holder.addCallback(object : SurfaceHolder.Callback {
            override fun surfaceCreated(h: SurfaceHolder) = bind(h.surface, h.surfaceFrame.width(), h.surfaceFrame.height(), h)
            override fun surfaceChanged(h: SurfaceHolder, format: Int, width: Int, height: Int) =
                bind(h.surface, width, height, h)
            override fun surfaceDestroyed(h: SurfaceHolder) {
                if (this@AlternatePlayer.holder === h) bind(null)
            }
        })
    }

    fun bind(target: Surface?, w: Int = width, h: Int = height, owner: SurfaceHolder? = null) {
        if (surface !== target) {
            stopNative()
            surface = target
        }
        holder = owner
        width = w
        height = h
        if (target != null) {
            if (width > 0 && height > 0) player?.getVLCVout()?.setWindowSize(width, height)
            startIfReady()
        }
    }

    private fun startIfReady() {
        val wanted = request ?: return
        val target = surface?.takeIf { it.isValid } ?: return
        if (player != null) return
        try {
            val core = LibVLC(app, arrayListOf("--network-caching=4000")).also { lib = it }
            val instance = MediaPlayer(core).also { player = it }
            instance.getVLCVout().setVideoSurface(target, holder)
            instance.getVLCVout().attachViews()
            if (width > 0 && height > 0) instance.getVLCVout().setWindowSize(width, height)
            Media(core, wanted.uri).let { media ->
                try {
                    media.setHWDecoderEnabled(wanted.preferHardware, false)
                    if (wanted.referer.isNotEmpty()) media.addOption(":http-referrer=${wanted.referer}")
                    if (wanted.userAgent.isNotEmpty()) media.addOption(":http-user-agent=${wanted.userAgent}")
                    instance.setMedia(media)
                } finally {
                    media.release()
                }
            }
            var reportedLive = false
            var firstVideoAt = 0L
            instance.setEventListener { event ->
                if (player === instance && request === wanted) {
                    when (event.type) {
                        MediaPlayer.Event.Vout -> if (event.voutCount > 0) {
                            videoSeen = true
                            if (firstVideoAt == 0L) firstVideoAt = android.os.SystemClock.elapsedRealtime()
                            cancelDeadline()
                            wanted.event(AlternateState.VIDEO)
                        }
                        MediaPlayer.Event.Playing -> wanted.event(AlternateState.PLAYING)
                        MediaPlayer.Event.Paused -> wanted.event(AlternateState.PAUSED)
                        MediaPlayer.Event.Buffering -> if (event.buffering < 100f && !videoSeen)
                            wanted.event(AlternateState.BUFFERING)
                        MediaPlayer.Event.EncounteredError, MediaPlayer.Event.EndReached -> failed(wanted)
                    }
                    if (player === instance && videoSeen && (event.type == MediaPlayer.Event.TimeChanged ||
                            event.type == MediaPlayer.Event.LengthChanged || event.type == MediaPlayer.Event.SeekableChanged)) {
                        val live = likelyVlcLive(
                            android.os.SystemClock.elapsedRealtime() - firstVideoAt,
                            instance.length, instance.isSeekable
                        )
                        if (live != reportedLive) {
                            reportedLive = live
                            wanted.onLiveChanged(live)
                        }
                    }
                }
            }
            startup = Runnable { if (player === instance && !videoSeen) failed(wanted) }
                .also { handler.postDelayed(it, 30_000L) }
            instance.play()
            instance.setVolume((volume * 100).roundToInt())
        } catch (_: RuntimeException) {
            failed(wanted)
        } catch (_: LinkageError) {
            failed(wanted)
        }
    }

    private fun failed(wanted: Request) {
        request = null
        stopNative()
        wanted.event(AlternateState.ERROR)
    }

    fun setVolume(value: Float) {
        volume = value.coerceIn(0f, 1f)
        player?.setVolume((volume * 100).roundToInt())
    }
    fun pause() { player?.pause() }
    fun resume() { if (player != null) player?.play() else startIfReady() }
    fun clear() {
        request = null
        stopNative()
    }
    private fun cancelDeadline() {
        startup?.let { handler.removeCallbacks(it) }
        startup = null
    }
    private fun stopNative() {
        cancelDeadline()
        videoSeen = false
        val old = player
        val core = lib
        player = null
        lib = null
        if (old != null) {
            runCatching { old.setEventListener(null) }
            runCatching { old.stop() }
            runCatching { old.getVLCVout().detachViews() }
            runCatching { old.release() }
        }
        if (core != null) runCatching { core.release() }
    }
}
