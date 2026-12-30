package com.wearmp3.wear.data

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.wearmp3.shared.model.WatchEpisodeSummary

@Entity(tableName = "episodes")
data class EpisodeEntity(
    @PrimaryKey val id: String,
    val title: String,
    val artist: String,
    val filePath: String,
    val durationMs: Long,
    val positionMs: Long = 0L,
    val playbackSpeed: Float = 1.0f,
    val sizeBytes: Long = 0L,
    val addedAt: Long = System.currentTimeMillis(),
    val isCompleted: Boolean = false,
)

fun EpisodeEntity.toWatchEpisodeSummary(): WatchEpisodeSummary = WatchEpisodeSummary(
    id = id,
    title = title,
    artist = artist,
    durationMs = durationMs,
    positionMs = positionMs,
    sizeBytes = sizeBytes,
    isCompleted = isCompleted,
    addedAt = addedAt,
)
