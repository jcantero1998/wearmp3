package com.wearmp3.wear.data

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface EpisodeDao {
    @Query("SELECT * FROM episodes ORDER BY addedAt DESC")
    fun observeAll(): Flow<List<EpisodeEntity>>

    @Query("SELECT * FROM episodes ORDER BY addedAt DESC")
    suspend fun getAll(): List<EpisodeEntity>

    @Query("SELECT * FROM episodes WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): EpisodeEntity?

    @Query("SELECT * FROM episodes WHERE id = :id LIMIT 1")
    fun observeById(id: String): Flow<EpisodeEntity?>

    @Upsert
    suspend fun upsert(episode: EpisodeEntity)

    @Query(
        """
        UPDATE episodes
        SET positionMs = :positionMs,
            durationMs = :durationMs,
            isCompleted = :isCompleted
        WHERE id = :id
        """,
    )
    suspend fun updateProgress(
        id: String,
        positionMs: Long,
        durationMs: Long,
        isCompleted: Boolean,
    )

    @Query("UPDATE episodes SET playbackSpeed = :speed WHERE id = :id")
    suspend fun updatePlaybackSpeed(id: String, speed: Float)

    @Query("DELETE FROM episodes WHERE id = :id")
    suspend fun deleteById(id: String)
}
