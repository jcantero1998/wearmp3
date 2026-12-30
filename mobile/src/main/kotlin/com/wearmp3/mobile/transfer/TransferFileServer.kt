package com.wearmp3.mobile.transfer

import android.content.ContentResolver
import android.net.Uri
import com.wearmp3.shared.transfer.HttpRangeParser
import com.wearmp3.shared.transfer.RangeParseResult
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.cio.CIO
import io.ktor.server.cio.CIOApplicationEngine
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.embeddedServer
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondBytesWriter
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import io.ktor.utils.io.writeFully
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.EOFException
import java.io.InputStream
import java.security.MessageDigest

interface TransferFileSource {
    val id: String
    val sizeBytes: Long
    fun openStream(): InputStream?
}

class ContentUriFileSource(
    private val contentResolver: ContentResolver,
    override val id: String,
    private val uri: Uri,
    override val sizeBytes: Long,
) : TransferFileSource {
    override fun openStream(): InputStream? = contentResolver.openInputStream(uri)
}

/**
 * Installs authenticated `GET /files/{id}` streaming routes with RFC 9110 `Range` support
 * (`206 Partial Content`, `Accept-Ranges: bytes`, `416 Range Not Satisfiable`).
 * Kept decoupled from Android APIs so it can be unit-tested via Ktor `testApplication`.
 */
fun Application.installWearMp3FileRoutes(
    expectedToken: String,
    fileLookup: (String) -> TransferFileSource?,
    onActivity: () -> Unit = {},
) {
    routing {
        get("/files/{id}") {
            call.response.header(HttpHeaders.AcceptRanges, "bytes")

            if (!isAuthorizedBearerToken(call.request.headers[HttpHeaders.Authorization], expectedToken)) {
                call.respond(HttpStatusCode.Unauthorized, "Invalid or missing Bearer token")
                return@get
            }

            val id = call.parameters["id"]
            val source = id?.let(fileLookup)
            if (source == null) {
                call.respond(HttpStatusCode.NotFound, "File not found")
                return@get
            }

            onActivity()

            val rangeHeader = call.request.headers[HttpHeaders.Range]
            when (val rangeResult = HttpRangeParser.parse(rangeHeader, source.sizeBytes)) {
                RangeParseResult.Unsatisfiable -> {
                    call.response.header(HttpHeaders.ContentRange, "bytes */${source.sizeBytes}")
                    call.respond(HttpStatusCode.RequestedRangeNotSatisfiable)
                }

                RangeParseResult.Full -> {
                    val stream = source.openStream()
                    if (stream == null) {
                        call.respond(HttpStatusCode.NotFound, "Unable to open source stream")
                        return@get
                    }
                    stream.use { input ->
                        call.respondBytesWriter(
                            contentType = ContentType.Audio.MPEG,
                            status = HttpStatusCode.OK,
                            contentLength = source.sizeBytes.takeIf { it > 0L },
                        ) {
                            val buffer = ByteArray(STREAM_BUFFER_BYTES)
                            while (true) {
                                val read = withContext(Dispatchers.IO) { input.read(buffer) }
                                if (read <= 0) break
                                writeFully(buffer, 0, read)
                                onActivity()
                            }
                        }
                    }
                }

                is RangeParseResult.Partial -> {
                    val range = rangeResult.range
                    val stream = source.openStream()
                    if (stream == null) {
                        call.respond(HttpStatusCode.NotFound, "Unable to open source stream")
                        return@get
                    }
                    stream.use { input ->
                        try {
                            withContext(Dispatchers.IO) {
                                skipFully(input, range.start)
                            }
                        } catch (_: EOFException) {
                            call.response.header(HttpHeaders.ContentRange, "bytes */${source.sizeBytes}")
                            call.respond(HttpStatusCode.RequestedRangeNotSatisfiable)
                            return@get
                        }

                        call.response.header(
                            HttpHeaders.ContentRange,
                            "bytes ${range.start}-${range.endInclusive}/${source.sizeBytes}",
                        )
                        call.respondBytesWriter(
                            contentType = ContentType.Audio.MPEG,
                            status = HttpStatusCode.PartialContent,
                            contentLength = range.length,
                        ) {
                            val buffer = ByteArray(STREAM_BUFFER_BYTES)
                            var remaining = range.length
                            while (remaining > 0L) {
                                val toRead = minOf(buffer.size.toLong(), remaining).toInt()
                                val read = withContext(Dispatchers.IO) { input.read(buffer, 0, toRead) }
                                if (read <= 0) break
                                writeFully(buffer, 0, read)
                                remaining -= read
                                onActivity()
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun isAuthorizedBearerToken(authHeader: String?, expectedToken: String): Boolean {
    if (authHeader.isNullOrBlank() || expectedToken.isBlank()) return false
    val prefix = "Bearer "
    if (!authHeader.startsWith(prefix, ignoreCase = true)) return false
    val provided = authHeader.substring(prefix.length).trim()
    return MessageDigest.isEqual(
        provided.encodeToByteArray(),
        expectedToken.encodeToByteArray(),
    )
}

private fun skipFully(input: InputStream, bytesToSkip: Long) {
    var remaining = bytesToSkip
    val scratch = ByteArray(SKIP_BUFFER_BYTES)
    while (remaining > 0L) {
        val skipped = input.skip(remaining)
        if (skipped > 0L) {
            remaining -= skipped
            continue
        }
        val toRead = minOf(scratch.size.toLong(), remaining).toInt()
        val read = input.read(scratch, 0, toRead)
        if (read < 0) throw EOFException("Stream ended before offset $bytesToSkip")
        remaining -= read
    }
}

class LocalHttpFileServer {
    private var server: EmbeddedServer<CIOApplicationEngine, CIOApplicationEngine.Configuration>? = null

    suspend fun start(
        bindIp: String,
        token: String,
        files: Map<String, TransferFileSource>,
        onActivity: () -> Unit,
    ): Int {
        stop()
        val created = embeddedServer(
            factory = CIO,
            port = 0,
            host = bindIp,
        ) {
            installWearMp3FileRoutes(
                expectedToken = token,
                fileLookup = { id -> files[id] },
                onActivity = onActivity,
            )
        }
        created.startSuspend(wait = false)
        server = created
        return created.engine.resolvedConnectors().first().port
    }

    suspend fun stop() {
        val current = server ?: return
        server = null
        runCatching {
            current.stopSuspend(gracePeriodMillis = 250L, timeoutMillis = 1_500L)
        }
    }
}

private const val STREAM_BUFFER_BYTES = 64 * 1024
private const val SKIP_BUFFER_BYTES = 16 * 1024
