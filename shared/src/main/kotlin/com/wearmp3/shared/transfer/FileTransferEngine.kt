package com.wearmp3.shared.transfer

import com.wearmp3.shared.model.EpisodeMetadata
import com.wearmp3.shared.model.FallbackChannelRequest
import com.wearmp3.shared.model.TransferOffer
import com.wearmp3.shared.model.TransferProgress
import com.wearmp3.shared.model.TransferTransport
import kotlinx.coroutines.flow.StateFlow
import java.io.InputStream

data class TransferSourceItem(
    val metadata: EpisodeMetadata,
    val contentUriString: String,
)

data class TransferSessionState(
    val sessionId: String? = null,
    val isActive: Boolean = false,
    val activeTransport: TransferTransport = TransferTransport.WIFI_HTTP,
    val progressByFileId: Map<String, TransferProgress> = emptyMap(),
    val errorMessage: String? = null,
)

/**
 * Abstraction separating the Wearable Data Layer control plane from the hybrid data plane
 * (primary local Wi-Fi HTTP server with automatic Bluetooth `ChannelClient` fallback).
 */
interface FileTransferEngine {
    val sessionState: StateFlow<TransferSessionState>

    suspend fun startTransfer(targetNodeId: String, items: List<TransferSourceItem>)

    suspend fun handleFallbackRequest(targetNodeId: String, request: FallbackChannelRequest)

    suspend fun cancelTransfer(targetNodeId: String? = null)

    fun onRemoteProgress(progress: TransferProgress)
}

/**
 * Watch-side abstraction for receiving episodes via Wi-Fi HTTP pull or Bluetooth `ChannelClient`.
 */
interface WatchTransferReceiver {
    suspend fun handleTransferOffer(senderNodeId: String, offer: TransferOffer)

    suspend fun handleChannelStream(
        fileId: String,
        inputStream: InputStream,
        expectedSizeBytes: Long?,
        expectedSha256: String?,
    )

    suspend fun cancelActiveTransfer(sessionId: String? = null)
}
