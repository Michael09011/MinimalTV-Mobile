package com.example.minimaltv.tv

import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.net.Uri
import android.os.Bundle
import android.text.InputType
import android.text.TextUtils
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.SurfaceView
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.annotation.OptIn
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.PlayerView
import com.example.minimaltv.R
import com.example.minimaltv.data.model.Channel
import com.example.minimaltv.data.model.Playlist
import com.example.minimaltv.data.parser.PlaylistParser
import com.example.minimaltv.player.ExoPlayerManager
import com.example.minimaltv.player.AlternatePlayer
import com.example.minimaltv.player.AlternateState
import com.example.minimaltv.player.tvPrefersVlc
import com.example.minimaltv.player.setTvPrefersVlc
import com.example.minimaltv.player.alternateEngineEnabled
import com.example.minimaltv.player.setAlternateEngineEnabled
import com.example.minimaltv.player.shouldSwitchToVlc
import com.example.minimaltv.player.PlaybackRetryResult
import com.example.minimaltv.player.PlaybackRecovery
import com.example.minimaltv.player.PlaybackDiagnostics
import com.example.minimaltv.player.PLAYBACK_RETRY_LIMIT
import com.example.minimaltv.player.tvLoadControl
import com.example.minimaltv.ui.TvViewModel
import com.example.minimaltv.ui.favorites.FavoritesViewModel
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

@OptIn(UnstableApi::class)
import com.example.minimaltv.update.UpdateActivity
import com.example.minimaltv.update.checkForUpdateOnLaunch

class TvActivity : AppCompatActivity() {
    private lateinit var model: TvViewModel
    private lateinit var favoritesModel: FavoritesViewModel
    private lateinit var surface: FrameLayout
    private lateinit var browser: LinearLayout
    private lateinit var sources: ListView
    private lateinit var channels: ListView
    private lateinit var empty: TextView
    private lateinit var channelTitle: TextView
    private val sourceRows by lazy { ShelfAdapter() }
    private val channelRows by lazy { ShelfAdapter() }
    private var selectedSourceId: String? = null
    private var resumeChannelId: String? = null
    private var pendingChannelFocus = false
    private var player: ExoPlayerManager? = null
    private var playerView: PlayerView? = null
    private var vlcSurface: SurfaceView? = null
    private val alternate by lazy { AlternatePlayer(this) }
    private var usingVlc = false
    private var triedVlc = false
    private var videoLayer: FrameLayout? = null
    private var overlay: TextView? = null
    private var playbackMessage: String? = null
    private var playing: Channel? = null
    private var playbackShelf: List<Channel> = emptyList()
    private var playbackFailed = false
    private var reconnecting = false
    private val recovery = PlaybackRecovery()
    private var buffering = true
    private var playlists: List<Playlist> = emptyList()
    private val hideOverlay = Runnable {
        if (!buffering && !playbackFailed) overlay?.visibility = View.GONE
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        selectedSourceId = savedInstanceState?.getString("tv.source")
        resumeChannelId = savedInstanceState?.getString("tv.channel")
        pendingChannelFocus = savedInstanceState?.getBoolean("tv.focus.channels") == true
        model = ViewModelProvider(this)[TvViewModel::class.java]
        favoritesModel = ViewModelProvider(this)[FavoritesViewModel::class.java]
        surface = FrameLayout(this).apply { setBackgroundColor(BACKGROUND) }
        buildBrowser()
        setContentView(surface)
        setImmersive()
        updateSources()
        if (savedInstanceState == null) checkForUpdateOnLaunch()
        selectedSourceId?.takeIf { !it.startsWith(":") }?.let {
            model.loadChannelsForPlaylist(it)
            model.observeGuide(active = true, player = false)
        }
        observeLibrary()
        sources.requestFocus()

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when {
                    videoLayer != null -> closePlayback(restoreFocus = true)
                    channels.hasFocus() -> focusSource()
                    else -> {
                        isEnabled = false
                        onBackPressedDispatcher.onBackPressed()
                        isEnabled = true
                    }
                }
            }
        })
    }

    private fun setImmersive() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowCompat.getInsetsController(window, surface).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
    }

    private fun buildBrowser() {
        browser = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(32), dp(22), dp(32), dp(19))
        }
        browser.addView(text(getString(R.string.tv_app_name), 31f, bold = true))
        val columns = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        browser.addView(columns, LinearLayout.LayoutParams(-1, 0, 1f).apply { topMargin = dp(13) })
        val rail = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        columns.addView(rail, LinearLayout.LayoutParams(dp(213), -1).apply { marginEnd = dp(16) })
        rail.addView(text(getString(R.string.tv_sources), 16f, true).apply {
            setTextColor(SECONDARY)
            setPadding(dp(8), 0, 0, dp(6))
        })
        sources = makeList(sourceRows).apply { id = View.generateViewId() }
        rail.addView(sources, LinearLayout.LayoutParams(-1, 0, 1f))

        val details = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        columns.addView(details, LinearLayout.LayoutParams(0, -1, 1f))
        channelTitle = text(getString(R.string.tv_channels), 16f, true).apply {
            setTextColor(SECONDARY)
            setPadding(dp(8), 0, 0, dp(6))
        }
        details.addView(channelTitle)
        val channelPane = FrameLayout(this)
        details.addView(channelPane, LinearLayout.LayoutParams(-1, 0, 1f))
        empty = text(getString(R.string.tv_empty), 17f).apply {
            setTextColor(SECONDARY)
            setPadding(dp(16), dp(16), dp(16), dp(16))
        }
        channels = makeList(channelRows).apply { id = View.generateViewId() }
        channelPane.addView(channels, FrameLayout.LayoutParams(-1, -1))
        channelPane.addView(empty, FrameLayout.LayoutParams(-1, -2))
        channels.nextFocusLeftId = sources.id
        sources.nextFocusRightId = channels.id
        sources.setOnKeyListener { _, key, event ->
            if (key == KeyEvent.KEYCODE_DPAD_RIGHT && event.action == KeyEvent.ACTION_DOWN) {
                if (channelRows.count > 0) focusChannel()
                true
            } else false
        }
        channels.setOnKeyListener { _, key, event ->
            if (key == KeyEvent.KEYCODE_DPAD_LEFT && event.action == KeyEvent.ACTION_DOWN) {
                focusSource()
                true
            } else false
        }
        sources.setOnItemClickListener { _, _, index, _ ->
            when (val id = sourceRows.rows.getOrNull(index)?.id) {
                ADD -> addPlaylist()
                REFRESH -> model.refreshAllPlaylists()
                LIVE_INPUT -> startActivity(Intent(this, LiveInputSetupActivity::class.java))
                DIAGNOSTICS -> showDiagnostics()
                APP_UPDATE -> startActivity(Intent(this, UpdateActivity::class.java))
                VLC_FIRST -> {
                    setTvPrefersVlc(this, !tvPrefersVlc(this))
                    updateSources()
                }
                ENGINE -> {
                    setAlternateEngineEnabled(this, !alternateEngineEnabled(this))
                    updateSources()
                }
                null -> Unit
                else -> chooseSource(id)
            }
        }
        channels.setOnItemClickListener { _, _, index, _ ->
            channelRows.rows.getOrNull(index)?.channel?.let(::startPlayback)
        }
        channels.setOnItemLongClickListener { _, _, index, _ ->
            val channel = channelRows.rows.getOrNull(index)?.channel
                ?: return@setOnItemLongClickListener false
            model.toggleFavorite(channel)
            Toast.makeText(this, if (channel.isFavorite) R.string.tv_removed_favorite
                else R.string.tv_added_favorite, Toast.LENGTH_SHORT).show()
            true
        }
        browser.addView(text(getString(R.string.tv_controls), 13f).apply {
            setTextColor(SECONDARY)
            setPadding(dp(8), dp(11), 0, 0)
        })
        surface.addView(browser, FrameLayout.LayoutParams(-1, -1))
    }

    private fun observeLibrary() = lifecycleScope.launch {
        repeatOnLifecycle(Lifecycle.State.STARTED) {
            launch {
                model.playlists.collect {
                    playlists = it
                    updateSources()
                    updateChannels()
                }
            }
            launch { model.selectedChannels.collect { updateChannels() } }
            launch { favoritesModel.favorites.collect { updateChannels() } }
            launch { model.guide.collect { updateChannels() } }
        }
    }

    private fun updateSources() {
        val previous = sourceRows.rows.getOrNull(sources.selectedItemPosition)?.id
        val rows = mutableListOf(ShelfRow(FAVORITES, getString(R.string.tv_favorites)))
        rows += playlists.map { ShelfRow(it.id, it.name, getString(R.string.tv_source_count, it.channelCount)) }
        rows += ShelfRow(ADD, getString(R.string.tv_add_source))
        rows += ShelfRow(REFRESH, getString(R.string.tv_refresh))
        rows += ShelfRow(LIVE_INPUT, getString(R.string.tv_live_input_label))
        rows += ShelfRow(DIAGNOSTICS, getString(R.string.tv_diagnostics))
        rows += ShelfRow(APP_UPDATE, getString(R.string.release_update_title))
        rows += ShelfRow(ENGINE, getString(R.string.settings_alternate_engine),
            getString(if (alternateEngineEnabled(this)) R.string.tv_engine_on else R.string.tv_engine_off))
        rows += ShelfRow(VLC_FIRST, getString(R.string.tv_vlc_first),
            if (tvPrefersVlc(this)) "LibVLC" else "Media3")
        sourceRows.replace(rows)
        if (sources.hasFocus()) sources.setSelection(rowIndex(previous, rows.map { it.id }))
    }

    private fun chooseSource(id: String) {
        if (selectedSourceId != id) resumeChannelId = null
        selectedSourceId = id
        pendingChannelFocus = true
        if (id == FAVORITES) model.observeGuide(active = false, player = false)
        else {
            model.loadChannelsForPlaylist(id)
            model.observeGuide(active = true, player = false)
        }
        updateChannels()
    }

    private fun updateChannels() {
        val id = selectedSourceId
        val playlist = playlists.firstOrNull { it.id == id }
        val previous = channelRows.rows.getOrNull(channels.selectedItemPosition)?.id
        val displayed = when (id) {
            FAVORITES -> favoritesModel.favorites.value
            null -> emptyList()
            else -> model.selectedChannels.value.takeIf { model.currentPlaylistId.value == id }
                .orEmpty().filter { it.playlistId == id }
        }
        val guide = if (id == FAVORITES) emptyMap() else model.guide.value
        val rows = displayed.map { channel ->
            ShelfRow(
                id = channel.id,
                title = (if (channel.isFavorite) "★  " else "") + channel.name,
                subtitle = guide[channel.id]?.current?.title ?: channel.category,
                channel = channel
            )
        }
        channelTitle.text = when (id) {
            FAVORITES -> getString(R.string.tv_favorites)
            else -> playlist?.name ?: getString(R.string.tv_channels)
        }
        val changed = channelRows.replace(rows)
        empty.visibility = if (rows.isEmpty()) View.VISIBLE else View.GONE
        empty.setText(when {
            id == null -> R.string.tv_empty
            id != FAVORITES && (playlist?.channelCount ?: 0) > 0 && displayed.isEmpty() ->
                R.string.tv_loading_channels
            else -> R.string.tv_no_channels
        })
        channels.isFocusable = rows.isNotEmpty()
        if (videoLayer == null && rows.isNotEmpty()) {
            if (pendingChannelFocus) {
                pendingChannelFocus = false
                focusChannel()
            } else if (changed && channels.hasFocus()) {
                channels.setSelection(rowIndex(previous, rows.map { it.id }, channels.selectedItemPosition))
            }
        } else if (rows.isEmpty() && channels.hasFocus() && videoLayer == null) focusSource()
    }

    private fun focusSource() {
        sources.requestFocus()
        sources.setSelection(rowIndex(selectedSourceId, sourceRows.rows.map { it.id }))
    }

    private fun focusChannel() {
        if (channelRows.count == 0) {
            focusSource()
            return
        }
        val fallback = channels.selectedItemPosition
        channels.requestFocus()
        channels.setSelection(rowIndex(resumeChannelId, channelRows.rows.map { it.id }, fallback))
    }

    private fun addPlaylist() {
        val fields = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(23), dp(8), dp(23), dp(6))
        }
        fun entry(hint: Int, url: Boolean = false) = EditText(this).apply {
            setHint(hint)
            inputType = if (url) InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
                else InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            setSingleLine(true)
            fields.addView(this, LinearLayout.LayoutParams(-1, -2))
        }
        val name = entry(R.string.tv_playlist_name)
        val address = entry(R.string.tv_playlist_url, true)
        val epg = entry(R.string.tv_epg_url, true)
        AlertDialog.Builder(this)
            .setTitle(R.string.tv_add_source).setView(fields)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(android.R.string.ok, null)
            .create().also { dialog ->
                dialog.setOnShowListener {
                    dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                        val url = address.text.toString().trim()
                        val guide = epg.text.toString().trim()
                        val parsed = PlaylistParser.httpUrl(url)
                        if (parsed == null) { address.error = getString(R.string.tv_bad_url); return@setOnClickListener }
                        if (guide.isNotEmpty() && PlaylistParser.httpUrl(guide) == null) {
                            epg.error = getString(R.string.tv_bad_url)
                            return@setOnClickListener
                        }
                        model.addPlaylistFromUrl(name.text.toString().trim().ifEmpty { Uri.parse(parsed).host ?: "IPTV" }, url, guide)
                        dialog.dismiss()
                    }
                }
                dialog.setOnDismissListener { setImmersive() }
                dialog.show()
            }
    }

    private fun showDiagnostics() {
        val empty = getString(R.string.tv_no_diagnostics)
        val standalone = PlaybackDiagnostics.read(this, "preview") ?: empty
        val external = PlaybackDiagnostics.read(this, "live_channels") ?: empty
        AlertDialog.Builder(this).setTitle(R.string.tv_diagnostics)
            .setMessage("Minimal TV\n$standalone\n\nLive Channels\n$external")
            .setPositiveButton(android.R.string.ok, null).show()
    }

    private fun startPlayback(channel: Channel) {
        if (channel.streamUrl.isBlank() || videoLayer != null) return
        playbackShelf = channelRows.rows.mapNotNull { it.channel }.filter { it.streamUrl.isNotBlank() }
        val layer = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
            isFocusable = true
            isFocusableInTouchMode = true
        }
        val content = PlayerView(this).apply { useController = false }
        layer.addView(content, FrameLayout.LayoutParams(-1, -1))
        vlcSurface = alternate.surfaceView(this).apply {
            visibility = View.GONE
            layer.addView(this, FrameLayout.LayoutParams(-1, -1))
        }
        val label = text("", 18f).apply {
            setPadding(dp(20), dp(14), dp(20), dp(14))
            background = rounded(0xee111c31.toInt(), dp(11))
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        layer.addView(label, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).apply {
            setMargins(dp(32), 0, dp(32), dp(26))
        })
        browser.visibility = View.GONE
        surface.addView(layer, FrameLayout.LayoutParams(-1, -1))
        layer.requestFocus()
        videoLayer = layer
        playerView = content
        overlay = label
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setImmersive()
        val manager = ExoPlayerManager(this)
        player = manager
        val engine = manager.initializePlayer(loadControl = tvLoadControl())
        content.player = engine
        engine.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                if (player !== manager || playbackFailed || reconnecting || usingVlc) return
                buffering = state == Player.STATE_BUFFERING
                playbackMessage = if (buffering) getString(R.string.tv_buffering) else null
                showOverlay()
            }
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (player === manager && !usingVlc) recovery.onIsPlayingChanged(isPlaying)
            }

            override fun onPlayerError(error: PlaybackException) {
                if (player !== manager) return
                val channel = playing ?: return
                if (usingVlc) return
                if (shouldSwitchToVlc(this@TvActivity, error, tried = triedVlc)) {
                    PlaybackDiagnostics.save(this@TvActivity, "preview", error, PlaybackRetryResult(null, null, 0))
                    startVlc(channel, media3Fallback = false)
                    return
                }
                val result = recovery.afterError(error) {
                    if (player === manager && playing?.id == channel.id) tune(channel, resetRecovery = false)
                }
                PlaybackDiagnostics.save(this@TvActivity, "preview", error, result)
                val errorLabel = error.errorCodeName + (result.httpStatus?.let { " · HTTP $it" } ?: "")
                reconnecting = result.delayMs != null
                playbackFailed = !reconnecting
                buffering = reconnecting
                playbackMessage = if (reconnecting) getString(R.string.tv_reconnecting, result.attempt, PLAYBACK_RETRY_LIMIT)
                    else getString(R.string.tv_play_error, errorLabel)
                showOverlay()
            }
        })
        tune(channel)
    }

    private fun tune(channel: Channel, resetRecovery: Boolean = true) {
        val manager = player ?: return
        if (resetRecovery) {
            recovery.reset()
            triedVlc = false
        }
        alternate.clear()
        usingVlc = false
        vlcSurface?.visibility = View.GONE
        playerView?.visibility = View.VISIBLE
        val holderView = playerView?.videoSurfaceView as? SurfaceView
        if (holderView != null) (playerView?.player as? androidx.media3.exoplayer.ExoPlayer)?.setVideoSurfaceView(holderView)
        reconnecting = false
        resumeChannelId = channel.id
        playing = channel
        buffering = true
        playbackFailed = false
        playbackMessage = getString(R.string.tv_buffering)
        model.selectChannel(channel, enableSidebar = false)
        showOverlay()
        if (resetRecovery && tvPrefersVlc(this)) startVlc(channel, media3Fallback = true)
        else manager.play(channel.streamUrl, channel.streamType, channel.httpReferer, channel.httpUserAgent)
    }

    private fun startVlc(channel: Channel, media3Fallback: Boolean) {
        val engine = playerView?.player ?: return
        recovery.reset()
        usingVlc = true
        triedVlc = true
        reconnecting = false
        buffering = true
        playbackFailed = false
        playbackMessage = getString(R.string.player_using_vlc)
        engine.stop()
        engine.clearMediaItems()
        engine.clearVideoSurface()
        playerView?.visibility = View.GONE
        vlcSurface?.visibility = View.VISIBLE
        showOverlay()
        alternate.play(channel.streamUrl, true, channel.httpReferer, channel.httpUserAgent) { state ->
            if (!usingVlc || playing !== channel) return@play
            when (state) {
                AlternateState.BUFFERING -> buffering = true
                AlternateState.VIDEO -> { buffering = false; playbackMessage = null }
                AlternateState.ERROR -> {
                    if (media3Fallback && alternateEngineEnabled(this)) tune(channel, resetRecovery = false)
                    else {
                        playbackFailed = true
                        buffering = false
                        playbackMessage = getString(R.string.tv_play_error, "LibVLC")
                    }
                }
                else -> Unit
            }
            showOverlay()
        }
    }

    private fun switchChannel(direction: Int) {
        val index = adjacentChannelIndex(playing?.id, playbackShelf.map { it.id }, direction)
        playbackShelf.getOrNull(index)?.let { tune(it) }
    }

    private fun showOverlay() {
        val label = overlay ?: return
        val channel = playing ?: return
        label.removeCallbacks(hideOverlay)
        val channelNumber = playbackShelf.indexOfFirst { it.id == channel.id } + 1
        val programme = model.guide.value[channel.id]?.current?.title
        val title = if (channelNumber > 0) "$channelNumber. ${channel.name}" else channel.name
        label.text = listOfNotNull(if (usingVlc) "$title · LibVLC" else "$title · Media3", programme, playbackMessage ?: getString(R.string.tv_player_controls))
            .joinToString("\n")
        label.visibility = View.VISIBLE
        if (!buffering && !playbackFailed) label.postDelayed(hideOverlay, 2_800)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (videoLayer != null) {
            val direction = when (event.keyCode) {
                KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_CHANNEL_DOWN -> -1
                KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_CHANNEL_UP -> 1
                else -> null
            }
            if (direction != null || event.keyCode in SELECT_KEYS) {
                // Consume both halves of the key press; a held button does not cycle endlessly.
                if (event.action == KeyEvent.ACTION_UP && !event.isCanceled) {
                    if (direction != null) switchChannel(direction)
                    else if (playbackFailed) playing?.let { tune(it) }
                    else showOverlay()
                }
                return true
            }
        }
        return super.dispatchKeyEvent(event)
    }

    private fun closePlayback(restoreFocus: Boolean) {
        val layer = videoLayer ?: return
        recovery.reset()
        alternate.clear()
        usingVlc = false
        vlcSurface = null
        overlay?.removeCallbacks(hideOverlay)
        playerView?.player = null
        val manager = player
        player = null
        manager?.release()
        surface.removeView(layer)
        videoLayer = null
        playerView = null
        overlay = null
        playing = null
        playbackShelf = emptyList()
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        browser.visibility = View.VISIBLE
        if (restoreFocus) browser.post { if (videoLayer == null && !isFinishing) focusChannel() }
    }

    override fun onPause() {
        // A TV Home/standby transition must stop audio and return to a navigable shelf.
        closePlayback(restoreFocus = true)
        super.onPause()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("tv.source", selectedSourceId)
        outState.putString("tv.channel", resumeChannelId ?: channelRows.rows.getOrNull(channels.selectedItemPosition)?.id)
        outState.putBoolean("tv.focus.channels", channels.hasFocus() || videoLayer != null)
        super.onSaveInstanceState(outState)
    }

    private fun makeList(adapter: ShelfAdapter) = ListView(this).apply {
        this.adapter = adapter
        isFocusable = true
        descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
        setItemsCanFocus(false)
        divider = null
        dividerHeight = dp(3)
        selector = StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused), rounded(FOCUS, dp(10)).apply {
                setStroke(dp(2), 0xff8abcff.toInt())
            })
            addState(intArrayOf(android.R.attr.state_pressed), rounded(FOCUS, dp(10)))
            addState(intArrayOf(), rounded(0x00386de5, dp(10)))
        }
        setDrawSelectorOnTop(false)
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density + 0.5f).toInt()

    private fun text(value: String, size: Float, bold: Boolean = false) = TextView(this).apply {
        text = value
        textSize = size
        setTextColor(Color.WHITE)
        if (bold) setTypeface(null, Typeface.BOLD)
    }

    private fun rounded(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = radius.toFloat()
    }

    private data class ShelfRow(val id: String, val title: String, val subtitle: String? = null, val channel: Channel? = null)

    private inner class ShelfAdapter : BaseAdapter() {
        var rows: List<ShelfRow> = emptyList()
            private set

        fun replace(value: List<ShelfRow>): Boolean {
            if (value == rows) return false
            rows = value
            notifyDataSetChanged()
            return true
        }
        override fun getCount() = rows.size
        override fun getItem(position: Int) = rows[position]
        override fun getItemId(position: Int) = position.toLong()
        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val row = getItem(position)
            val cell = convertView as? ShelfCell ?: ShelfCell(parent.context)
            cell.title.text = row.title
            cell.subtitle.text = row.subtitle
            cell.subtitle.visibility = if (row.subtitle.isNullOrBlank()) View.GONE else View.VISIBLE
            return cell
        }
    }

    private inner class ShelfCell(context: Context) : LinearLayout(context) {
        val title = text("", 18f, true)
        val subtitle = text("", 13f)
        init {
            orientation = VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(55)
            setPadding(dp(12), dp(7), dp(12), dp(7))
            listOf(title, subtitle).forEach {
                it.maxLines = 1
                it.ellipsize = TextUtils.TruncateAt.END
                addView(it, LayoutParams(-1, -2))
            }
            subtitle.setTextColor(ColorStateList.valueOf(SECONDARY))
        }
    }

    private companion object {
        const val FAVORITES = ":favorites"
        const val ADD = ":add"
        const val REFRESH = ":refresh"
        const val LIVE_INPUT = ":live-input"
        const val DIAGNOSTICS = ":diagnostics"
        const val APP_UPDATE = ":app-update"
        const val ENGINE = ":engine"
        const val VLC_FIRST = ":vlc-first"
        val BACKGROUND = 0xff0b1324.toInt()
        val SECONDARY = 0xffaec4e5.toInt()
        val FOCUS = 0xff223a60.toInt()
        val SELECT_KEYS = setOf(KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER)
    }
}
