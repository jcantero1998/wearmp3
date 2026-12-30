package com.wearmp3.wear.transfer

import java.io.File
import java.io.FileInputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

sealed interface CommitResult {
    data class Success(val finalFile: File, val sizeBytes: Long) : CommitResult
    data class Failure(val reason: String) : CommitResult
}

object EpisodeFileCommitter {
    private const val TEMP_SUFFIX = ".mp3.tmp"
    private const val HASH_BUFFER_BYTES = 64 * 1024

    fun cleanupOrphanTempFiles(episodesDir: File, activeFileIds: Set<String>) {
        if (!episodesDir.exists()) return
        episodesDir.listFiles()
            ?.filter { it.isFile && it.name.endsWith(TEMP_SUFFIX) }
            ?.forEach { file ->
                val id = file.name.removeSuffix(TEMP_SUFFIX)
                if (id !in activeFileIds) {
                    file.delete()
                }
            }
    }

    fun computeSha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buffer = ByteArray(HASH_BUFFER_BYTES)
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun verifyAndCommit(
        tempFile: File,
        finalFile: File,
        expectedSizeBytes: Long?,
        expectedSha256: String?,
    ): CommitResult {
        if (!tempFile.exists()) {
            return CommitResult.Failure("Archivo temporal inexistente: ${tempFile.name}")
        }

        val actualSize = tempFile.length()
        if (expectedSizeBytes != null && expectedSizeBytes > 0L && actualSize != expectedSizeBytes) {
            tempFile.delete()
            return CommitResult.Failure(
                "Tamaño inválido: esperado $expectedSizeBytes, recibido $actualSize",
            )
        }

        if (!expectedSha256.isNullOrBlank()) {
            val actualHash = runCatching { computeSha256(tempFile) }.getOrElse {
                return CommitResult.Failure("No se pudo calcular SHA-256: ${it.message}")
            }
            if (!actualHash.equals(expectedSha256, ignoreCase = true)) {
                tempFile.delete()
                return CommitResult.Failure("SHA-256 no coincide")
            }
        }

        finalFile.parentFile?.mkdirs()
        return try {
            try {
                Files.move(
                    tempFile.toPath(),
                    finalFile.toPath(),
                    StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING,
                )
            } catch (_: Exception) {
                Files.move(
                    tempFile.toPath(),
                    finalFile.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                )
            }
            CommitResult.Success(finalFile = finalFile, sizeBytes = finalFile.length())
        } catch (t: Throwable) {
            if (tempFile.renameTo(finalFile)) {
                CommitResult.Success(finalFile = finalFile, sizeBytes = finalFile.length())
            } else {
                CommitResult.Failure("Error al renombrar atómicamente: ${t.message}")
            }
        }
    }
}
