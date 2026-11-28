package io.github.mario2712.dropcrate.ui.player

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.mario2712.dropcrate.data.db.QueueEntity
import io.github.mario2712.dropcrate.data.db.UserSongStateEntity
import io.github.mario2712.dropcrate.data.queue.QueueRepository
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
) : ViewModel() {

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
        viewModelScope.launch { queues.cleanup() }
    }

    fun play(source: QueueSource, songIds: List<String>, startIndex: Int) = player.play(source, songIds, startIndex)
    fun togglePlayPause() = player.togglePlayPause()
    fun next() = player.next()
    fun previous() = player.previous()
    fun seekTo(ms: Long) = player.seekTo(ms)
    fun skipTo(index: Int) = player.skipTo(index)
    fun cycleRepeat() = player.cycleRepeat()
    fun toggleShuffle() = player.toggleShuffle()
    fun toggleFavorite() { state.value.songId?.let(player::toggleFavorite) }
    fun switchQueue(queueId: Long) = player.switchTo(queueId)
    fun removeItem(index: Int) = player.removeItem(index)
    fun moveItem(from: Int, to: Int) = player.moveItem(from, to)

    suspend fun lyrics(songId: String): String? = player.lyrics(songId)

    fun observeUserState(songId: String): Flow<UserSongStateEntity?> = player.observeUserState(songId)
}
