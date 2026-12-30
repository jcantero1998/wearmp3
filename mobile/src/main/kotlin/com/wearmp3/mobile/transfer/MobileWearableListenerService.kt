package com.wearmp3.mobile.transfer

import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.WearableListenerService
import com.wearmp3.mobile.WearMp3MobileApplication
import com.wearmp3.shared.WearDataPaths
import com.wearmp3.shared.model.FallbackChannelRequest
import com.wearmp3.shared.model.TransferProgress
import com.wearmp3.shared.serialization.WearJson
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class MobileWearableListenerService : WearableListenerService() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onMessageReceived(event: MessageEvent) {
        val engine = WearMp3MobileApplication.from(this).transferEngine
        when (event.path) {
            WearDataPaths.CMD_TRANSFER_PROGRESS -> {
                runCatching { WearJson.decodeFromBytes<TransferProgress>(event.data) }
                    .onSuccess { progress -> engine.onRemoteProgress(progress) }
            }

            WearDataPaths.CMD_FALLBACK_CHANNEL -> {
                runCatching { WearJson.decodeFromBytes<FallbackChannelRequest>(event.data) }
                    .onSuccess { request ->
                        serviceScope.launch {
                            engine.handleFallbackRequest(event.sourceNodeId, request)
                        }
                    }
            }

            WearDataPaths.CMD_CANCEL_TRANSFER -> {
                serviceScope.launch {
                    engine.cancelTransfer(targetNodeId = null)
                }
            }
        }
    }
}
