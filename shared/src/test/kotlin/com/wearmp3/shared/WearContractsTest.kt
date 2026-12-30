package com.wearmp3.shared

import com.wearmp3.shared.model.CancelTransferRequest
import com.wearmp3.shared.model.DeleteEpisodeRequest
import com.wearmp3.shared.model.EpisodeMetadata
import com.wearmp3.shared.model.FallbackChannelRequest
import com.wearmp3.shared.model.TransferOffer
import com.wearmp3.shared.model.TransferProgress
import com.wearmp3.shared.model.TransferStatus
import com.wearmp3.shared.model.TransferTransport
import com.wearmp3.shared.model.WatchEpisodeSummary
import com.wearmp3.shared.model.WatchLibraryState
import com.wearmp3.shared.serialization.WearJson
import com.wearmp3.shared.transfer.ByteRange
import com.wearmp3.shared.transfer.HttpRangeParser
import com.wearmp3.shared.transfer.RangeParseResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WearContractsTest {

    @Test
    fun transferOffer_roundTripsViaWearJson() {
        val offer = TransferOffer(
            sessionId = "session-123",
            ip = "192.168.1.42",
            port = 45678,
            token = "abcdef0123456789",
            files = listOf(
                EpisodeMetadata(
                    id = "ep-1",
                    fileName = "episode.mp3",
                    title = "Entrenamiento 10K",
                    artist = "Podcast Running",
                    durationMs = 2_400_000L,
                    sizeBytes = 38_400_000L,
                    sha256 = "deadbeef",
                ),
            ),
        )

        val encoded = WearJson.encodeToBytes(offer)
        val decoded = WearJson.decodeFromBytes<TransferOffer>(encoded)
        assertEquals(offer, decoded)
    }

    @Test
    fun watchLibraryState_roundTripsAndIgnoresUnknownKeys() {
        val raw = """
            {
              "episodes": [
                {
                  "id": "ep-42",
                  "title": "Maratón",
                  "artist": "Corredor",
                  "durationMs": 3600000,
                  "positionMs": 900000,
                  "sizeBytes": 12000000,
                  "isCompleted": false,
                  "addedAt": 1700000000,
                  "futureField": "ignored"
                }
              ],
              "freeStorageBytes": 8000000000,
              "totalStorageBytes": 32000000000,
              "updatedAtMs": 1700000500,
              "extraTopLevel": true
            }
        """.trimIndent()

        val decoded = WearJson.decodeFromString<WatchLibraryState>(raw)
        assertEquals(1, decoded.episodes.size)
        assertEquals(
            WatchEpisodeSummary(
                id = "ep-42",
                title = "Maratón",
                artist = "Corredor",
                durationMs = 3_600_000L,
                positionMs = 900_000L,
                sizeBytes = 12_000_000L,
                isCompleted = false,
                addedAt = 1_700_000_000L,
            ),
            decoded.episodes.first(),
        )
        assertEquals(8_000_000_000L, decoded.freeStorageBytes)
    }

    @Test
    fun transferCommands_roundTripCorrectly() {
        val fallback = FallbackChannelRequest("s1", "ep-1", "wifi timeout")
        assertEquals(
            fallback,
            WearJson.decodeFromString<FallbackChannelRequest>(WearJson.encodeToString(fallback)),
        )

        val cancel = CancelTransferRequest("s1", "ep-1")
        assertEquals(
            cancel,
            WearJson.decodeFromString<CancelTransferRequest>(WearJson.encodeToString(cancel)),
        )

        val delete = DeleteEpisodeRequest("ep-9")
        assertEquals(
            delete,
            WearJson.decodeFromString<DeleteEpisodeRequest>(WearJson.encodeToString(delete)),
        )
    }

    @Test
    fun transferProgress_clampsFractionAndPercent() {
        val half = TransferProgress(
            sessionId = "s1",
            fileId = "ep-1",
            bytesTransferred = 50L,
            totalBytes = 100L,
            status = TransferStatus.TRANSFERRING,
            transport = TransferTransport.WIFI_HTTP,
        )
        assertEquals(0.5f, half.fraction, 0.0001f)
        assertEquals(50, half.percent)

        val completed = half.copy(bytesTransferred = 0L, totalBytes = 0L, status = TransferStatus.COMPLETED)
        assertEquals(1f, completed.fraction, 0.0001f)
        assertEquals(100, completed.percent)

        val overflow = half.copy(bytesTransferred = 250L, totalBytes = 100L)
        assertEquals(1f, overflow.fraction, 0.0001f)
        assertEquals(100, overflow.percent)
    }

    @Test
    fun channelTransferPath_buildsAndParsesFileId() {
        val path = WearDataPaths.channelTransferPath("abc-123")
        assertEquals("/transfer/abc-123", path)
        assertEquals("abc-123", WearDataPaths.parseFileIdFromChannelPath(path))
        assertNull(WearDataPaths.parseFileIdFromChannelPath("/cmd/start_transfer"))
        assertNull(WearDataPaths.parseFileIdFromChannelPath("/transfer/"))
    }

    @Test
    fun httpRangeParser_handlesAllStandardAndInvalidRanges() {
        assertEquals(RangeParseResult.Full, HttpRangeParser.parse(null, 1000L))
        assertEquals(RangeParseResult.Full, HttpRangeParser.parse("  ", 1000L))
        assertEquals(
            RangeParseResult.Partial(ByteRange(250L, 999L)),
            HttpRangeParser.parse("bytes=250-", 1000L),
        )
        assertEquals(
            RangeParseResult.Partial(ByteRange(100L, 199L)),
            HttpRangeParser.parse("bytes=100-199", 1000L),
        )
        assertEquals(
            RangeParseResult.Partial(ByteRange(800L, 999L)),
            HttpRangeParser.parse("bytes=-200", 1000L),
        )
        assertEquals(
            RangeParseResult.Partial(ByteRange(900L, 999L)),
            HttpRangeParser.parse("bytes=900-5000", 1000L),
        )
        assertEquals(RangeParseResult.Unsatisfiable, HttpRangeParser.parse("bytes=1000-", 1000L))
        assertEquals(RangeParseResult.Unsatisfiable, HttpRangeParser.parse("bytes=500-200", 1000L))
        assertEquals(RangeParseResult.Unsatisfiable, HttpRangeParser.parse("bytes=0-10,20-30", 1000L))
        assertEquals(RangeParseResult.Unsatisfiable, HttpRangeParser.parse("items=0-10", 1000L))
    }
}
