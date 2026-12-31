package com.wearmp3.mobile.transfer

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import com.wearmp3.mobile.R
import com.wearmp3.shared.WearDataPaths
import com.wearmp3.shared.model.CancelTransferRequest
import com.wearmp3.shared.model.FallbackChannelRequest
import com.wearmp3.shared.model.TransferOffer
import com.wearmp3.shared.model.TransferProgress
import com.wearmp3.shared.model.TransferStatus
import com.wearmp3.shared.model.TransferTransport
import com.wearmp3.shared.serialization.WearJson
import com.wearmp3.shared.transfer.FileTransferEngine
import com.wearmp3.shared.transfer.TransferSessionState
import com.wearmp3.shared.transfer.TransferSourceItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.security.SecureRandom
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

class MobileFileTransferEngine(
    context: Context,
    private val dataLayerClient: MobileDataLayerClient,
) : FileTransferEngine {

    private val appContext = context.applicationContext
    private val contentResolver = appContext.contentResolver
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val httpServer = LocalHttpFileServer()
    private val secureRandom = SecureRandom()

    private val _sessionState = MutableStateFlow(TransferSessionState())
    override val sessionState: StateFlow<TransferSessionState> = _sessionState.asStateFlow()

    private val activeItems = ConcurrentHashMap<String, TransferSourceItem>()
    private val fallbackJobs = ConcurrentHashMap<String, Job>()

    @Volatile
    private var activeTargetNodeId: String? = null

    @Volatile
    private var inactivityWatchdogJob: Job? = null

    override suspend fun startTransfer(targetNodeId: String, items: List<TransferSourceItem>) {
        if (items.isEmpty()) return
        tearDownSession(cancelRemote = false)

        val sessionId = UUID.randomUUID().toString()
        val token = generateEphemeralToken()
        activeTargetNodeId = targetNodeId
        activeItems.clear()
        items.forEach { activeItems[it.metadata.id] = it }

        val initialProgress = items.associate { item ->
            item.metadata.id to TransferProgress(
                sessionId = sessionId,
                fileId = item.metadata.id,
                bytesTransferred = 0L,
                totalBytes = item.metadata.sizeBytes,
                status = TransferStatus.QUEUED,
                transport = TransferTransport.WIFI_HTTP,
            )
        }

        _sessionState.value = TransferSessionState(
            sessionId = sessionId,
            isActive = true,
            activeTransport = TransferTransport.WIFI_HTTP,
            progressByFileId = initialProgress,
            errorMessage = null,
        )

        startForegroundService()

        val wifiIp = LocalWifiIpResolver.resolveLocalWifiIpv4(appContext)
        val offer = try {
            if (wifiIp != null) {
                val sources = items.associate { item ->
                    item.metadata.id to ContentUriFileSource(
                        contentResolver = contentResolver,
                        id = item.metadata.id,
                        uri = item.contentUriString.toUri(),
                        sizeBytes = item.metadata.sizeBytes,
                    )
                }
                val port = httpServer.start(
                    bindIp = wifiIp,
                    token = token,
                    files = sources,
                    onActivity = ::resetInactivityWatchdog,
                )
                TransferOffer(
                    sessionId = sessionId,
                    ip = wifiIp,
                    port = port,
                    token = token,
                    files = items.map { it.metadata },
                )
            } else {
                // No local Wi-Fi IPv4 -> watch will immediately request Bluetooth ChannelClient fallback.
                TransferOffer(
                    sessionId = sessionId,
                    ip = "",
                    port = 0,
                    token = token,
                    files = items.map { it.metadata },
                )
            }
        } catch (t: Throwable) {
            _sessionState.update {
                it.copy(
                    isActive = false,
                    errorMessage = t.message ?: appContext.getString(R.string.error_start_server),
                )
            }
            stopForegroundService()
            return
        }

        runCatching {
            dataLayerClient.sendCommand(
                nodeId = targetNodeId,
                path = WearDataPaths.CMD_START_TRANSFER,
                payload = WearJson.encodeToBytes(offer),
            )
            resetInactivityWatchdog()
        }.onFailure { t ->
            httpServer.stop()
            _sessionState.update {
                it.copy(
                    isActive = false,
                    errorMessage = t.message ?: appContext.getString(R.string.error_contact_watch),
                )
            }
            stopForegroundService()
        }
    }

    override suspend fun handleFallbackRequest(
        targetNodeId: String,
        request: FallbackChannelRequest,
    ) {
        val state = _sessionState.value
        if (!state.isActive || state.sessionId != request.sessionId) return
        val item = activeItems[request.fileId] ?: return
        if (fallbackJobs[request.fileId]?.isActive == true) return

        resetInactivityWatchdog()
        _sessionState.update { current ->
            val updated = current.progressByFileId.toMutableMap()
            updated[request.fileId] = TransferProgress(
                sessionId = request.sessionId,
                fileId = request.fileId,
                bytesTransferred = 0L,
                totalBytes = item.metadata.sizeBytes,
                status = TransferStatus.TRANSFERRING,
                transport = TransferTransport.BLUETOOTH_CHANNEL,
            )
            current.copy(
                activeTransport = TransferTransport.BLUETOOTH_CHANNEL,
                progressByFileId = updated,
            )
        }

        val job = scope.launch {
            try {
                val inputStream = contentResolver.openInputStream(item.contentUriString.toUri())
                    ?: error(appContext.getString(R.string.error_open_mp3))
                inputStream.use { stream ->
                    dataLayerClient.streamFileOverChannel(
                        nodeId = targetNodeId,
                        fileId = item.metadata.id,
                        inputStream = stream,
                        totalBytes = item.metadata.sizeBytes,
                    ) { bytesSent ->
                        resetInactivityWatchdog()
                        updateFileProgress(
                            TransferProgress(
                                sessionId = request.sessionId,
                                fileId = item.metadata.id,
                                bytesTransferred = bytesSent,
                                totalBytes = item.metadata.sizeBytes,
                                status = TransferStatus.TRANSFERRING,
                                transport = TransferTransport.BLUETOOTH_CHANNEL,
                            ),
                        )
                    }
                }
            } catch (t: Throwable) {
                updateFileProgress(
                    TransferProgress(
                        sessionId = request.sessionId,
                        fileId = item.metadata.id,
                        bytesTransferred = 0L,
                        totalBytes = item.metadata.sizeBytes,
                        status = TransferStatus.FAILED,
                        transport = TransferTransport.BLUETOOTH_CHANNEL,
                        errorMessage = t.message ?: appContext.getString(R.string.error_bluetooth_fallback),
                    ),
                )
            } finally {
                fallbackJobs.remove(request.fileId)
            }
        }
        fallbackJobs[request.fileId] = job
    }

    override suspend fun cancelTransfer(targetNodeId: String?) {
        val sessionId = _sessionState.value.sessionId
        val nodeId = targetNodeId ?: activeTargetNodeId
        if (sessionId != null && nodeId != null) {
            runCatching {
                dataLayerClient.sendCommand(
                    nodeId = nodeId,
                    path = WearDataPaths.CMD_CANCEL_TRANSFER,
                    payload = WearJson.encodeToBytes(CancelTransferRequest(sessionId = sessionId)),
                )
            }
        }
        tearDownSession(cancelRemote = false, markCancelled = true)
    }

    override fun onRemoteProgress(progress: TransferProgress) {
        val current = _sessionState.value
        if (current.sessionId != progress.sessionId) return
        resetInactivityWatchdog()
        updateFileProgress(progress)
    }

    private fun updateFileProgress(progress: TransferProgress) {
        var shouldCloseSession = false
        _sessionState.update { current ->
            if (current.sessionId != progress.sessionId) return@update current
            val updated = current.progressByFileId.toMutableMap()
            updated[progress.fileId] = progress
            val allTerminal = updated.isNotEmpty() && updated.values.all { it.status.isTerminal() }
            if (allTerminal) shouldCloseSession = true
            current.copy(
                isActive = !allTerminal,
                activeTransport = progress.transport,
                progressByFileId = updated,
            )
        }
        if (shouldCloseSession) {
            scope.launch {
                tearDownSession(cancelRemote = false, markCancelled = false)
            }
        }
    }

    private suspend fun tearDownSession(
        cancelRemote: Boolean,
        markCancelled: Boolean = false,
    ) {
        inactivityWatchdogJob?.cancel()
        inactivityWatchdogJob = null

        fallbackJobs.values.forEach { it.cancel() }
        fallbackJobs.clear()

        if (cancelRemote) {
            val sessionId = _sessionState.value.sessionId
            val nodeId = activeTargetNodeId
            if (sessionId != null && nodeId != null) {
                runCatching {
                    dataLayerClient.sendCommand(
                        nodeId = nodeId,
                        path = WearDataPaths.CMD_CANCEL_TRANSFER,
                        payload = WearJson.encodeToBytes(CancelTransferRequest(sessionId = sessionId)),
                    )
                }
            }
        }

        httpServer.stop()
        activeItems.clear()
        activeTargetNodeId = null

        if (markCancelled) {
            _sessionState.update { current ->
                val updated = current.progressByFileId.mapValues { (_, prog) ->
                    if (prog.status.isTerminal()) prog
                    else prog.copy(status = TransferStatus.CANCELLED)
                }
                current.copy(isActive = false, progressByFileId = updated)
            }
        } else {
            _sessionState.update { it.copy(isActive = false) }
        }
        stopForegroundService()
    }

    private fun resetInactivityWatchdog() {
        inactivityWatchdogJob?.cancel()
        inactivityWatchdogJob = scope.launch {
            delay(INACTIVITY_TIMEOUT_MS)
            if (_sessionState.value.isActive) {
                tearDownSession(cancelRemote = true, markCancelled = true)
            }
        }
    }

    private fun startForegroundService() {
        val intent = Intent(appContext, MobileTransferForegroundService::class.java)
        runCatching {
            ContextCompat.startForegroundService(appContext, intent)
        }
    }

    private fun stopForegroundService() {
        runCatching {
            appContext.stopService(Intent(appContext, MobileTransferForegroundService::class.java))
        }
    }

    private fun generateEphemeralToken(): String {
        val bytes = ByteArray(TOKEN_BYTES)
        secureRandom.nextBytes(bytes)
        return bytes.joinToString(separator = "") { "%02x".format(it) }
    }

    private fun TransferStatus.isTerminal(): Boolean =
        this == TransferStatus.COMPLETED ||
            this == TransferStatus.FAILED ||
            this == TransferStatus.CANCELLED

    companion object {
        private const val INACTIVITY_TIMEOUT_MS = 120_000L
        private const val TOKEN_BYTES = 32
    }
}
