package com.wearmp3.wear.transfer

import android.content.Context
import com.google.android.gms.wearable.Wearable
import com.wearmp3.shared.WearDataPaths
import com.wearmp3.shared.model.FallbackChannelRequest
import com.wearmp3.shared.model.TransferProgress
import com.wearmp3.shared.serialization.WearJson
import kotlinx.coroutines.tasks.await

interface WatchControlPlane {
    suspend fun sendProgress(targetNodeId: String, progress: TransferProgress)
    suspend fun requestFallbackChannel(targetNodeId: String, request: FallbackChannelRequest)
}

class PlayServicesWatchControlPlane(context: Context) : WatchControlPlane {
    private val messageClient = Wearable.getMessageClient(context.applicationContext)

    override suspend fun sendProgress(targetNodeId: String, progress: TransferProgress) {
        runCatching {
            messageClient.sendMessage(
                targetNodeId,
                WearDataPaths.CMD_TRANSFER_PROGRESS,
                WearJson.encodeToBytes(progress),
            ).await()
        }
    }

    override suspend fun requestFallbackChannel(
        targetNodeId: String,
        request: FallbackChannelRequest,
    ) {
        runCatching {
            messageClient.sendMessage(
                targetNodeId,
                WearDataPaths.CMD_FALLBACK_CHANNEL,
                WearJson.encodeToBytes(request),
            ).await()
        }
    }
}
