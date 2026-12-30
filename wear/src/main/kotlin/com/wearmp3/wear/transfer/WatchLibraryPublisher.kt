package com.wearmp3.wear.transfer

import android.content.Context
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import com.wearmp3.shared.WearDataPaths
import com.wearmp3.shared.serialization.WearJson
import com.wearmp3.wear.data.EpisodeRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

/**
 * Publishes lightweight `/state/library` JSON snapshots to `DataClient`.
 * MP3 binaries are NEVER written to `DataClient`.
 */
class WatchLibraryPublisher(
    context: Context,
    private val repository: EpisodeRepository,
) {
    private val dataClient = Wearable.getDataClient(context.applicationContext)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var scheduledJob: Job? = null

    fun schedulePublish(debounceMs: Long = DEFAULT_DEBOUNCE_MS) {
        scheduledJob?.cancel()
        scheduledJob = scope.launch {
            delay(debounceMs)
            publishNow()
        }
    }

    suspend fun publishNow() {
        runCatching {
            val state = repository.buildWatchLibraryState()
            val json = WearJson.encodeToString(state)
            val request = PutDataMapRequest.create(WearDataPaths.STATE_LIBRARY).apply {
                dataMap.putString(WearDataPaths.DATA_KEY_LIBRARY_JSON, json)
                dataMap.putLong(WearDataPaths.DATA_KEY_UPDATED_AT, state.updatedAtMs)
            }.asPutDataRequest().setUrgent()
            dataClient.putDataItem(request).await()
        }
    }

    companion object {
        private const val DEFAULT_DEBOUNCE_MS = 400L
    }
}
