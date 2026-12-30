package com.wearmp3.wear.playback

import android.app.PendingIntent
import android.content.Intent
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.wearmp3.wear.MainActivity
import com.wearmp3.wear.WearMp3Application
import com.wearmp3.wear.data.EpisodeRepository
import com.wearmp3.wear.data.WearPlaybackSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull

@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private lateinit var repository: EpisodeRepository
    private lateinit var settings: WearPlaybackSettings
    private lateinit var player: ExoPlayer
    private var mediaSession: MediaSession? = null
    private var periodicSaveJob: Job? = null

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) {
                startPeriodicPositionSave()
            } else {
                stopPeriodicPositionSave()
                persistCurrentPosition()
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            val forceCompleted = playbackState == Player.STATE_ENDED
            persistCurrentPosition(forceCompleted = forceCompleted)
        }

        override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
            AudioOffloadController.applyForSpeed(player, playbackParameters.speed)
            val mediaId = player.currentMediaItem?.mediaId ?: return
            serviceScope.launch {
                repository.updatePlaybackSpeed(mediaId, playbackParameters.speed)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        val container = WearMp3Application.from(this)
        repository = container.episodeRepository
        settings = container.settings

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH)
            .build()

        player = ExoPlayer.Builder(this)
            .setAudioAttributes(audioAttributes, /* handleAudioFocus = */ true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .setSeekBackIncrementMs(SEEK_BACK_INCREMENT_MS)
            .setSeekForwardIncrementMs(SEEK_FORWARD_INCREMENT_MS)
            .build()
            .also { exoPlayer ->
                AudioOffloadController.applyForSpeed(exoPlayer, 1.0f)
                exoPlayer.addListener(playerListener)
            }

        val sessionActivityIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        mediaSession = MediaSession.Builder(this, player)
            .setSessionActivity(sessionActivityIntent)
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? =
        mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        persistCurrentPosition()
        if (!player.playWhenReady || player.mediaItemCount == 0 || player.playbackState == Player.STATE_ENDED) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        stopPeriodicPositionSave()
        val snapshot = capturePlaybackSnapshot(forceCompleted = player.playbackState == Player.STATE_ENDED)
        if (snapshot != null) {
            runBlocking {
                withTimeoutOrNull(DESTROY_PERSIST_TIMEOUT_MS) {
                    repository.saveProgress(
                        id = snapshot.mediaId,
                        positionMs = snapshot.positionMs,
                        durationMs = snapshot.durationMs,
                        forceCompleted = snapshot.forceCompleted,
                    )
                }
            }
        }
        player.removeListener(playerListener)
        mediaSession?.release()
        mediaSession = null
        player.release()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun startPeriodicPositionSave() {
        if (periodicSaveJob?.isActive == true) return
        periodicSaveJob = serviceScope.launch {
            while (isActive && player.isPlaying) {
                delay(POSITION_SAVE_INTERVAL_MS)
                persistCurrentPosition()
            }
        }
    }

    private fun stopPeriodicPositionSave() {
        periodicSaveJob?.cancel()
        periodicSaveJob = null
    }

    private fun persistCurrentPosition(forceCompleted: Boolean = false) {
        val snapshot = capturePlaybackSnapshot(forceCompleted) ?: return
        serviceScope.launch {
            val completed = repository.saveProgress(
                id = snapshot.mediaId,
                positionMs = snapshot.positionMs,
                durationMs = snapshot.durationMs,
                forceCompleted = snapshot.forceCompleted,
            )
            if (completed && settings.autoDeleteOnComplete.value) {
                if (player.currentMediaItem?.mediaId == snapshot.mediaId) {
                    player.stop()
                    player.clearMediaItems()
                }
                repository.deleteEpisode(snapshot.mediaId)
            }
        }
    }

    private fun capturePlaybackSnapshot(forceCompleted: Boolean): PlaybackSnapshot? {
        val mediaId = player.currentMediaItem?.mediaId ?: return null
        val durationMs = player.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: 0L
        val rawPos = player.currentPosition.coerceAtLeast(0L)
        val positionMs = if (forceCompleted && durationMs > 0L) durationMs else rawPos
        return PlaybackSnapshot(
            mediaId = mediaId,
            positionMs = positionMs,
            durationMs = durationMs,
            forceCompleted = forceCompleted,
        )
    }

    private data class PlaybackSnapshot(
        val mediaId: String,
        val positionMs: Long,
        val durationMs: Long,
        val forceCompleted: Boolean,
    )

    companion object {
        const val SEEK_BACK_INCREMENT_MS = 15_000L
        const val SEEK_FORWARD_INCREMENT_MS = 30_000L
        private const val POSITION_SAVE_INTERVAL_MS = 5_000L
        private const val DESTROY_PERSIST_TIMEOUT_MS = 1_500L
    }
}
