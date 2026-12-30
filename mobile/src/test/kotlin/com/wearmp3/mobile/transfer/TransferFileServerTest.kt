package com.wearmp3.mobile.transfer

import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.readRawBytes
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.testApplication
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.InputStream

class TransferFileServerTest {

    private val token = "secret-ephemeral-token"
    private val payload = ByteArray(2048) { index -> (index % 251).toByte() }
    private val source = object : TransferFileSource {
        override val id: String = "ep-1"
        override val sizeBytes: Long = payload.size.toLong()
        override fun openStream(): InputStream = ByteArrayInputStream(payload)
    }

    @Test
    fun getFile_rejectsMissingOrInvalidToken() = testApplication {
        application {
            installWearMp3FileRoutes(token, { if (it == source.id) source else null })
        }

        val missing = client.get("/files/ep-1")
        assertEquals(HttpStatusCode.Unauthorized, missing.status)
        assertEquals("bytes", missing.headers[HttpHeaders.AcceptRanges])

        val wrong = client.get("/files/ep-1") {
            header(HttpHeaders.Authorization, "Bearer wrong-token")
        }
        assertEquals(HttpStatusCode.Unauthorized, wrong.status)
    }

    @Test
    fun getFile_returns404ForUnknownId() = testApplication {
        application {
            installWearMp3FileRoutes(token, { if (it == source.id) source else null })
        }

        val response = client.get("/files/missing") {
            header(HttpHeaders.Authorization, "Bearer $token")
        }
        assertEquals(HttpStatusCode.NotFound, response.status)
    }

    @Test
    fun getFile_streamsFullContentWhenNoRangeProvided() = testApplication {
        application {
            installWearMp3FileRoutes(token, { if (it == source.id) source else null })
        }

        val response = client.get("/files/ep-1") {
            header(HttpHeaders.Authorization, "Bearer $token")
        }
        assertEquals(HttpStatusCode.OK, response.status)
        assertEquals("bytes", response.headers[HttpHeaders.AcceptRanges])
        assertArrayEquals(payload, response.readRawBytes())
    }

    @Test
    fun getFile_supportsOpenEndedResumeRange() = testApplication {
        application {
            installWearMp3FileRoutes(token, { if (it == source.id) source else null })
        }

        val response = client.get("/files/ep-1") {
            header(HttpHeaders.Authorization, "Bearer $token")
            header(HttpHeaders.Range, "bytes=512-")
        }
        assertEquals(HttpStatusCode.PartialContent, response.status)
        assertEquals("bytes 512-2047/2048", response.headers[HttpHeaders.ContentRange])
        assertArrayEquals(payload.copyOfRange(512, 2048), response.readRawBytes())
    }

    @Test
    fun getFile_supportsClosedByteRange() = testApplication {
        application {
            installWearMp3FileRoutes(token, { if (it == source.id) source else null })
        }

        val response = client.get("/files/ep-1") {
            header(HttpHeaders.Authorization, "Bearer $token")
            header(HttpHeaders.Range, "bytes=100-199")
        }
        assertEquals(HttpStatusCode.PartialContent, response.status)
        assertEquals("bytes 100-199/2048", response.headers[HttpHeaders.ContentRange])
        assertArrayEquals(payload.copyOfRange(100, 200), response.readRawBytes())
    }

    @Test
    fun getFile_returns416ForUnsatisfiableRange() = testApplication {
        application {
            installWearMp3FileRoutes(token, { if (it == source.id) source else null })
        }

        val response = client.get("/files/ep-1") {
            header(HttpHeaders.Authorization, "Bearer $token")
            header(HttpHeaders.Range, "bytes=4096-")
        }
        assertEquals(HttpStatusCode.RequestedRangeNotSatisfiable, response.status)
        assertEquals("bytes */2048", response.headers[HttpHeaders.ContentRange])
    }
}
