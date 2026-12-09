package io.github.mario2712.dropcrate.ui.player

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.mario2712.dropcrate.data.db.QueueEntity
import io.github.mario2712.dropcrate.data.db.UserSongStateEntity
import io.github.mario2712.dropcrate.data.queue.QueueRepository
import io.github.mario2712.dropcrate.data.library.LibrarySettings
import androidx.media3.common.MediaItem
import kotlinx.coroutines.flow.first
import io.github.mario2712.dropcrate.data.queue.QueueSource
import io.github.mario2712.dropcrate.playback.PlayerController
import io.github.mario2712.dropcrate.playback.PlayerState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class PlayerViewModel @Inject constructor(
    private val player: PlayerController,
    private val queues: QueueRepository,
    private val settings: LibrarySettings,
    private val network: io.github.mario2712.dropcrate.data.network.NetworkMonitor,
    private val browse: io.github.mario2712.dropcrate.data.db.BrowseDao,
) : ViewModel() {

    fun songDetails(songId: String) = browse.observeSongDetails(songId)

    /** Die Wiedergabe wartet auf Zustimmung zum Streamen über Hotspot / getaktetes WLAN. */
    val streamConfirmationRequested: StateFlow<Boolean> = network.confirmationRequested
    val permissions = network.permissions

    fun confirmStreaming() {
        network.confirmStreaming()
        player.resume()
    }

    fun declineStreaming() = network.dismissConfirmation()

    val state: StateFlow<PlayerState> = player.state

    val queueList: StateFlow<List<QueueEntity>> = queues.observeQueues().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Favoriten-Status des aktuellen Songs. */
    val currentUserState: StateFlow<UserSongStateEntity?> = player.state
        .map { it.songId }
        .distinctUntilChanged()
        .flatMapLatest { id -> if (id == null) flowOf(null) else player.observeUserState(id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    init {
        player.connect()
        viewModelScope.launch {
            val days = settings.queueCleanupDays.first()
            if (days > 0) queues.cleanup(days * 24L * 60 * 60 * 1000)
        }
    }

    fun play(source: QueueSource, songIds: List<String>, startIndex: Int) = player.play(source, songIds, startIndex)
    fun playAll(source: QueueSource, songIds: List<String>, shuffle: Boolean) = player.playAll(source, songIds, shuffle)
    fun togglePlayPause() = player.togglePlayPause()
    fun next() = player.next()
    fun previous() = player.previous()
    fun seekTo(ms: Long) = player.seekTo(ms)
    fun skipTo(index: Int) = player.skipTo(index)
    fun cycleRepeat() = player.cycleRepeat()
    fun toggleShuffle() = player.toggleShuffle()
    fun toggleFavorite() { state.value.songId?.let(player::toggleFavorite) }
    fun toggleFavorite(songId: String) = player.toggleFavorite(songId)
    fun setFavorite(songIds: Collection<String>, favorite: Boolean) = player.setFavorite(songIds, favorite)
    fun currentQueueSongIds(): List<String> = state.value.items.map { it.songId }
    fun switchQueue(queueId: Long) = player.switchTo(queueId)
    fun removeItem(index: Int): MediaItem? = player.removeItem(index)
    fun reinsertItem(index: Int, item: MediaItem) = player.reinsertItem(index, item)
    fun moveItem(from: Int, to: Int) = player.moveItem(from, to)
    fun addSongs(songIds: List<String>, next: Boolean, label: String, onDone: (io.github.mario2712.dropcrate.playback.QueueAddResult) -> Unit = {}) =
        player.addSongs(songIds, next, label, onDone)
    fun renameQueue(queueId: Long, name: String) = player.renameQueue(queueId, name)
    fun deleteQueue(queueId: Long) = player.deleteQueue(queueId)
    fun deleteOtherQueues() = player.deleteOtherQueues()
    fun reorderQueues(ids: List<Long>) = player.reorderQueues(ids)

    suspend fun lyrics(songId: String): String? = player.lyrics(songId)

    fun observeUserState(songId: String): Flow<UserSongStateEntity?> = player.observeUserState(songId)
}
