package com.wearmp3.wear.data

import android.content.Context
import android.os.StatFs
import com.wearmp3.shared.model.WatchLibraryState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File

class EpisodeRepository(
    context: Context,
    private val dao: EpisodeDao,
    private val settings: WearPlaybackSettings,
) {
    val episodesDir: File = File(context.applicationContext.filesDir, EPISODES_DIR_NAME).apply {
        mkdirs()
    }

    /**
     * Phase 3 hook invoked whenever the persisted watch library changes (add/delete/complete),
     * used to publish updated `/state/library` snapshots via `DataClient`.
     */
    @Volatile
    var onLibraryChanged: (() -> Unit)? = null

    fun episodeFile(id: String): File = File(episodesDir, "$id.mp3")

    fun tempEpisodeFile(id: String): File = File(episodesDir, "$id.mp3.tmp")

    fun observeEpisodes(): Flow<List<EpisodeEntity>> = dao.observeAll()

    suspend fun getEpisode(id: String): EpisodeEntity? = withContext(Dispatchers.IO) {
        dao.getById(id)
    }

    suspend fun upsertEpisode(episode: EpisodeEntity) = withContext(Dispatchers.IO) {
        dao.upsert(episode)
        onLibraryChanged?.invoke()
    }

    suspend fun updatePlaybackSpeed(id: String, speed: Float) = withContext(Dispatchers.IO) {
        dao.updatePlaybackSpeed(id, speed)
    }

    /**
     * Persists playback progress and returns `true` when the episode reaches the completion
     * threshold (98% of total duration).
     */
    suspend fun saveProgress(
        id: String,
        positionMs: Long,
        durationMs: Long,
        forceCompleted: Boolean = false,
    ): Boolean = withContext(Dispatchers.IO) {
        val existing = dao.getById(id) ?: return@withContext false
        val effectiveDuration = if (durationMs > 0L) durationMs else existing.durationMs
        val clampedPosition = positionMs.coerceAtLeast(0L).let { pos ->
            if (effectiveDuration > 0L) pos.coerceAtMost(effectiveDuration) else pos
        }
        val completed = forceCompleted || isCompletionThresholdReached(clampedPosition, effectiveDuration)
        dao.updateProgress(
            id = id,
            positionMs = clampedPosition,
            durationMs = effectiveDuration,
            isCompleted = completed,
        )
        if (completed && !existing.isCompleted) {
            onLibraryChanged?.invoke()
        }
        completed
    }

    suspend fun deleteEpisode(id: String) = withContext(Dispatchers.IO) {
        val existing = dao.getById(id)
        dao.deleteById(id)
        episodeFile(id).delete()
        tempEpisodeFile(id).delete()
        if (existing != null) {
            val storedFile = File(existing.filePath)
            if (storedFile.exists() && storedFile.absolutePath != episodeFile(id).absolutePath) {
                storedFile.delete()
            }
        }
        onLibraryChanged?.invoke()
    }

    fun getStorageStats(): Pair<Long, Long> {
        episodesDir.mkdirs()
        val statFs = StatFs(episodesDir.absolutePath)
        return statFs.availableBytes to statFs.totalBytes
    }

    suspend fun buildWatchLibraryState(): WatchLibraryState = withContext(Dispatchers.IO) {
        val episodes = dao.getAll().map { it.toWatchEpisodeSummary() }
        val (freeBytes, totalBytes) = getStorageStats()
        WatchLibraryState(
            episodes = episodes,
            freeStorageBytes = freeBytes,
            totalStorageBytes = totalBytes,
            updatedAtMs = System.currentTimeMillis(),
        )
    }

    fun isAutoDeleteEnabled(): Boolean = settings.autoDeleteOnComplete.value

    companion object {
        const val EPISODES_DIR_NAME = "episodes"
        const val AUTO_DELETE_COMPLETION_THRESHOLD = 0.98

        fun isCompletionThresholdReached(positionMs: Long, durationMs: Long): Boolean {
            if (durationMs <= 0L) return false
            return positionMs >= (durationMs * AUTO_DELETE_COMPLETION_THRESHOLD).toLong()
        }
    }
}
