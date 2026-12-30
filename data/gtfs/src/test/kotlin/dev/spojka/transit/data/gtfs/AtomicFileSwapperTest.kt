package dev.spojka.transit.data.gtfs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class AtomicFileSwapperTest {

    @Test
    fun `successful atomic swap replaces live target and cleans up staging and backup`() {
        val dir = Files.createTempDirectory("spoj-swap-ok").toFile()
        try {
            val target = File(dir, "region_cz_brno_jmk.db").apply { writeText("OLD_DB_V1") }
            val staging = File(dir, "region_cz_brno_jmk_staging.db").apply { writeText("NEW_DB_V2") }

            AtomicFileSwapper.swapWithRollback(
                stagingFile = staging,
                targetFile = target,
                validateStaging = { file ->
                    check(file.readText() == "NEW_DB_V2")
                },
            )

            assertEquals("NEW_DB_V2", target.readText())
            assertFalse(staging.exists())
            assertFalse(File(dir, "${target.name}.bak").exists())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `corrupt staging file fails validation, keeps original DB intact, and cleans staging`() {
        val dir = Files.createTempDirectory("spoj-swap-corrupt").toFile()
        try {
            val target = File(dir, "region_cz_brno_jmk.db").apply { writeText("GOOD_LIVE_DB") }
            val staging = File(dir, "region_cz_brno_jmk_staging.db").apply { writeText("CORRUPT_GARBAGE") }

            val threw = runCatching {
                AtomicFileSwapper.swapWithRollback(
                    stagingFile = staging,
                    targetFile = target,
                    validateStaging = { error("integrity_check failed") },
                )
            }.isFailure

            assertTrue(threw)
            assertTrue(target.exists())
            assertEquals("GOOD_LIVE_DB", target.readText())
            assertFalse("Corrupt staging file must be deleted", staging.exists())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `post-swap failure rolls back backup to restore live DB`() {
        val dir = Files.createTempDirectory("spoj-swap-rollback").toFile()
        try {
            val target = File(dir, "region_sk_trencin_tsk.db").apply { writeText("ORIGINAL_SAFE_DB") }
            val staging = File(dir, "region_sk_trencin_tsk_staging.db").apply { writeText("BROKEN_POST_SWAP") }

            val threw = runCatching {
                AtomicFileSwapper.swapWithRollback(
                    stagingFile = staging,
                    targetFile = target,
                    validateStaging = { /* passes initial check */ },
                    onPostSwapVerify = { error("simulated post-swap failure") },
                )
            }.isFailure

            assertTrue(threw)
            assertTrue(target.exists())
            assertEquals("ORIGINAL_SAFE_DB", target.readText())
            assertFalse(staging.exists())
            assertFalse(File(dir, "${target.name}.bak").exists())
        } finally {
            dir.deleteRecursively()
        }
    }
}
