package com.wearmp3.shared.model

import kotlinx.serialization.Serializable

@Serializable
data class EpisodeMetadata(
    val id: String,
    val fileName: String,
    val title: String,
    val artist: String,
    val durationMs: Long,
    val sizeBytes: Long,
    val sha256: String? = null,
)
