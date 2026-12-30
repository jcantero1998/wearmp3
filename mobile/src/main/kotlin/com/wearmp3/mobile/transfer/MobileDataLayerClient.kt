package com.wearmp3.mobile.transfer

import android.content.Context
import com.google.android.gms.wearable.CapabilityClient
import com.google.android.gms.wearable.DataClient
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.Wearable
import com.wearmp3.shared.WearCapabilities
import com.wearmp3.shared.WearDataPaths
import com.wearmp3.shared.model.DeleteEpisodeRequest
import com.wearmp3.shared.model.WatchLibraryState
import com.wearmp3.shared.serialization.WearJson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.InputStream

data class WatchNodeInfo(
    val id: String,
    val displayName: String,
    val isNearby: Boolean,
)

class MobileDataLayerClient(context: Context) {
    private val appContext = context.applicationContext
    private val capabilityClient = Wearable.getCapabilityClient(appContext)
    private val messageClient = Wearable.getMessageClient(appContext)
    private val dataClient = Wearable.getDataClient(appContext)
    private val channelClient = Wearable.getChannelClient(appContext)

    fun observeConnectedWatchNodes(): Flow<List<WatchNodeInfo>> = callbackFlow {
        fun emitFromCapabilityInfo(nodes: Set<com.google.android.gms.wearable.Node>) {
            val mapped = nodes
                .map { WatchNodeInfo(id = it.id, displayName = it.displayName, isNearby = it.isNearby) }
                .sortedWith(compareByDescending<WatchNodeInfo> { it.isNearby }.thenBy { it.displayName })
            trySend(mapped)
        }

        val listener = CapabilityClient.OnCapabilityChangedListener { info ->
            emitFromCapabilityInfo(info.nodes)
        }
        capabilityClient.addListener(listener, WearCapabilities.WEAR)

        launch {
            runCatching {
                capabilityClient.getCapability(WearCapabilities.WEAR, CapabilityClient.FILTER_REACHABLE).await()
            }.onSuccess { info ->
                emitFromCapabilityInfo(info.nodes)
            }.onFailure {
                trySend(emptyList())
            }
        }

        awaitClose {
            capabilityClient.removeListener(listener, WearCapabilities.WEAR)
        }
    }

    suspend fun sendCommand(nodeId: String, path: String, payload: ByteArray) {
        messageClient.sendMessage(nodeId, path, payload).await()
    }

    suspend fun streamFileOverChannel(
        nodeId: String,
        fileId: String,
        inputStream: InputStream,
        totalBytes: Long,
        onProgress: suspend (Long) -> Unit,
    ) = withContext(Dispatchers.IO) {
        val channel = channelClient.openChannel(nodeId, WearDataPaths.channelTransferPath(fileId)).await()
        try {
            val outputStream = channelClient.getOutputStream(channel).await()
            outputStream.use { out ->
                val buffer = ByteArray(CHANNEL_BUFFER_BYTES)
                var transferred = 0L
                var lastReportedPercent = -1
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val read = inputStream.read(buffer)
                    if (read <= 0) break
                    out.write(buffer, 0, read)
                    transferred += read
                    if (totalBytes > 0L) {
                        val percent = ((transferred * 100L) / totalBytes).toInt()
                        if (percent >= lastReportedPercent + PROGRESS_STEP_PERCENT || transferred >= totalBytes) {
                            lastReportedPercent = percent
                            onProgress(transferred)
                        }
                    }
                }
                out.flush()
            }
        } finally {
            runCatching { channelClient.close(channel).await() }
        }
    }

    fun observeWatchLibraryState(): Flow<WatchLibraryState> = callbackFlow {
        fun decodeAndEmit(dataItem: com.google.android.gms.wearable.DataItem) {
            if (dataItem.uri.path != WearDataPaths.STATE_LIBRARY) return
            val map = DataMapItem.fromDataItem(dataItem).dataMap
            val json = map.getString(WearDataPaths.DATA_KEY_LIBRARY_JSON) ?: return
            runCatching { WearJson.decodeFromString<WatchLibraryState>(json) }
                .onSuccess { trySend(it) }
        }

        val listener = DataClient.OnDataChangedListener { events ->
            try {
                for (event in events) {
                    if (event.type == DataEvent.TYPE_CHANGED) {
                        decodeAndEmit(event.dataItem)
                    }
                }
            } finally {
                events.release()
            }
        }
        dataClient.addListener(listener)

        launch {
            runCatching {
                val items = dataClient.dataItems.await()
                try {
                    for (item in items) {
                        decodeAndEmit(item)
                    }
                } finally {
                    items.release()
                }
            }
        }

        awaitClose {
            dataClient.removeListener(listener)
        }
    }

    suspend fun requestDeleteEpisode(nodeId: String, episodeId: String) {
        val payload = WearJson.encodeToBytes(DeleteEpisodeRequest(episodeId))
        sendCommand(nodeId, WearDataPaths.CMD_DELETE_EPISODE, payload)
    }

    suspend fun requestLibrarySync(nodeId: String) {
        sendCommand(nodeId, WearDataPaths.CMD_REQUEST_LIBRARY_SYNC, ByteArray(0))
    }

    companion object {
        private const val CHANNEL_BUFFER_BYTES = 32 * 1024
        private const val PROGRESS_STEP_PERCENT = 5
    }
}
