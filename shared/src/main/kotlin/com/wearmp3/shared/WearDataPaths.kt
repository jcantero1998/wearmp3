package com.wearmp3.shared

/**
 * Capability names declared in each module's `res/values/wear.xml` under
 * `android_wear_capabilities` for discovery via Wearable `CapabilityClient`.
 */
object WearCapabilities {
    const val MOBILE = "wearmp3_mobile"
    const val WEAR = "wearmp3_wear"
}

/**
 * Data Layer paths and keys shared between `:mobile` and `:wear`.
 *
 * Control plane uses `MessageClient` (`/cmd/...`), lightweight state sync uses
 * `DataClient` (`/state/library`), and Bluetooth fallback streams use `ChannelClient`
 * (`/transfer/{fileId}`). MP3 binaries are NEVER placed in `DataClient`.
 */
object WearDataPaths {
    const val CMD_START_TRANSFER = "/cmd/start_transfer"
    const val CMD_CANCEL_TRANSFER = "/cmd/cancel_transfer"
    const val CMD_TRANSFER_PROGRESS = "/cmd/transfer_progress"
    const val CMD_FALLBACK_CHANNEL = "/cmd/fallback_channel"
    const val CMD_DELETE_EPISODE = "/cmd/delete_episode"
    const val CMD_REQUEST_LIBRARY_SYNC = "/cmd/request_library_sync"

    const val STATE_LIBRARY = "/state/library"
    const val DATA_KEY_LIBRARY_JSON = "library_json"
    const val DATA_KEY_UPDATED_AT = "updated_at"

    const val CHANNEL_TRANSFER_PREFIX = "/transfer/"

    fun channelTransferPath(fileId: String): String = "$CHANNEL_TRANSFER_PREFIX$fileId"

    fun parseFileIdFromChannelPath(path: String): String? {
        if (!path.startsWith(CHANNEL_TRANSFER_PREFIX)) return null
        return path.removePrefix(CHANNEL_TRANSFER_PREFIX).takeIf { it.isNotBlank() }
    }
}

/**
 * SDK-forward-compatible permission constants for Android 17 / Wear OS 7 local network access.
 */
object WearPermissions {
    const val ACCESS_LOCAL_NETWORK = "android.permission.ACCESS_LOCAL_NETWORK"
    const val SDK_INT_ANDROID_17 = 37
}
