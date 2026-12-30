package com.wearmp3.shared.model

import kotlinx.serialization.Serializable

@Serializable
enum class TransferTransport {
    WIFI_HTTP,
    BLUETOOTH_CHANNEL,
}

@Serializable
enum class TransferStatus {
    QUEUED,
    CONNECTING,
    TRANSFERRING,
    COMPLETED,
    FALLBACK_REQUESTED,
    FAILED,
    CANCELLED,
}

@Serializable
data class TransferProgress(
    val sessionId: String,
    val fileId: String,
    val bytesTransferred: Long,
    val totalBytes: Long,
    val status: TransferStatus,
    val transport: TransferTransport = TransferTransport.WIFI_HTTP,
    val errorMessage: String? = null,
) {
    val fraction: Float
        get() = when {
            status == TransferStatus.COMPLETED -> 1f
            totalBytes <= 0L -> 0f
            else -> (bytesTransferred.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
        }

    val percent: Int
        get() = (fraction * 100f).toInt().coerceIn(0, 100)
}
