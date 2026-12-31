package com.wearmp3.wear.transfer

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.google.android.gms.wearable.Wearable
import com.wearmp3.shared.model.TransferOffer
import com.wearmp3.shared.serialization.WearJson
import com.wearmp3.wear.R
import com.wearmp3.wear.WearMp3Application
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.util.concurrent.atomic.AtomicInteger

class WatchTransferForegroundService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val activeJobCount = AtomicInteger(0)
    private var activeOfferJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startInForeground(buildNotification(getString(R.string.notification_receiving_audio)))
        val container = WearMp3Application.from(this)

        when (intent?.action) {
            ACTION_CANCEL -> {
                val sessionId = intent.getStringExtra(EXTRA_SESSION_ID)
                activeOfferJob?.cancel()
                serviceScope.launch {
                    container.transferCoordinator.cancelActiveTransfer(sessionId)
                    stopIfIdle()
                }
            }

            ACTION_RECEIVE_OFFER -> {
                val senderNodeId = intent.getStringExtra(EXTRA_SENDER_NODE_ID)
                val offerJson = intent.getStringExtra(EXTRA_OFFER_JSON)
                val offer = offerJson?.let {
                    runCatching { WearJson.decodeFromString<TransferOffer>(it) }.getOrNull()
                }
                if (senderNodeId == null || offer == null) {
                    stopIfIdle()
                    return START_NOT_STICKY
                }

                activeJobCount.incrementAndGet()
                activeOfferJob = serviceScope.launch {
                    val wakeLock = acquireTransferWakeLock()
                    try {
                        updateNotification(getString(R.string.notification_downloading_wifi))
                        container.transferCoordinator.handleTransferOffer(senderNodeId, offer)
                    } finally {
                        releaseWakeLockSafely(wakeLock)
                        activeJobCount.decrementAndGet()
                        stopIfIdle()
                    }
                }
            }

            ACTION_RECEIVE_CHANNEL -> {
                val handoffKey = intent.getStringExtra(EXTRA_HANDOFF_KEY)
                val entry = handoffKey?.let { container.channelStreamHandoff.take(it) }
                if (entry == null) {
                    stopIfIdle()
                    return START_NOT_STICKY
                }

                val channelClient = Wearable.getChannelClient(this)
                activeJobCount.incrementAndGet()
                serviceScope.launch {
                    val wakeLock = acquireTransferWakeLock()
                    try {
                        updateNotification(getString(R.string.notification_receiving_bluetooth))
                        val inputStream = channelClient.getInputStream(entry.channel).await()
                        inputStream.use { stream ->
                            container.transferCoordinator.handleChannelStream(
                                fileId = entry.fileId,
                                inputStream = stream,
                                expectedSizeBytes = null,
                                expectedSha256 = null,
                            )
                        }
                    } finally {
                        runCatching { channelClient.close(entry.channel).await() }
                        releaseWakeLockSafely(wakeLock)
                        activeJobCount.decrementAndGet()
                        stopIfIdle()
                    }
                }
            }

            else -> stopIfIdle()
        }

        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun acquireTransferWakeLock(): PowerManager.WakeLock? {
        val powerManager = getSystemService(PowerManager::class.java) ?: return null
        return powerManager.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            WAKE_LOCK_TAG,
        ).apply {
            setReferenceCounted(false)
            acquire(WAKE_LOCK_TIMEOUT_MS)
        }
    }

    private fun releaseWakeLockSafely(wakeLock: PowerManager.WakeLock?) {
        runCatching {
            if (wakeLock?.isHeld == true) {
                wakeLock.release()
            }
        }
    }

    private fun stopIfIdle() {
        if (activeJobCount.get() <= 0) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private fun startInForeground(notification: Notification) {
        val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgsType)
    }

    private fun updateNotification(text: String) {
        getSystemService(NotificationManager::class.java)
            .notify(NOTIFICATION_ID, buildNotification(text))
    }

    private fun buildNotification(text: String): Notification =
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(text)
            .setOngoing(true)
            .build()

    private fun ensureNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notification_channel_downloads),
            NotificationManager.IMPORTANCE_LOW,
        )
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    companion object {
        const val ACTION_RECEIVE_OFFER = "com.wearmp3.wear.action.RECEIVE_OFFER"
        const val ACTION_RECEIVE_CHANNEL = "com.wearmp3.wear.action.RECEIVE_CHANNEL"
        const val ACTION_CANCEL = "com.wearmp3.wear.action.CANCEL_TRANSFER"

        const val EXTRA_SENDER_NODE_ID = "extra_sender_node_id"
        const val EXTRA_OFFER_JSON = "extra_offer_json"
        const val EXTRA_HANDOFF_KEY = "extra_handoff_key"
        const val EXTRA_SESSION_ID = "extra_session_id"

        private const val CHANNEL_ID = "wearmp3_watch_transfer"
        private const val NOTIFICATION_ID = 2001
        private const val WAKE_LOCK_TAG = "WearMP3:TransferWakeLock"
        private const val WAKE_LOCK_TIMEOUT_MS = 10L * 60L * 1_000L
    }
}
