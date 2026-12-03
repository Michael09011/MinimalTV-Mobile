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
import com.example.minimaltv.data.model.EpgProgram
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

    private val epgCache = mutableMapOf<String, List<EpgProgram>>()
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
        if (_currentPlaylistId.value == playlistId && _selectedChannels.value.isNotEmpty()) return
        
        _currentPlaylistId.value = playlistId
        _selectedChannels.value = emptyList()
        channelLoadJob?.cancel()
        
        channelLoadJob = viewModelScope.launch {
            channelDao.getChannelsByPlaylist(playlistId).collect { channels ->
                val playlist = _playlists.value.find { it.id == playlistId }
                val updatedChannels = if (settingsManager.isEpgEnabled.value && playlist != null && playlist.epgUrl.isNotEmpty()) {
                    matchEpg(channels, playlist)
                } else {
                    channels
                }
                _selectedChannels.value = updatedChannels
            }
        }
    }

    private suspend fun matchEpg(channels: List<Channel>, playlist: Playlist): List<Channel> {
        val programs = epgCache[playlist.epgUrl] ?: withContext(Dispatchers.IO) {
            try {
                URL(playlist.epgUrl).openStream().use { EpgParser.parse(it) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                null
            }
        }?.also { epgCache[playlist.epgUrl] = it } ?: return channels

        if (programs.isEmpty()) return channels
        return withContext(Dispatchers.Default) {
            val now = System.currentTimeMillis()
            val currentByChannel = mutableMapOf<String, EpgProgram>()
            for (program in programs) {
                if (now in program.startTime..program.endTime) {
                    currentByChannel.putIfAbsent(program.channelId, program)
                }
            }
            channels.map { channel ->
                val title = (currentByChannel[channel.tvgId] ?: currentByChannel[channel.name])?.title
                if (channel.currentProgram == title) channel else channel.copy(currentProgram = title)
            }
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
            val updatedPlaylist = playlist.copy(name = newName, epgUrl = newEpgUrl)
            playlistDao.insertPlaylist(updatedPlaylist)
            // EPG 캐시 무효화
            withContext(Dispatchers.Main) { epgCache.remove(playlist.epgUrl) }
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
