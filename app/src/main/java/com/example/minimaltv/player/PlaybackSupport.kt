package com.example.minimaltv.player

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import java.text.DateFormat
import java.util.Date

@OptIn(UnstableApi::class)
internal fun tvLoadControl(): DefaultLoadControl = DefaultLoadControl.Builder()
    .setBufferDurationsMs(30_000, 50_000, 2_500, 7_000)
    .setPrioritizeTimeOverSizeThresholds(false)
    .build()

@OptIn(UnstableApi::class)
internal fun mobileLoadControl(): DefaultLoadControl = DefaultLoadControl.Builder()
    .setBufferDurationsMs(20_000, 40_000, 2_500, 6_000)
    .setPrioritizeTimeOverSizeThresholds(false)
    .build()

internal class PlaybackRecovery {
    private val handler = Handler(Looper.getMainLooper())
    private var attempts = 0
    private val stable = Runnable { attempts = 0 }
    private var pending: Runnable? = null

    fun reset() {
        attempts = 0
        handler.removeCallbacks(stable)
        pending?.let(handler::removeCallbacks)
        pending = null
    }

    fun onIsPlayingChanged(playing: Boolean) {
        handler.removeCallbacks(stable)
        if (playing) handler.postDelayed(stable, 45_000L)
    }

    @OptIn(UnstableApi::class)
    fun afterError(error: PlaybackException, retry: () -> Unit): PlaybackRetryResult {
        handler.removeCallbacks(stable)
        pending?.let(handler::removeCallbacks)
        pending = null
        val http = generateSequence<Throwable>(error) { e -> e.cause?.takeIf { it !== e } }
            .take(12).filterIsInstance<HttpDataSource.InvalidResponseCodeException>().firstOrNull()
        val status = http?.responseCode
        val retryAfter = http?.headerFields?.entries
            ?.firstOrNull { it.key.equals("Retry-After", ignoreCase = true) }?.value?.firstOrNull()
        val temporary = error.errorCode in setOf(
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
            PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW
        )
        val delay = retryDelayMs(attempts, temporary, status, parseRetryAfterMs(retryAfter, System.currentTimeMillis()))
        if (delay == null) return PlaybackRetryResult(null, status, attempts)
        attempts++
        val task = Runnable { pending = null; retry() }
        pending = task
        handler.postDelayed(task, delay)
        return PlaybackRetryResult(delay, status, attempts)
    }
}

internal data class PlaybackRetryResult(val delayMs: Long?, val httpStatus: Int?, val attempt: Int)

internal object PlaybackDiagnostics {
    private const val FILE = "tv_playback_diagnostics"
    fun save(context: Context, source: String, error: PlaybackException, retry: PlaybackRetryResult) {
        val prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        val code = error.errorCodeName + (retry.httpStatus?.let { " · HTTP $it" } ?: "")
        prefs.edit().putString(source, code).putLong("${source}_time", System.currentTimeMillis()).apply()
    }

    fun read(context: Context, source: String): String? {
        val prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        val code = prefs.getString(source, null) ?: return null
        return DateFormat.getDateTimeInstance().format(Date(prefs.getLong("${source}_time", 0))) + "\n" + code
    }
}
