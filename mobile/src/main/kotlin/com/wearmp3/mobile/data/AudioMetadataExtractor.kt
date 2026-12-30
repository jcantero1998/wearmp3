package com.wearmp3.mobile.data

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import com.wearmp3.shared.model.EpisodeMetadata
import com.wearmp3.shared.transfer.TransferSourceItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.security.MessageDigest
import java.util.UUID

class AudioMetadataExtractor(context: Context) {
    private val appContext = context.applicationContext
    private val contentResolver: ContentResolver = appContext.contentResolver

    suspend fun extract(uri: Uri): TransferSourceItem = withContext(Dispatchers.IO) {
        val (displayName, queriedSize) = queryDisplayNameAndSize(uri)
        val fileName = displayName?.takeIf { it.isNotBlank() } ?: "audio_${uri.hashCode()}.mp3"
        val sizeBytes = queriedSize.takeIf { it > 0L } ?: resolveSizeViaDescriptor(uri)

        val retriever = MediaMetadataRetriever()
        var retrievedTitle: String? = null
        var retrievedArtist: String? = null
        var durationMs = 0L
        try {
            retriever.setDataSource(appContext, uri)
            retrievedTitle = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
            retrievedArtist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                ?: retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST)
            durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()
                ?.coerceAtLeast(0L)
                ?: 0L
        } catch (_: Throwable) {
            // Clean fallback to file name when MediaMetadataRetriever cannot parse the URI.
        } finally {
            runCatching { retriever.release() }
        }

        val cleanTitle = retrievedTitle?.trim()?.takeIf { it.isNotEmpty() }
            ?: fileName.substringBeforeLast('.').ifBlank { fileName }
        val cleanArtist = retrievedArtist?.trim().orEmpty()
        val stableId = UUID.nameUUIDFromBytes("$fileName:$sizeBytes".encodeToByteArray()).toString()
        val sha256 = computeSha256(uri)

        TransferSourceItem(
            metadata = EpisodeMetadata(
                id = stableId,
                fileName = fileName,
                title = cleanTitle,
                artist = cleanArtist,
                durationMs = durationMs,
                sizeBytes = sizeBytes,
                sha256 = sha256,
            ),
            contentUriString = uri.toString(),
        )
    }

    private fun queryDisplayNameAndSize(uri: Uri): Pair<String?, Long> {
        var name: String? = null
        var size = 0L
        runCatching {
            contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0 && !cursor.isNull(nameIdx)) {
                        name = cursor.getString(nameIdx)
                    }
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                        size = cursor.getLong(sizeIdx).coerceAtLeast(0L)
                    }
                }
            }
        }
        return name to size
    }

    private fun resolveSizeViaDescriptor(uri: Uri): Long =
        runCatching {
            contentResolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
                afd.length.takeIf { it > 0L } ?: 0L
            } ?: 0L
        }.getOrDefault(0L)

    private fun computeSha256(uri: Uri): String? =
        runCatching {
            val digest = MessageDigest.getInstance("SHA-256")
            contentResolver.openInputStream(uri)?.use { input ->
                val buffer = ByteArray(HASH_BUFFER_BYTES)
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    digest.update(buffer, 0, read)
                }
            } ?: return null
            digest.digest().joinToString("") { "%02x".format(it) }
        }.getOrNull()

    companion object {
        private const val HASH_BUFFER_BYTES = 64 * 1024
    }
}

fun extractAudioUrisFromIntent(intent: Intent?): List<Uri> {
    if (intent == null) return emptyList()
    val result = LinkedHashSet<Uri>()

    when (intent.action) {
        Intent.ACTION_SEND -> {
            val streamUri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(Intent.EXTRA_STREAM)
            }
            streamUri?.let(result::add)
        }

        Intent.ACTION_SEND_MULTIPLE -> {
            val streamUris = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM)
            }
            streamUris?.filterNotNull()?.let(result::addAll)
        }
    }

    if (result.isEmpty()) {
        val clip = intent.clipData
        if (clip != null) {
            for (index in 0 until clip.itemCount) {
                clip.getItemAt(index)?.uri?.let(result::add)
            }
        }
    }

    return result.toList()
}
