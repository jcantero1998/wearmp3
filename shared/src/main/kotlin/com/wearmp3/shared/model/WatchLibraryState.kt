package com.wearmp3.shared.model

import kotlinx.serialization.Serializable

@Serializable
data class WatchEpisodeSummary(
    val id: String,
    val title: String,
    val artist: String,
    val durationMs: Long,
    val positionMs: Long,
    val sizeBytes: Long,
    val isCompleted: Boolean = false,
    val addedAt: Long = 0L,
)

@Serializable
data class WatchLibraryState(
    val episodes: List<WatchEpisodeSummary> = emptyList(),
    val freeStorageBytes: Long = 0L,
    val totalStorageBytes: Long = 0L,
    val updatedAtMs: Long = 0L,
)
