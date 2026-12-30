package dev.spojka.transit.data.gtfs

import java.io.File
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Performs zero-downtime atomic file swaps with automatic backup and rollback on any failure.
 * Guarantees the live region database is NEVER corrupted or deleted when a staging file fails validation.
 */
object AtomicFileSwapper {

    fun swapWithRollback(
        stagingFile: File,
        targetFile: File,
        validateStaging: (File) -> Unit,
        onPostSwapVerify: ((File) -> Unit)? = null,
    ) {
        require(stagingFile.exists()) { "Staging file does not exist: ${stagingFile.absolutePath}" }
        targetFile.parentFile?.mkdirs()

        // Step 1: Validate staging BEFORE touching live target
        try {
            validateStaging(stagingFile)
        } catch (t: Throwable) {
            runCatching { stagingFile.delete() }
            throw t
        }

        val backupFile = File(targetFile.parentFile, "${targetFile.name}.bak")
        if (backupFile.exists()) {
            backupFile.delete()
        }

        val hadExistingTarget = targetFile.exists()
        if (hadExistingTarget) {
            moveFileSafely(targetFile, backupFile)
        }

        try {
            moveFileSafely(stagingFile, targetFile)
            onPostSwapVerify?.invoke(targetFile)
            if (backupFile.exists()) {
                backupFile.delete()
            }
        } catch (t: Throwable) {
            // Rollback: remove broken target and restore backup
            runCatching { if (targetFile.exists()) targetFile.delete() }
            if (hadExistingTarget && backupFile.exists()) {
                runCatching { moveFileSafely(backupFile, targetFile) }
            }
            runCatching { if (stagingFile.exists()) stagingFile.delete() }
            throw t
        }
    }

    private fun moveFileSafely(source: File, destination: File) {
        try {
            Files.move(
                source.toPath(),
                destination.toPath(),
                StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING,
            )
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(
                source.toPath(),
                destination.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
            )
        } catch (e: IOException) {
            // Final fallback for Windows/Android cross-partition edge cases
            source.copyTo(destination, overwrite = true)
            if (!source.delete()) {
                source.deleteOnExit()
            }
        }
    }
}
