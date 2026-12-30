package com.wearmp3.shared.model

import kotlinx.serialization.Serializable

@Serializable
data class TransferOffer(
    val sessionId: String,
    val ip: String,
    val port: Int,
    val token: String,
    val files: List<EpisodeMetadata>,
)
