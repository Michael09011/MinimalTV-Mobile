package com.example.minimaltv.ui.player

import com.example.minimaltv.data.ChannelGuide
import com.example.minimaltv.ui.channel.ProgrammeDetails
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.view.WindowManager
import androidx.annotation.OptIn
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.PlaybackException
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.minimaltv.R
import com.example.minimaltv.data.model.Channel
import com.example.minimaltv.player.ExoPlayerManager
import com.example.minimaltv.player.AlternatePlayer
import com.example.minimaltv.player.showVlcLiveBadge
import com.example.minimaltv.player.AlternateState
import com.example.minimaltv.player.shouldSwitchToVlc
import com.example.minimaltv.player.PlaybackRecovery
import com.example.minimaltv.player.PlaybackDiagnostics
import com.example.minimaltv.player.PLAYBACK_RETRY_LIMIT
import com.example.minimaltv.player.mobileLoadControl
import com.example.minimaltv.ui.TvViewModel

@OptIn(UnstableApi::class)
@Composable
fun VideoPlayerScreen(
    viewModel: TvViewModel,
    onBackClick: () -> Unit
) {
    val channel by viewModel.currentPlayingChannel.collectAsState()
    val guide by viewModel.guide.collectAsState()
    val channels by viewModel.selectedChannels.collectAsState()
    val hardwareAcceleration = viewModel.settingsManager.isHardwareAccelerationEnabled.value
    
    val context = LocalContext.current
    val exoPlayerManager = remember { ExoPlayerManager(context) }
    val player = remember { exoPlayerManager.initializePlayer(hardwareAcceleration, mobileLoadControl()) }
    val recovery = remember(player) { PlaybackRecovery() }
    val alternate = remember(player) { AlternatePlayer(context) }
    var usingVlc by remember(player) { mutableStateOf(false) }
    var triedVlc by remember(player) { mutableStateOf(false) }
    val currentChannel by rememberUpdatedState(channel)
    val vlcPreferred by rememberUpdatedState(viewModel.settingsManager.isVlcPreferred.value)
    val autoEngineSwitch by rememberUpdatedState(viewModel.settingsManager.isAlternateEngineEnabled.value)
    var reconnectAttempt by remember { mutableIntStateOf(0) }
    var playbackErrorLabel by remember { mutableStateOf<String?>(null) }
    var retryAllowed by remember { mutableStateOf(true) }
    var isPlaying by remember { mutableStateOf(false) }
    var buffering by remember { mutableStateOf(true) }
    var playbackError by remember { mutableStateOf(false) }
    var live by remember { mutableStateOf(false) }
    var vlcLive by remember { mutableStateOf(false) }
    var controlActivity by remember { mutableIntStateOf(0) }
    var showControls by remember { mutableStateOf(true) }
    var isLandscape by remember { mutableStateOf(false) }
    var showSidebar by remember { mutableStateOf(false) }
    var volume by remember { mutableStateOf(player.volume) }
    var showVolumeBar by remember { mutableStateOf(false) }

    val exitFade = remember(player) { Animatable(0f) }
    val exitScope = rememberCoroutineScope()
    val navigateBack by rememberUpdatedState(onBackClick)
    var exiting by remember(player) { mutableStateOf(false) }
    val requestExit: () -> Unit = {
        if (!exiting) {
            exiting = true
            recovery.reset()
            exitScope.launch {
                val startingVolume = volume
                // Fade a curtain above the video surface; fading PlayerView itself can flash.
                exitFade.animateTo(1f, tween(durationMillis = 220, easing = LinearEasing)) {
                    player.volume = startingVolume * (1f - value)
                    alternate.setVolume(startingVolume * (1f - value))
                }
                player.volume = 0f
                alternate.clear()
                player.pause()
                navigateBack()
            }
        }
    }
    BackHandler(onBack = requestExit)
    
    var resizeMode by remember { mutableIntStateOf(AspectRatioFrameLayout.RESIZE_MODE_FIT) }
    
    val activity = remember(context) {
        var c = context
        while (c is ContextWrapper) {
            if (c is Activity) break
            c = c.baseContext
        }
        c as? Activity
    }

    // 최적화: 람다 함수들을 remember로 캡처하여 불필요한 리컴포지션 방지
    val toggleControls = remember { { 
        showControls = !showControls
        if (!showControls) {
            showSidebar = false
            showVolumeBar = false
        }
    } }

    LaunchedEffect(showControls, showSidebar, showVolumeBar, isPlaying, controlActivity, channel?.id) {
        if (showControls && isPlaying && !showSidebar && !showVolumeBar) {
            delay(3_000)
            showControls = false
        }
    }

    fun startVlc(item: Channel, media3Fallback: Boolean) {
        recovery.reset()
        triedVlc = true
        usingVlc = true
        reconnectAttempt = 0
        playbackError = false
        playbackErrorLabel = null
        buffering = true
        isPlaying = false
        player.stop()
        player.clearMediaItems()
        player.clearVideoSurface()
        alternate.setVolume(volume)
        val media3WasLive = !media3Fallback && live
        val hls = item.streamType.equals("hls", ignoreCase = true) ||
            android.net.Uri.parse(item.streamUrl).path?.endsWith(".m3u8", ignoreCase = true) == true
        vlcLive = showVlcLiveBadge(item.live, media3WasLive, hls, false)
        alternate.play(item.streamUrl, hardwareAcceleration, item.httpReferer, item.httpUserAgent,
            onLiveChanged = { likely ->
                if (usingVlc && currentChannel?.id == item.id && currentChannel?.streamUrl == item.streamUrl) {
                    vlcLive = showVlcLiveBadge(item.live, media3WasLive, hls, likely)
                }
            }
        ) { state ->
            val active = currentChannel
            if (!usingVlc || exiting || !retryAllowed || active?.id != item.id || active?.streamUrl != item.streamUrl || active?.streamType != item.streamType) {
                return@play
            }
            when (state) {
                AlternateState.BUFFERING -> buffering = true
                AlternateState.VIDEO -> { buffering = false; isPlaying = true }
                AlternateState.PLAYING -> isPlaying = true
                AlternateState.PAUSED -> isPlaying = false
                AlternateState.ERROR -> {
                    buffering = false
                    isPlaying = false
                    if (media3Fallback && autoEngineSwitch) {
                        usingVlc = false
                        buffering = true
                        exoPlayerManager.play(item.streamUrl, item.streamType, item.httpReferer, item.httpUserAgent)
                    } else {
                        playbackError = true
                        playbackErrorLabel = "LibVLC"
                    }
                }
            }
        }
    }

    fun startPreferred(item: Channel) {
        triedVlc = false
        if (vlcPreferred) startVlc(item, media3Fallback = true)
        else {
            usingVlc = false
            buffering = true
            playbackError = false
            exoPlayerManager.play(item.streamUrl, item.streamType, item.httpReferer, item.httpUserAgent)
        }
    }

    DisposableEffect(activity) {
        val lifecycle = (activity as? LifecycleOwner)?.lifecycle
        retryAllowed = lifecycle?.currentState?.isAtLeast(Lifecycle.State.STARTED) ?: true
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> {
                    retryAllowed = true
                    if (usingVlc) {
                        playbackErrorLabel = null
                        currentChannel?.let { startPreferred(it) }
                    }
                }
                Lifecycle.Event.ON_STOP -> {
                    retryAllowed = false
                    recovery.reset()
                    reconnectAttempt = 0
                    if (usingVlc) alternate.clear()
                    if (!usingVlc) playbackError = player.playerError != null
                }
                else -> Unit
            }
        }
        lifecycle?.addObserver(observer)
        onDispose { lifecycle?.removeObserver(observer) }
    }

    DisposableEffect(player) {
        val listener = object : androidx.media3.common.Player.Listener {
            override fun onEvents(player: androidx.media3.common.Player, events: androidx.media3.common.Player.Events) {
                if (usingVlc) return
                live = player.isCurrentMediaItemLive
                buffering = player.playbackState == androidx.media3.common.Player.STATE_BUFFERING
                playbackError = player.playerError != null && reconnectAttempt == 0
            }

            override fun onIsPlayingChanged(playing: Boolean) {
                if (!usingVlc) {
                    isPlaying = playing
                    recovery.onIsPlayingChanged(playing)
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                if (exiting || !retryAllowed) return
                val failed = currentChannel ?: return
                if (usingVlc) return
                if (shouldSwitchToVlc(context, error, tried = triedVlc)) {
                    PlaybackDiagnostics.save(context, "mobile", error, com.example.minimaltv.player.PlaybackRetryResult(null, null, 0))
                    startVlc(failed, media3Fallback = false)
                    return
                }
                val result = recovery.afterError(error) {
                    val selected = currentChannel
                    if (!exiting && retryAllowed && selected != null && selected.id == failed.id &&
                        selected.streamUrl == failed.streamUrl && selected.streamType == failed.streamType &&
                        selected.httpReferer == failed.httpReferer && selected.httpUserAgent == failed.httpUserAgent) {
                        reconnectAttempt = 0
                        exoPlayerManager.play(failed.streamUrl, failed.streamType, failed.httpReferer, failed.httpUserAgent)
                    }
                }
                PlaybackDiagnostics.save(context, "mobile", error, result)
                playbackErrorLabel = error.errorCodeName + (result.httpStatus?.let { " · HTTP $it" } ?: "")
                reconnectAttempt = if (result.delayMs != null) result.attempt else 0
                playbackError = reconnectAttempt == 0
            }
        }
        player.addListener(listener)
        onDispose {
            recovery.reset()
            player.removeListener(listener)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            alternate.clear()
            exoPlayerManager.release()
            activity?.let { act ->
                act.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                val window = act.window
                val controller = WindowCompat.getInsetsController(window, window.decorView)
                controller.show(WindowInsetsCompat.Type.systemBars())
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }
    }

    LaunchedEffect(isLandscape) {
        activity?.let { act ->
            val window = act.window
            val controller = WindowCompat.getInsetsController(window, window.decorView)
            if (isLandscape) {
                controller.hide(WindowInsetsCompat.Type.systemBars())
                controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            } else {
                controller.show(WindowInsetsCompat.Type.systemBars())
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }
    }

    LaunchedEffect(channel?.id, channel?.streamUrl, channel?.streamType, channel?.httpReferer, channel?.httpUserAgent) {
        recovery.reset()
        alternate.clear()
        usingVlc = false
        live = false
        vlcLive = false
        reconnectAttempt = 0
        playbackErrorLabel = null
        channel?.let { startPreferred(it) }
    }

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        val videoModifier = Modifier.fillMaxSize().clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            onClick = toggleControls
        )
        if (usingVlc) {
            AndroidView(factory = { alternate.surfaceView(it) }, modifier = videoModifier)
        } else {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        this.player = player
                        this.useController = false
                        this.resizeMode = resizeMode
                    }
                },
                update = { view -> view.resizeMode = resizeMode },
                modifier = videoModifier
            )
        }

        if (reconnectAttempt > 0) {
            Surface(modifier = Modifier.align(Alignment.Center), shape = RoundedCornerShape(12.dp)) {
                Text(stringResource(R.string.player_reconnecting, reconnectAttempt, PLAYBACK_RETRY_LIMIT),
                    modifier = Modifier.padding(16.dp))
            }
        } else if (buffering && !playbackError) {
            CircularProgressIndicator(modifier = Modifier.align(Alignment.Center).size(36.dp))
        }
        if (playbackError) {
            Surface(modifier = Modifier.align(Alignment.Center), shape = RoundedCornerShape(12.dp)) {
                Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(stringResource(R.string.player_stream_error))
                    playbackErrorLabel?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                    TextButton(onClick = {
                        recovery.reset()
                        alternate.clear()
                        usingVlc = false
                        reconnectAttempt = 0
                        playbackErrorLabel = null
                        channel?.let { startPreferred(it) }
                        showControls = true
                    }) { Text(stringResource(R.string.player_retry)) }
                }
            }
        }

        // 사이드바 채널 목록 최적화
        AnimatedVisibility(
            visible = showSidebar,
            enter = slideInHorizontally() + fadeIn(),
            exit = slideOutHorizontally() + fadeOut()
        ) {
            val listState = rememberLazyListState()
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .width(if (isLandscape) 300.dp else 260.dp)
                    .background(Color.Black.copy(alpha = 0.7f))
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) {
                Column {
                    Spacer(modifier = Modifier.height(80.dp))
                    
                    Text(
                        text = stringResource(R.string.player_channel_list),
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp
                    )
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 24.dp)
                    ) {
                        items(channels, key = { it.id }) { item ->
                            SidebarChannelItem(
                                channel = item,
                                isSelected = item.id == channel?.id,
                                onClick = { viewModel.selectChannel(item) }
                            )
                        }
                    }
                }
            }
        }

        if (showControls) {
            PlayerControlsOverlay(
                channel = channel,
                guide = channel?.let { guide[it.id] },
                live = if (usingVlc) vlcLive else live,
                isPlaying = isPlaying,
                isLandscape = isLandscape,
                resizeMode = resizeMode,
                volume = volume,
                showVolumeBar = showVolumeBar,
                showSidebar = showSidebar,
                playbackEngineLabel = if (usingVlc) "LibVLC" else "Media3",
                onPlayPauseToggle = {
                    controlActivity++
                    if (usingVlc) {
                        if (isPlaying) alternate.pause() else alternate.resume()
                    } else if (player.isPlaying) player.pause() else player.play()
                },
                onBackClick = requestExit,
                onNextChannel = { viewModel.nextChannel() },
                onPrevChannel = { viewModel.prevChannel() },
                onFavoriteToggle = { channel?.let { viewModel.toggleFavorite(it) } },
                onToggleSidebar = { showSidebar = !showSidebar },
                onToggleVolume = { showVolumeBar = !showVolumeBar },
                onVolumeChange = { 
                    volume = it
                    player.volume = it
                    alternate.setVolume(it)
                },
                onToggleOrientation = {
                    isLandscape = !isLandscape
                    activity?.let { act ->
                        act.requestedOrientation = if (isLandscape) {
                            ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                        } else {
                            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                        }
                    }
                },
                onToggleResizeMode = {
                    resizeMode = when (resizeMode) {
                        AspectRatioFrameLayout.RESIZE_MODE_FIT -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                        AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                        else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                    }
                }
            )
        }
        if (exiting) {
            Box(
                Modifier
                    .matchParentSize()
                    .background(Color.Black.copy(alpha = exitFade.value))
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
                            }
                        }
                    }
            )
        }
    }
}

@Composable
fun SidebarChannelItem(channel: Channel, isSelected: Boolean, onClick: () -> Unit) {
    val context = LocalContext.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .background(if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.25f) else Color.Transparent)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AsyncImage(
            model = ImageRequest.Builder(context)
                .data(channel.thumbnail)
                .crossfade(true)
                .size(120) // 이미지 크기 제한으로 메모리 절약
                .build(),
            contentDescription = null,
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(Color.Gray.copy(alpha = 0.2f)),
            contentScale = ContentScale.Fit,
            error = painterResource(id = android.R.drawable.ic_menu_gallery),
            placeholder = painterResource(id = android.R.drawable.ic_menu_gallery)
        )
        Spacer(modifier = Modifier.width(16.dp))
        Text(
            text = channel.name,
            color = if (isSelected) MaterialTheme.colorScheme.primary else Color.White,
            fontSize = 14.sp,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@OptIn(UnstableApi::class)
@Composable
fun PlayerControlsOverlay(
    channel: Channel?,
    guide: ChannelGuide?,
    live: Boolean,
    isPlaying: Boolean,
    isLandscape: Boolean,
    resizeMode: Int,
    volume: Float,
    showVolumeBar: Boolean,
    showSidebar: Boolean,
    onPlayPauseToggle: () -> Unit,
    onBackClick: () -> Unit,
    onNextChannel: () -> Unit,
    onPrevChannel: () -> Unit,
    onFavoriteToggle: () -> Unit,
    onToggleSidebar: () -> Unit,
    onToggleVolume: () -> Unit,
    onVolumeChange: (Float) -> Unit,
    onToggleOrientation: () -> Unit,
    onToggleResizeMode: () -> Unit,
    playbackEngineLabel: String? = null
) {
    Box(modifier = Modifier.fillMaxSize()) {
        // 상단 컨트롤 바 최적화
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.85f), Color.Transparent)))
                .statusBarsPadding()
                .padding(horizontal = 8.dp)
                .align(Alignment.TopCenter), 
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBackClick) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.player_back), tint = Color.White)
            }
            
            IconButton(onClick = onToggleSidebar) {
                Icon(
                    imageVector = if (showSidebar) Icons.AutoMirrored.Filled.MenuOpen else Icons.Default.Menu,
                    contentDescription = stringResource(R.string.player_sidebar),
                    tint = if (showSidebar) MaterialTheme.colorScheme.primary else Color.White
                )
            }

            IconButton(onClick = onFavoriteToggle) {
                Icon(
                    imageVector = if (channel?.isFavorite == true) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                    contentDescription = stringResource(R.string.player_favorites),
                    tint = if (channel?.isFavorite == true) Color(0xFFA5B4FC) else Color.White
                )
            }

            Box(contentAlignment = Alignment.CenterStart) {
                IconButton(onClick = onToggleVolume) {
                    Icon(
                        imageVector = when {
                            volume == 0f -> Icons.AutoMirrored.Filled.VolumeOff
                            volume < 0.5f -> Icons.AutoMirrored.Filled.VolumeDown
                            else -> Icons.AutoMirrored.Filled.VolumeUp
                        },
                        contentDescription = stringResource(R.string.player_volume),
                        tint = Color.White
                    )
                }
                if (showVolumeBar) {
                    Card(
                        modifier = Modifier.padding(start = 48.dp).width(160.dp),
                        colors = CardDefaults.cardColors(containerColor = Color.Black.copy(alpha = 0.85f)),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Slider(
                            value = volume,
                            onValueChange = onVolumeChange,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.weight(1f))
            
            IconButton(onClick = onToggleResizeMode) {
                Icon(
                    imageVector = when (resizeMode) {
                        AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> Icons.Default.ZoomIn
                        AspectRatioFrameLayout.RESIZE_MODE_FILL -> Icons.Default.AspectRatio
                        else -> Icons.Default.FitScreen
                    },
                    contentDescription = stringResource(R.string.player_aspect_ratio),
                    tint = Color.White
                )
            }

            IconButton(onClick = onToggleOrientation) {
                Icon(
                    imageVector = if (isLandscape) Icons.Default.FullscreenExit else Icons.Default.Fullscreen, 
                    contentDescription = stringResource(R.string.player_toggle_screen), 
                    tint = Color.White
                )
            }
        }

        // Keep the label below the buttons so it never reduces their touch targets.
        if (channel != null && playbackEngineLabel != null) {
            Surface(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(top = 52.dp, end = 8.dp),
                color = Color.Black.copy(alpha = 0.75f),
                contentColor = Color.White,
                shape = RoundedCornerShape(8.dp)
            ) {
                Text(
                    text = playbackEngineLabel,
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }

        // 하단 정보창 및 재생 컨트롤
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.92f))))
                .padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = channel?.name ?: stringResource(R.string.player_no_info), 
                        color = Color.White, 
                        fontWeight = FontWeight.Bold, 
                        fontSize = 18.sp, 
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = listOfNotNull(channel?.country, channel?.category)
                            .filter { it.isNotBlank() }.distinct().joinToString(" · "),
                        color = Color.White.copy(alpha = 0.7f), 
                        fontSize = 13.sp
                    )
                }
                
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onPrevChannel) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = stringResource(R.string.player_prev), tint = Color.White, modifier = Modifier.size(32.dp))
                    }
                    IconButton(onClick = onPlayPauseToggle) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = stringResource(R.string.player_play_pause),
                            tint = Color.White,
                            modifier = Modifier.size(44.dp)
                        )
                    }
                    IconButton(onClick = onNextChannel) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = stringResource(R.string.player_next), tint = Color.White, modifier = Modifier.size(32.dp))
                    }
                }
            }
            
            if (live) Text(stringResource(R.string.player_live), color = Color(0xFFEF4444),
                style = MaterialTheme.typography.labelMedium)
            if (guide != null) ProgrammeDetails(guide, Color.White)
        }
    }
}
