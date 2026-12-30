package com.wearmp3.wear.transfer

import com.google.android.gms.wearable.ChannelClient
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * In-process handoff registry passing opened `ChannelClient.Channel` objects safely
 * from `WatchWearableListenerService` into `WatchTransferForegroundService`.
 */
class ChannelStreamHandoff {
    data class Entry(
        val fileId: String,
        val channel: ChannelClient.Channel,
    )

    private val entries = ConcurrentHashMap<String, Entry>()

    fun put(fileId: String, channel: ChannelClient.Channel): String {
        val key = UUID.randomUUID().toString()
        entries[key] = Entry(fileId = fileId, channel = channel)
        return key
    }

    fun take(key: String): Entry? = entries.remove(key)
}
