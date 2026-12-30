package com.wearmp3.wear.transfer

import com.wearmp3.shared.model.EpisodeMetadata
import com.wearmp3.shared.model.FallbackChannelRequest
import com.wearmp3.shared.model.TransferOffer
import com.wearmp3.shared.model.TransferProgress
import com.wearmp3.shared.model.TransferStatus
import com.wearmp3.shared.model.TransferTransport
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.security.MessageDigest

class WatchTransferCoordinatorTest {

    private lateinit var tempDir: File
    private lateinit var store: FakeEpisodeStore
    private lateinit var controlPlane: FakeControlPlane

    @Before
    fun setUp() {
        tempDir = Files.createTempDirectory("wearmp3-test").toFile()
        store = FakeEpisodeStore(tempDir)
        controlPlane = FakeControlPlane()
    }

    @After
    fun tearDown() {
        tempDir.deleteRecursively()
    }

    @Test
    fun handleTransferOffer_wifiSuccessCommitsAtomicallyAndReleasesNetwork() = runTest {
        val bytes = "podcast-audio-payload".encodeToByteArray()
        val meta = EpisodeMetadata(
            id = "ep-1",
            fileName = "ep1.mp3",
            title = "Ep 1",
            artist = "Host",
            durationMs = 60_000L,
            sizeBytes = bytes.size.toLong(),
            sha256 = sha256(bytes),
        )
        val wifiSession = FakeWifiSession()
        val coordinator = WatchTransferCoordinator(
            store = store,
            wifiNetworkProvider = object : WifiNetworkProvider {
                override suspend fun acquireWifi(timeoutMs: Long): WifiNetworkSession = wifiSession
            },
            httpDownloader = object : HttpEpisodeDownloader {
                override suspend fun download(
                    offer: TransferOffer,
                    file: EpisodeMetadata,
                    tempFile: File,
                    onProgress: suspend (Long, Long) -> Unit,
                ) {
                    tempFile.writeBytes(bytes)
                    onProgress(bytes.size.toLong(), bytes.size.toLong())
                }
            },
            controlPlane = controlPlane,
        )

        coordinator.handleTransferOffer(
            senderNodeId = "phone-1",
            offer = TransferOffer("session-1", "192.168.1.10", 8080, "tok", listOf(meta)),
        )

        assertTrue(wifiSession.closed)
        assertTrue(store.episodeFile("ep-1").exists())
        assertFalse(store.tempEpisodeFile("ep-1").exists())
        assertArrayEquals(bytes, store.episodeFile("ep-1").readBytes())
        assertEquals(listOf("ep-1"), store.savedEpisodeIds)
        assertEquals(1, store.publishCount)
        assertTrue(controlPlane.fallbackRequests.isEmpty())
        val terminal = controlPlane.progressEvents.last()
        assertEquals(TransferStatus.COMPLETED, terminal.status)
        assertEquals(TransferTransport.WIFI_HTTP, terminal.transport)
    }

    @Test
    fun handleTransferOffer_wifiTimeoutTriggersBluetoothFallbackForAllFiles() = runTest {
        var httpCalled = false
        val file1 = EpisodeMetadata("ep-1", "1.mp3", "One", "A", 1000L, 10L)
        val file2 = EpisodeMetadata("ep-2", "2.mp3", "Two", "A", 1000L, 20L)
        val coordinator = WatchTransferCoordinator(
            store = store,
            wifiNetworkProvider = object : WifiNetworkProvider {
                override suspend fun acquireWifi(timeoutMs: Long): WifiNetworkSession? = null
            },
            httpDownloader = object : HttpEpisodeDownloader {
                override suspend fun download(
                    offer: TransferOffer,
                    file: EpisodeMetadata,
                    tempFile: File,
                    onProgress: suspend (Long, Long) -> Unit,
                ) {
                    httpCalled = true
                }
            },
            controlPlane = controlPlane,
        )

        coordinator.handleTransferOffer(
            senderNodeId = "phone-1",
            offer = TransferOffer("session-2", "192.168.1.10", 8080, "tok", listOf(file1, file2)),
        )

        assertFalse(httpCalled)
        assertEquals(listOf("ep-1", "ep-2"), controlPlane.fallbackRequests.map { it.fileId })
        assertTrue(
            controlPlane.progressEvents.all {
                it.status == TransferStatus.FALLBACK_REQUESTED &&
                    it.transport == TransferTransport.BLUETOOTH_CHANNEL
            },
        )
    }

    @Test
    fun handleTransferOffer_httpFailureFallsBackAndCompletesOverChannel() = runTest {
        val bytes = "bluetooth-fallback-stream-data".encodeToByteArray()
        val file1 = EpisodeMetadata(
            id = "ep-1",
            fileName = "1.mp3",
            title = "Fallback 1",
            artist = "Host",
            durationMs = 10_000L,
            sizeBytes = bytes.size.toLong(),
            sha256 = sha256(bytes),
        )
        val file2 = EpisodeMetadata("ep-2", "2.mp3", "Fallback 2", "Host", 10_000L, 20L)
        val wifiSession = FakeWifiSession()
        val coordinator = WatchTransferCoordinator(
            store = store,
            wifiNetworkProvider = object : WifiNetworkProvider {
                override suspend fun acquireWifi(timeoutMs: Long): WifiNetworkSession = wifiSession
            },
            httpDownloader = object : HttpEpisodeDownloader {
                override suspend fun download(
                    offer: TransferOffer,
                    file: EpisodeMetadata,
                    tempFile: File,
                    onProgress: suspend (Long, Long) -> Unit,
                ) {
                    throw IOException("Connection refused")
                }
            },
            controlPlane = controlPlane,
        )

        coordinator.handleTransferOffer(
            senderNodeId = "phone-1",
            offer = TransferOffer("session-3", "192.168.1.10", 8080, "tok", listOf(file1, file2)),
        )

        assertTrue(wifiSession.closed)
        assertEquals(listOf("ep-1", "ep-2"), controlPlane.fallbackRequests.map { it.fileId })

        coordinator.handleChannelStream(
            fileId = "ep-1",
            inputStream = ByteArrayInputStream(bytes),
            expectedSizeBytes = null,
            expectedSha256 = null,
        )

        assertTrue(store.episodeFile("ep-1").exists())
        assertArrayEquals(bytes, store.episodeFile("ep-1").readBytes())
        assertEquals(listOf("ep-1"), store.savedEpisodeIds)
        assertEquals(1, store.publishCount)
        val last = controlPlane.progressEvents.last()
        assertEquals(TransferStatus.COMPLETED, last.status)
        assertEquals(TransferTransport.BLUETOOTH_CHANNEL, last.transport)
    }

    @Test
    fun cleanupOrphanTempFiles_removesOnlyInactiveTempFiles() {
        val activeTmp = store.tempEpisodeFile("ep-active").apply { writeText("partial") }
        val staleTmp = store.tempEpisodeFile("ep-stale").apply { writeText("orphan") }
        val finalFile = store.episodeFile("ep-done").apply { writeText("final") }

        EpisodeFileCommitter.cleanupOrphanTempFiles(store.episodesDir, setOf("ep-active"))

        assertTrue(activeTmp.exists())
        assertFalse(staleTmp.exists())
        assertTrue(finalFile.exists())
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private class FakeWifiSession : WifiNetworkSession {
        var closed: Boolean = false
        override fun close() {
            closed = true
        }
    }

    private class FakeEpisodeStore(override val episodesDir: File) : ReceivedEpisodeStore {
        val savedEpisodeIds = mutableListOf<String>()
        var publishCount = 0

        override fun tempEpisodeFile(id: String): File = File(episodesDir, "$id.mp3.tmp")
        override fun episodeFile(id: String): File = File(episodesDir, "$id.mp3")

        override suspend fun saveCompletedEpisode(
            metadata: EpisodeMetadata,
            finalFile: File,
            sizeBytes: Long,
        ) {
            savedEpisodeIds.add(metadata.id)
        }

        override suspend fun publishLibraryState() {
            publishCount += 1
        }
    }

    private class FakeControlPlane : WatchControlPlane {
        val progressEvents = mutableListOf<TransferProgress>()
        val fallbackRequests = mutableListOf<FallbackChannelRequest>()

        override suspend fun sendProgress(targetNodeId: String, progress: TransferProgress) {
            progressEvents.add(progress)
        }

        override suspend fun requestFallbackChannel(
            targetNodeId: String,
            request: FallbackChannelRequest,
        ) {
            fallbackRequests.add(request)
        }
    }
}
