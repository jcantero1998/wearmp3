package com.wearmp3.wear.transfer

import android.content.Intent
import androidx.core.content.ContextCompat
import com.google.android.gms.wearable.ChannelClient
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.WearableListenerService
import com.wearmp3.shared.WearDataPaths
import com.wearmp3.shared.model.CancelTransferRequest
import com.wearmp3.shared.model.DeleteEpisodeRequest
import com.wearmp3.shared.serialization.WearJson
import com.wearmp3.wear.WearMp3Application
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class WatchWearableListenerService : WearableListenerService() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onMessageReceived(event: MessageEvent) {
        val container = WearMp3Application.from(this)
        when (event.path) {
            WearDataPaths.CMD_START_TRANSFER -> {
                val intent = Intent(this, WatchTransferForegroundService::class.java).apply {
                    action = WatchTransferForegroundService.ACTION_RECEIVE_OFFER
                    putExtra(WatchTransferForegroundService.EXTRA_SENDER_NODE_ID, event.sourceNodeId)
                    putExtra(WatchTransferForegroundService.EXTRA_OFFER_JSON, event.data.decodeToString())
                }
                ContextCompat.startForegroundService(this, intent)
            }

            WearDataPaths.CMD_CANCEL_TRANSFER -> {
                val sessionId = runCatching {
                    WearJson.decodeFromBytes<CancelTransferRequest>(event.data).sessionId
                }.getOrNull()
                val intent = Intent(this, WatchTransferForegroundService::class.java).apply {
                    action = WatchTransferForegroundService.ACTION_CANCEL
                    putExtra(WatchTransferForegroundService.EXTRA_SESSION_ID, sessionId)
                }
                ContextCompat.startForegroundService(this, intent)
            }

            WearDataPaths.CMD_DELETE_EPISODE -> {
                val request = runCatching {
                    WearJson.decodeFromBytes<DeleteEpisodeRequest>(event.data)
                }.getOrNull() ?: return
                serviceScope.launch {
                    container.episodeRepository.deleteEpisode(request.episodeId)
                    container.libraryPublisher.publishNow()
                }
            }

            WearDataPaths.CMD_REQUEST_LIBRARY_SYNC -> {
                serviceScope.launch {
                    container.libraryPublisher.publishNow()
                }
            }
        }
    }

    override fun onChannelOpened(channel: ChannelClient.Channel) {
        val fileId = WearDataPaths.parseFileIdFromChannelPath(channel.path) ?: return
        val container = WearMp3Application.from(this)
        val handoffKey = container.channelStreamHandoff.put(fileId, channel)
        val intent = Intent(this, WatchTransferForegroundService::class.java).apply {
            action = WatchTransferForegroundService.ACTION_RECEIVE_CHANNEL
            putExtra(WatchTransferForegroundService.EXTRA_HANDOFF_KEY, handoffKey)
        }
        ContextCompat.startForegroundService(this, intent)
    }
}
