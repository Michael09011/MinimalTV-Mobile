package com.example.minimaltv.ui

import android.app.Application
import android.net.Uri
import android.widget.Toast
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.*
import com.example.minimaltv.data.local.AppDatabase
import com.example.minimaltv.data.local.SettingsManager
import com.example.minimaltv.data.local.UpdateInterval
import com.example.minimaltv.data.model.Playlist
import com.example.minimaltv.data.model.Channel
import com.example.minimaltv.data.ChannelGuide
import com.example.minimaltv.data.EpgGuide
import com.example.minimaltv.data.parser.PlaylistParser
import androidx.compose.runtime.snapshotFlow
import com.example.minimaltv.data.PlaylistRepository
import com.example.minimaltv.data.model.PlaylistType
import com.example.minimaltv.R
import com.example.minimaltv.data.parser.EpgParser
import com.example.minimaltv.data.worker.UpdateWorker
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.URL
import java.net.HttpURLConnection
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.delay
import java.util.concurrent.TimeUnit

class TvViewModel(application: Application) : AndroidViewModel(application) {
    private val database = AppDatabase.getDatabase(application)
    private val repository = PlaylistRepository(database)
    private val playlistDao = database.playlistDao()
    private val channelDao = database.channelDao()
    val settingsManager = SettingsManager(application)
    private val workManager = WorkManager.getInstance(application)

    private val _playlists = MutableStateFlow<List<Playlist>>(emptyList())
    val playlists: StateFlow<List<Playlist>> = _playlists.asStateFlow()
    val playlistFormats = channelDao.getPlaylistFormats().map { rows ->
        rows.groupBy { it.playlistId }.mapValues { (_, formats) ->
            formats.map { if (it.sourceFormat == "m3u") "M3U" else "JSON" }.distinct().singleOrNull()
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    private val _selectedChannels = MutableStateFlow<List<Channel>>(emptyList())
    val selectedChannels: StateFlow<List<Channel>> = _selectedChannels.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _currentPlaylistId = MutableStateFlow<String?>(null)
    val currentPlaylistId: StateFlow<String?> = _currentPlaylistId.asStateFlow()

    private val _currentPlayingChannel = MutableStateFlow<Channel?>(null)
    val currentPlayingChannel: StateFlow<Channel?> = _currentPlayingChannel.asStateFlow()

    private val _isSidebarEnabled = MutableStateFlow(true)
    val isSidebarEnabled: StateFlow<Boolean> = _isSidebarEnabled.asStateFlow()

    private data class CachedGuide(val guide: EpgGuide, val fetchedAt: Long)
    private val epgCache = android.util.LruCache<String, CachedGuide>(2)
    private val _guide = MutableStateFlow<Map<String, ChannelGuide>>(emptyMap())
    val guide = _guide.asStateFlow()
    private val _guideStatus = MutableStateFlow(GuideStatus())
    val guideStatus = _guideStatus.asStateFlow()
    data class GuideStatus(val loading: Boolean = false, val fetchedAt: Long? = null, val failed: Boolean = false)
    private var guideJob: Job? = null
    private var manualGuideJob: Job? = null
    private var channelLoadJob: Job? = null

    init {
        loadData()
        scheduleUpdateWorker(settingsManager.updateInterval.value)
    }

    private fun loadData() {
        viewModelScope.launch {
            playlistDao.getAllPlaylists().collect { _playlists.value = it }
        }
    }

    fun setUpdateInterval(interval: UpdateInterval) {
        settingsManager.setUpdateInterval(interval)
        scheduleUpdateWorker(interval)
    }

    private fun scheduleUpdateWorker(interval: UpdateInterval) {
        if (interval == UpdateInterval.OFF) {
            workManager.cancelUniqueWork("auto_update_work")
            return
        }

        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val updateRequest = PeriodicWorkRequestBuilder<UpdateWorker>(
            interval.hours, TimeUnit.HOURS
        )
            .setConstraints(constraints)
            .build()

        workManager.enqueueUniquePeriodicWork(
            "auto_update_work",
            ExistingPeriodicWorkPolicy.UPDATE,
            updateRequest
        )
    }

    fun loadChannelsForPlaylist(playlistId: String) {
        if (_currentPlaylistId.value == playlistId && channelLoadJob?.isActive == true) return
        
        _currentPlaylistId.value = playlistId
        _selectedChannels.value = emptyList()
        channelLoadJob?.cancel()
        
        channelLoadJob = viewModelScope.launch {
            channelDao.getChannelsByPlaylist(playlistId).collect { channels ->
                _selectedChannels.value = channels
            }
        }
    }

    fun observeGuide(active: Boolean, player: Boolean) {
        guideJob?.cancel()
        _guide.value = emptyMap()
        if (!active) return
        guideJob = viewModelScope.launch {
            val targets = if (player) currentPlayingChannel.map { listOfNotNull(it) } else selectedChannels
            combine(targets, playlists, snapshotFlow { settingsManager.isEpgEnabled.value }) { rows, lists, enabled ->
                val id = rows.firstOrNull()?.playlistId
                val source = if (enabled) lists.firstOrNull { it.id == id }?.epgUrl.orEmpty() else ""
                source to rows
            }.collectLatest { (url, rows) ->
                _guide.value = emptyMap()
                if (url.isBlank()) return@collectLatest
                while (true) {
                    val cached = try {
                        fetchGuide(url)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        _guide.value = emptyMap()
                        if (manualGuideJob?.isActive != true) _guideStatus.value = GuideStatus(failed = true)
                        delay(60_000)
                        continue
                    }
                    if (manualGuideJob?.isActive != true) _guideStatus.value = GuideStatus(fetchedAt = cached.fetchedAt)
                    _guide.value = withContext(Dispatchers.Default) {
                        val now = System.currentTimeMillis()
                        buildMap {
                            for (channel in rows) {
                                ensureActive()
                                cached.guide.lookup(channel, now)?.let { put(channel.id, it) }
                            }
                        }
                    }
                    delay(15_000)
                }
            }
        }
    }

    fun refreshGuide(playlist: Playlist) {
        if (manualGuideJob?.isActive == true) return
        manualGuideJob = viewModelScope.launch {
            _guideStatus.value = GuideStatus(loading = true)
            _guideStatus.value = try {
                GuideStatus(fetchedAt = fetchGuide(playlist.epgUrl, force = true).fetchedAt)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                GuideStatus(failed = true)
            }
        }
    }

    private suspend fun fetchGuide(url: String, force: Boolean = false): CachedGuide =
        withContext(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            val ttl = settingsManager.epgRefreshHours.value * 3_600_000L
            if (!force) epgCache.get(url)?.takeIf { ttl == 0L || now - it.fetchedAt in 0 until ttl }
                ?.let { return@withContext it }
            val source = requireNotNull(PlaylistParser.httpUrl(url))
            val connection = URL(source).openConnection() as HttpURLConnection
            try {
                connection.connectTimeout = 10_000
                connection.readTimeout = 15_000
                require(connection.responseCode in 200..299)
                val scope = currentCoroutineContext()
                val schedule = connection.inputStream.use { EpgParser.parse(it, now) { scope.ensureActive() } }
                CachedGuide(EpgGuide(schedule), System.currentTimeMillis()).also { epgCache.put(url, it) }
            } finally {
                connection.disconnect()
            }
        }

    fun nextChannel() {
        if (!_isSidebarEnabled.value) return
        val current = _currentPlayingChannel.value ?: return
        val list = _selectedChannels.value
        val index = list.indexOfFirst { it.id == current.id }
        if (index >= 0) list.asSequence().drop(index + 1).firstOrNull { it.streamUrl.isNotBlank() }
            ?.let { selectChannel(it, true) }
    }

    fun prevChannel() {
        if (!_isSidebarEnabled.value) return
        val current = _currentPlayingChannel.value ?: return
        val list = _selectedChannels.value
        val index = list.indexOfFirst { it.id == current.id }
        if (index > 0) list.subList(0, index).asReversed().firstOrNull { it.streamUrl.isNotBlank() }
            ?.let { selectChannel(it, true) }
    }

    fun movePlaylist(playlist: Playlist, up: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            val list = _playlists.value.toMutableList()
            val index = list.indexOfFirst { it.id == playlist.id }
            if (index == -1) return@launch
            val targetIndex = if (up) index - 1 else index + 1
            if (targetIndex in list.indices) {
                val other = list[targetIndex]
                list[index] = other.copy(displayOrder = playlist.displayOrder)
                list[targetIndex] = playlist.copy(displayOrder = other.displayOrder)
                playlistDao.updatePlaylists(list)
            }
        }
    }

    fun selectChannel(channel: Channel, enableSidebar: Boolean = true) {
        if (channel.streamUrl.isBlank()) return
        _currentPlayingChannel.value = channel
        _isSidebarEnabled.value = enableSidebar
        if (enableSidebar) loadChannelsForPlaylist(channel.playlistId)
        viewModelScope.launch(Dispatchers.IO) {
            channelDao.setLastWatched(channel.id, System.currentTimeMillis())
        }
    }

    fun addPlaylistFromUrl(name: String, url: String, epgUrl: String) {
        viewModelScope.launch(Dispatchers.IO) {
            importWithFeedback {
                repository.addPlaylist(Playlist(name = name, url = url, epgUrl = epgUrl))
            }
        }
    }

    fun addPlaylistFromLocalFile(name: String, uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            importWithFeedback {
                val input = getApplication<Application>().contentResolver.openInputStream(uri)
                    ?: error("Cannot read playlist file")
                val playlist = Playlist(name = name, url = uri.toString(), type = PlaylistType.LOCAL)
                repository.addPlaylist(playlist, repository.readFile(input))
            }
        }
    }

    private suspend fun importWithFeedback(action: suspend () -> PlaylistRepository.ImportSummary?) {
        try {
            val result = action() ?: return
            showToast(getApplication<Application>().getString(
                R.string.playlist_import_summary, result.imported, result.failed, result.unmatched, result.unavailable
            ))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            showToast(getApplication<Application>().getString(R.string.playlist_import_failed))
        }
    }

    fun editPlaylist(playlist: Playlist, newName: String, newEpgUrl: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val epg = newEpgUrl.trim()
            if (epg.isNotEmpty() && PlaylistParser.httpUrl(epg) == null) {
                showToast(getApplication<Application>().getString(R.string.epg_invalid_url))
                return@launch
            }
            val latest = playlistDao.getPlaylist(playlist.id) ?: return@launch
            playlistDao.insertPlaylist(latest.copy(name = newName, epgUrl = epg))
        }
    }

    fun clearSearchQuery() { _searchQuery.value = "" }
    fun setSearchQuery(query: String) { _searchQuery.value = query }
    private suspend fun showToast(message: String) { withContext(Dispatchers.Main) { Toast.makeText(getApplication(), message, Toast.LENGTH_SHORT).show() } }
    fun deletePlaylist(playlist: Playlist) {
        viewModelScope.launch(Dispatchers.IO) { repository.delete(playlist) }
    }

    fun toggleFavorite(channel: Channel) {
        viewModelScope.launch(Dispatchers.IO) {
            channelDao.toggleFavorite(channel.id)
            val playing = _currentPlayingChannel.value
            if (playing?.id == channel.id) _currentPlayingChannel.value = playing.copy(isFavorite = !playing.isFavorite)
        }
    }

    fun refreshPlaylist(playlist: Playlist) {
        viewModelScope.launch(Dispatchers.IO) { importWithFeedback { repository.refresh(playlist) } }
    }

    fun refreshAllPlaylists() {
        viewModelScope.launch(Dispatchers.IO) {
            _playlists.value.forEach { playlist -> importWithFeedback { repository.refresh(playlist) } }
        }
    }
}
