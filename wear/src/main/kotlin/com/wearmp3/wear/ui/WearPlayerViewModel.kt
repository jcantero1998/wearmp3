package com.wearmp3.wear.ui

import android.app.Application
import android.content.ComponentName
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.wearmp3.wear.WearMp3Application
import com.wearmp3.wear.data.EpisodeEntity
import com.wearmp3.wear.data.EpisodeRepository
import com.wearmp3.wear.data.WearPlaybackSettings
import com.wearmp3.wear.playback.AudioOffloadController
import com.wearmp3.wear.playback.PlaybackService
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File

data class WearPlaybackUiState(
    val activeEpisodeId: String? = null,
    val title: String = "",
    val artist: String = "",
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val playbackSpeed: Float = 1.0f,
    val isAudioOffloadActive: Boolean = true,
    val hasActiveMedia: Boolean = false,
) {
    val progressFraction: Float
        get() = if (durationMs <= 0L) 0f else (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
}

class WearPlayerViewModel(
    application: Application,
    private val repository: EpisodeRepository,
    private val settings: WearPlaybackSettings,
) : AndroidViewModel(application) {

    val episodes: StateFlow<List<EpisodeEntity>> = repository.observeEpisodes()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = emptyList(),
        )

    val autoDeleteOnComplete: StateFlow<Boolean> = settings.autoDeleteOnComplete

    private val _uiState = MutableStateFlow(WearPlaybackUiState())
    val uiState: StateFlow<WearPlaybackUiState> = _uiState.asStateFlow()

    private var controller: MediaController? = null
    private var positionPollingJob: Job? = null

    private val playerListener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            syncFromController(player)
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) {
                startPositionPolling()
            } else {
                stopPositionPolling()
            }
            controller?.let(::syncFromController)
        }

        override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
            controller?.let(::syncFromController)
        }
    }

    init {
        viewModelScope.launch {
            connectController()
        }
    }

    private suspend fun connectController(): MediaController? {
        controller?.let { return it }
        return runCatching {
            val token = SessionToken(
                getApplication(),
                ComponentName(getApplication(), PlaybackService::class.java),
            )
            MediaController.Builder(getApplication(), token).buildAsync().await()
        }.getOrNull()?.also { connected ->
            controller = connected
            connected.addListener(playerListener)
            syncFromController(connected)
            if (connected.isPlaying) {
                startPositionPolling()
            }
        }
    }

    fun playEpisode(episode: EpisodeEntity) {
        viewModelScope.launch {
            val mediaController = connectController() ?: return@launch
            val currentId = mediaController.currentMediaItem?.mediaId
            if (currentId == episode.id && mediaController.playbackState != Player.STATE_ENDED) {
                mediaController.play()
                return@launch
            }

            val file = File(episode.filePath)
            val mediaItem = MediaItem.Builder()
                .setMediaId(episode.id)
                .setUri(Uri.fromFile(file))
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle(episode.title)
                        .setArtist(episode.artist)
                        .build(),
                )
                .build()

            val startPositionMs = if (episode.isCompleted) 0L else episode.positionMs.coerceAtLeast(0L)
            mediaController.setMediaItem(mediaItem, startPositionMs)
            mediaController.setPlaybackSpeed(episode.playbackSpeed)
            mediaController.prepare()
            mediaController.play()
        }
    }

    fun play() {
        controller?.play()
    }

    fun pause() {
        controller?.pause()
    }

    fun seekBack15s() {
        controller?.seekBack()
        controller?.let(::syncFromController)
    }

    fun seekForward30s() {
        controller?.seekForward()
        controller?.let(::syncFromController)
    }

    fun cyclePlaybackSpeed() {
        val currentSpeed = _uiState.value.playbackSpeed
        val nextSpeed = AudioOffloadController.nextSpeed(currentSpeed)
        controller?.setPlaybackSpeed(nextSpeed)
        _uiState.update {
            it.copy(
                playbackSpeed = nextSpeed,
                isAudioOffloadActive = AudioOffloadController.isOffloadEnabledForSpeed(nextSpeed),
            )
        }
        val activeId = _uiState.value.activeEpisodeId ?: return
        viewModelScope.launch {
            repository.updatePlaybackSpeed(activeId, nextSpeed)
        }
    }

    fun deleteEpisode(episodeId: String) {
        viewModelScope.launch {
            val mediaController = controller
            if (mediaController?.currentMediaItem?.mediaId == episodeId) {
                mediaController.stop()
                mediaController.clearMediaItems()
                syncFromController(mediaController)
            }
            repository.deleteEpisode(episodeId)
        }
    }

    fun setAutoDeleteOnComplete(enabled: Boolean) {
        settings.setAutoDeleteOnComplete(enabled)
    }

    private fun startPositionPolling() {
        if (positionPollingJob?.isActive == true) return
        positionPollingJob = viewModelScope.launch {
            while (isActive) {
                controller?.let { activeController ->
                    if (activeController.isPlaying) {
                        syncFromController(activeController)
                    } else {
                        stopPositionPolling()
                    }
                }
                delay(POSITION_POLL_INTERVAL_MS)
            }
        }
    }

    private fun stopPositionPolling() {
        positionPollingJob?.cancel()
        positionPollingJob = null
    }

    private fun syncFromController(player: Player) {
        val currentItem = player.currentMediaItem
        val metadata = currentItem?.mediaMetadata
        val speed = player.playbackParameters.speed
        val duration = player.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: 0L
        _uiState.value = WearPlaybackUiState(
            activeEpisodeId = currentItem?.mediaId,
            title = metadata?.title?.toString().orEmpty(),
            artist = metadata?.artist?.toString().orEmpty(),
            isPlaying = player.isPlaying,
            isBuffering = player.playbackState == Player.STATE_BUFFERING,
            positionMs = player.currentPosition.coerceAtLeast(0L),
            durationMs = duration,
            playbackSpeed = speed,
            isAudioOffloadActive = AudioOffloadController.isOffloadEnabledForSpeed(speed),
            hasActiveMedia = currentItem != null,
        )
    }

    override fun onCleared() {
        stopPositionPolling()
        controller?.removeListener(playerListener)
        controller?.release()
        controller = null
        super.onCleared()
    }

    companion object {
        private const val POSITION_POLL_INTERVAL_MS = 1_000L

        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as WearMp3Application
                WearPlayerViewModel(
                    application = app,
                    repository = app.container.episodeRepository,
                    settings = app.container.settings,
                )
            }
        }
    }
}
