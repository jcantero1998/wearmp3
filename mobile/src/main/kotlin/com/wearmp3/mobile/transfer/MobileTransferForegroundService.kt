package com.wearmp3.mobile.transfer

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.wearmp3.mobile.R
import com.wearmp3.mobile.WearMp3MobileApplication
import com.wearmp3.shared.model.TransferStatus
import com.wearmp3.shared.model.TransferTransport
import com.wearmp3.shared.transfer.TransferSessionState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class MobileTransferForegroundService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var observeJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val engine = WearMp3MobileApplication.from(this).transferEngine

        if (intent?.action == ACTION_CANCEL) {
            serviceScope.launch {
                engine.cancelTransfer()
                stopSelf()
            }
            return START_NOT_STICKY
        }

        startInForeground(buildNotification(engine.sessionState.value))

        if (observeJob?.isActive != true) {
            observeJob = serviceScope.launch {
                engine.sessionState.collectLatest { state ->
                    val nm = getSystemService(NotificationManager::class.java)
                    nm.notify(NOTIFICATION_ID, buildNotification(state))
                    if (!state.isActive) {
                        stopForeground(STOP_FOREGROUND_REMOVE)
                        stopSelf()
                    }
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        observeJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun startInForeground(notification: Notification) {
        val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgsType)
    }

    private fun buildNotification(state: TransferSessionState): Notification {
        val transportLabel = getString(
            when (state.activeTransport) {
                TransferTransport.WIFI_HTTP -> R.string.transport_wifi_fast
                TransferTransport.BLUETOOTH_CHANNEL -> R.string.transport_bluetooth_fallback
            },
        )
        val items = state.progressByFileId.values
        val completed = items.count { it.status == TransferStatus.COMPLETED }
        val total = items.size
        val averagePercent = if (total == 0) 0 else items.sumOf { it.percent } / total

        val cancelIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, MobileTransferForegroundService::class.java).apply {
                action = ACTION_CANCEL
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_upload)
            .setContentTitle(getString(R.string.notification_transfer_title, transportLabel))
            .setContentText(
                if (total > 0) {
                    getString(R.string.notification_transfer_progress, completed, total, averagePercent)
                } else {
                    getString(R.string.notification_transfer_preparing)
                },
            )
            .setProgress(100, averagePercent, total == 0)
            .setOngoing(true)
            .addAction(0, getString(R.string.action_cancel), cancelIntent)
            .build()
    }

    private fun ensureNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notification_channel_transfers),
            NotificationManager.IMPORTANCE_LOW,
        )
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    companion object {
        const val ACTION_CANCEL = "com.wearmp3.mobile.action.CANCEL_TRANSFER"
        private const val CHANNEL_ID = "wearmp3_mobile_transfer"
        private const val NOTIFICATION_ID = 1001
    }
}
