package com.wearmp3.wear.transfer

import com.wearmp3.shared.model.EpisodeMetadata
import com.wearmp3.shared.model.TransferOffer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.TimeUnit

interface HttpEpisodeDownloader {
    suspend fun download(
        offer: TransferOffer,
        file: EpisodeMetadata,
        tempFile: File,
        onProgress: suspend (bytesTransferred: Long, totalBytes: Long) -> Unit,
    )
}

class OkHttpEpisodeDownloader(
    private val client: OkHttpClient = defaultClient(),
) : HttpEpisodeDownloader {

    override suspend fun download(
        offer: TransferOffer,
        file: EpisodeMetadata,
        tempFile: File,
        onProgress: suspend (bytesTransferred: Long, totalBytes: Long) -> Unit,
    ) = withContext(Dispatchers.IO) {
        tempFile.parentFile?.mkdirs()

        val existingLength = if (tempFile.exists()) tempFile.length() else 0L
        if (file.sizeBytes > 0L && existingLength == file.sizeBytes) {
            onProgress(existingLength, file.sizeBytes)
            return@withContext
        }
        val resumeOffset = when {
            existingLength > 0L && (file.sizeBytes <= 0L || existingLength < file.sizeBytes) -> existingLength
            existingLength > 0L -> {
                tempFile.delete()
                0L
            }
            else -> 0L
        }

        val url = "http://${offer.ip}:${offer.port}/files/${file.id}"
        val requestBuilder = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer ${offer.token}")
        if (resumeOffset > 0L) {
            requestBuilder.header("Range", "bytes=$resumeOffset-")
        }

        client.newCall(requestBuilder.build()).execute().use { response ->
            val code = response.code
            if (code == 416) {
                if (file.sizeBytes > 0L && tempFile.exists() && tempFile.length() == file.sizeBytes) {
                    onProgress(file.sizeBytes, file.sizeBytes)
                    return@withContext
                }
                tempFile.delete()
                throw IOException("HTTP 416 Range Not Satisfiable for ${file.id}")
            }

            if (!response.isSuccessful) {
                throw IOException("HTTP $code downloading ${file.id}")
            }

            val append = code == 206 && resumeOffset > 0L
            val body = response.body ?: throw IOException("Empty response body for ${file.id}")
            val expectedTotal = if (file.sizeBytes > 0L) {
                file.sizeBytes
            } else {
                val contentLength = body.contentLength()
                if (contentLength > 0L) (if (append) resumeOffset else 0L) + contentLength else 0L
            }

            FileOutputStream(tempFile, append).use { out ->
                body.byteStream().use { input ->
                    val buffer = ByteArray(DOWNLOAD_BUFFER_BYTES)
                    var totalWritten = if (append) resumeOffset else 0L
                    var lastReportedPercent = -1

                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read <= 0) break
                        out.write(buffer, 0, read)
                        totalWritten += read
                        if (expectedTotal > 0L) {
                            val percent = ((totalWritten * 100L) / expectedTotal).toInt()
                            if (percent >= lastReportedPercent + PROGRESS_STEP_PERCENT || totalWritten >= expectedTotal) {
                                lastReportedPercent = percent
                                onProgress(totalWritten, expectedTotal)
                            }
                        }
                    }
                    out.flush()
                }
            }
        }
    }

    companion object {
        private const val DOWNLOAD_BUFFER_BYTES = 64 * 1024
        private const val PROGRESS_STEP_PERCENT = 5

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }
}
