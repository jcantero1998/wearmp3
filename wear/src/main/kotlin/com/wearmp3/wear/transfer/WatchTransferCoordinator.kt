package com.wearmp3.wear.transfer

import com.wearmp3.shared.model.EpisodeMetadata
import com.wearmp3.shared.model.FallbackChannelRequest
import com.wearmp3.shared.model.TransferOffer
import com.wearmp3.shared.model.TransferProgress
import com.wearmp3.shared.model.TransferStatus
import com.wearmp3.shared.model.TransferTransport
import com.wearmp3.shared.transfer.WatchTransferReceiver
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.ConcurrentHashMap

/**
 * Persistence boundary for received episodes, allowing unit tests to run
 * `WatchTransferCoordinator` cleanly without an Android Room database.
 */
interface ReceivedEpisodeStore {
    val episodesDir: File
    fun tempEpisodeFile(id: String): File
    fun episodeFile(id: String): File
    suspend fun saveCompletedEpisode(metadata: EpisodeMetadata, finalFile: File, sizeBytes: Long)
    suspend fun publishLibraryState()
}

class WatchTransferCoordinator(
    private val store: ReceivedEpisodeStore,
    private val wifiNetworkProvider: WifiNetworkProvider,
    private val httpDownloader: HttpEpisodeDownloader,
    private val controlPlane: WatchControlPlane,
) : WatchTransferReceiver {

    private data class PendingFileContext(
        val sessionId: String,
        val senderNodeId: String,
        val metadata: EpisodeMetadata,
    )

    private val pendingFiles = ConcurrentHashMap<String, PendingFileContext>()

    private val _activeTransferProgress = MutableStateFlow<TransferProgress?>(null)
    val activeTransferProgress: StateFlow<TransferProgress?> = _activeTransferProgress.asStateFlow()

    @Volatile
    private var activeSessionId: String? = null

    @Volatile
    private var cancelledSessionId: String? = null

    override suspend fun handleTransferOffer(senderNodeId: String, offer: TransferOffer) {
        activeSessionId = offer.sessionId
        cancelledSessionId = null

        val activeIds = offer.files.map { it.id }.toSet()
        EpisodeFileCommitter.cleanupOrphanTempFiles(store.episodesDir, activeIds)

        offer.files.forEach { file ->
            pendingFiles[file.id] = PendingFileContext(
                sessionId = offer.sessionId,
                senderNodeId = senderNodeId,
                metadata = file,
            )
        }

        // If the phone could not provide a Wi-Fi IP/port, fall back immediately over Bluetooth.
        if (offer.ip.isBlank() || offer.port <= 0) {
            requestFallbackForFiles(
                senderNodeId = senderNodeId,
                sessionId = offer.sessionId,
                files = offer.files,
                reason = "Phone has no local Wi-Fi IP available",
            )
            return
        }

        val wifiSession = try {
            wifiNetworkProvider.acquireWifi(WifiNetworkProvider.DEFAULT_WIFI_TIMEOUT_MS)
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            null
        }

        if (wifiSession == null) {
            requestFallbackForFiles(
                senderNodeId = senderNodeId,
                sessionId = offer.sessionId,
                files = offer.files,
                reason = "Timeout requesting TRANSPORT_WIFI network",
            )
            return
        }

        var wifiBroken = false
        try {
            for (index in offer.files.indices) {
                if (cancelledSessionId == offer.sessionId) break
                val file = offer.files[index]

                if (wifiBroken) {
                    requestFallbackForSingle(
                        senderNodeId = senderNodeId,
                        sessionId = offer.sessionId,
                        file = file,
                        reason = "Local Wi-Fi HTTP connection unavailable",
                    )
                    continue
                }

                val tempFile = store.tempEpisodeFile(file.id)
                val finalFile = store.episodeFile(file.id)

                reportProgress(
                    senderNodeId,
                    TransferProgress(
                        sessionId = offer.sessionId,
                        fileId = file.id,
                        bytesTransferred = tempFile.takeIf { it.exists() }?.length() ?: 0L,
                        totalBytes = file.sizeBytes,
                        status = TransferStatus.CONNECTING,
                        transport = TransferTransport.WIFI_HTTP,
                    ),
                )

                try {
                    httpDownloader.download(
                        offer = offer,
                        file = file,
                        tempFile = tempFile,
                    ) { transferred, total ->
                        reportProgress(
                            senderNodeId,
                            TransferProgress(
                                sessionId = offer.sessionId,
                                fileId = file.id,
                                bytesTransferred = transferred,
                                totalBytes = total,
                                status = TransferStatus.TRANSFERRING,
                                transport = TransferTransport.WIFI_HTTP,
                            ),
                        )
                    }

                    when (
                        val commit = EpisodeFileCommitter.verifyAndCommit(
                            tempFile = tempFile,
                            finalFile = finalFile,
                            expectedSizeBytes = file.sizeBytes.takeIf { it > 0L },
                            expectedSha256 = file.sha256,
                        )
                    ) {
                        is CommitResult.Success -> {
                            store.saveCompletedEpisode(file, commit.finalFile, commit.sizeBytes)
                            store.publishLibraryState()
                            pendingFiles.remove(file.id)
                            reportProgress(
                                senderNodeId,
                                TransferProgress(
                                    sessionId = offer.sessionId,
                                    fileId = file.id,
                                    bytesTransferred = commit.sizeBytes,
                                    totalBytes = file.sizeBytes.takeIf { it > 0L } ?: commit.sizeBytes,
                                    status = TransferStatus.COMPLETED,
                                    transport = TransferTransport.WIFI_HTTP,
                                ),
                            )
                        }

                        is CommitResult.Failure -> {
                            pendingFiles.remove(file.id)
                            reportProgress(
                                senderNodeId,
                                TransferProgress(
                                    sessionId = offer.sessionId,
                                    fileId = file.id,
                                    bytesTransferred = 0L,
                                    totalBytes = file.sizeBytes,
                                    status = TransferStatus.FAILED,
                                    transport = TransferTransport.WIFI_HTTP,
                                    errorMessage = commit.reason,
                                ),
                            )
                        }
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (io: IOException) {
                    wifiBroken = true
                    requestFallbackForSingle(
                        senderNodeId = senderNodeId,
                        sessionId = offer.sessionId,
                        file = file,
                        reason = io.message ?: "Wi-Fi HTTP error",
                    )
                }
            }
        } finally {
            wifiSession.close()
        }
    }

    override suspend fun handleChannelStream(
        fileId: String,
        inputStream: InputStream,
        expectedSizeBytes: Long?,
        expectedSha256: String?,
    ) = withContext(Dispatchers.IO) {
        val context = pendingFiles[fileId]
        val sessionId = context?.sessionId ?: activeSessionId ?: "channel-$fileId"
        val senderNodeId = context?.senderNodeId
        val metadata = context?.metadata ?: EpisodeMetadata(
            id = fileId,
            fileName = "$fileId.mp3",
            title = fileId,
            artist = "",
            durationMs = 0L,
            sizeBytes = expectedSizeBytes ?: 0L,
            sha256 = expectedSha256,
        )
        val totalExpected = expectedSizeBytes?.takeIf { it > 0L } ?: metadata.sizeBytes
        val tempFile = store.tempEpisodeFile(fileId)
        val finalFile = store.episodeFile(fileId)
        tempFile.parentFile?.mkdirs()

        try {
            FileOutputStream(tempFile, false).use { out ->
                val buffer = ByteArray(CHANNEL_BUFFER_BYTES)
                var transferred = 0L
                var lastReportedPercent = -1
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val read = inputStream.read(buffer)
                    if (read <= 0) break
                    out.write(buffer, 0, read)
                    transferred += read
                    if (totalExpected > 0L && senderNodeId != null) {
                        val percent = ((transferred * 100L) / totalExpected).toInt()
                        if (percent >= lastReportedPercent + PROGRESS_STEP_PERCENT || transferred >= totalExpected) {
                            lastReportedPercent = percent
                            reportProgress(
                                senderNodeId,
                                TransferProgress(
                                    sessionId = sessionId,
                                    fileId = fileId,
                                    bytesTransferred = transferred,
                                    totalBytes = totalExpected,
                                    status = TransferStatus.TRANSFERRING,
                                    transport = TransferTransport.BLUETOOTH_CHANNEL,
                                ),
                            )
                        }
                    }
                }
                out.flush()
            }

            when (
                val commit = EpisodeFileCommitter.verifyAndCommit(
                    tempFile = tempFile,
                    finalFile = finalFile,
                    expectedSizeBytes = totalExpected.takeIf { it > 0L },
                    expectedSha256 = expectedSha256 ?: metadata.sha256,
                )
            ) {
                is CommitResult.Success -> {
                    store.saveCompletedEpisode(metadata, commit.finalFile, commit.sizeBytes)
                    store.publishLibraryState()
                    pendingFiles.remove(fileId)
                    if (senderNodeId != null) {
                        reportProgress(
                            senderNodeId,
                            TransferProgress(
                                sessionId = sessionId,
                                fileId = fileId,
                                bytesTransferred = commit.sizeBytes,
                                totalBytes = totalExpected.takeIf { it > 0L } ?: commit.sizeBytes,
                                status = TransferStatus.COMPLETED,
                                transport = TransferTransport.BLUETOOTH_CHANNEL,
                            ),
                        )
                    }
                }

                is CommitResult.Failure -> {
                    pendingFiles.remove(fileId)
                    if (senderNodeId != null) {
                        reportProgress(
                            senderNodeId,
                            TransferProgress(
                                sessionId = sessionId,
                                fileId = fileId,
                                bytesTransferred = 0L,
                                totalBytes = totalExpected,
                                status = TransferStatus.FAILED,
                                transport = TransferTransport.BLUETOOTH_CHANNEL,
                                errorMessage = commit.reason,
                            ),
                        )
                    }
                }
            }
        } catch (ce: CancellationException) {
            tempFile.delete()
            throw ce
        } catch (t: Throwable) {
            pendingFiles.remove(fileId)
            if (senderNodeId != null) {
                reportProgress(
                    senderNodeId,
                    TransferProgress(
                        sessionId = sessionId,
                        fileId = fileId,
                        bytesTransferred = 0L,
                        totalBytes = totalExpected,
                        status = TransferStatus.FAILED,
                        transport = TransferTransport.BLUETOOTH_CHANNEL,
                        errorMessage = t.message ?: "Bluetooth channel receive error",
                    ),
                )
            }
        }
    }

    override suspend fun cancelActiveTransfer(sessionId: String?) {
        cancelledSessionId = sessionId ?: activeSessionId
        if (sessionId == null || sessionId == activeSessionId) {
            pendingFiles.clear()
        }
        _activeTransferProgress.value = null
    }

    private suspend fun requestFallbackForFiles(
        senderNodeId: String,
        sessionId: String,
        files: List<EpisodeMetadata>,
        reason: String,
    ) {
        files.forEach { file ->
            requestFallbackForSingle(senderNodeId, sessionId, file, reason)
        }
    }

    private suspend fun requestFallbackForSingle(
        senderNodeId: String,
        sessionId: String,
        file: EpisodeMetadata,
        reason: String,
    ) {
        val progress = TransferProgress(
            sessionId = sessionId,
            fileId = file.id,
            bytesTransferred = 0L,
            totalBytes = file.sizeBytes,
            status = TransferStatus.FALLBACK_REQUESTED,
            transport = TransferTransport.BLUETOOTH_CHANNEL,
            errorMessage = reason,
        )
        reportProgress(senderNodeId, progress)
        controlPlane.requestFallbackChannel(
            targetNodeId = senderNodeId,
            request = FallbackChannelRequest(
                sessionId = sessionId,
                fileId = file.id,
                reason = reason,
            ),
        )
    }

    private suspend fun reportProgress(senderNodeId: String, progress: TransferProgress) {
        _activeTransferProgress.value = progress
        controlPlane.sendProgress(senderNodeId, progress)
    }

    companion object {
        private const val CHANNEL_BUFFER_BYTES = 32 * 1024
        private const val PROGRESS_STEP_PERCENT = 5
    }
}
