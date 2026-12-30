package com.wearmp3.shared.model

import kotlinx.serialization.Serializable

@Serializable
data class FallbackChannelRequest(
    val sessionId: String,
    val fileId: String,
    val reason: String,
)

@Serializable
data class CancelTransferRequest(
    val sessionId: String,
    val fileId: String? = null,
)

@Serializable
data class DeleteEpisodeRequest(
    val episodeId: String,
)
