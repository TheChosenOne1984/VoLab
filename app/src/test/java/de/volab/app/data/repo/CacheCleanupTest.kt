package de.volab.app.data.repo

import com.google.common.truth.Truth.assertThat
import java.io.File
import java.nio.file.Files
import org.junit.Test

class CacheCleanupTest {
    @Test
    fun `old files and empty folders go, recent ones stay`() {
        val dir = Files.createTempDirectory("cache").toFile()
        val now = 10_000_000L
        val oldQr = File(dir, "qr/volab-1-von-2.png").apply {
            parentFile!!.mkdirs()
            writeText("x")
            setLastModified(
                now - 2 * CacheCleanup.KEEP_MS,
            )
        }
        val newQr = File(dir, "qr/volab-2-von-2.png").apply {
            writeText("x")
            setLastModified(now - 1000)
        }
        val oldPhoto = File(dir, "ai/vokabeln.jpg").apply {
            parentFile!!.mkdirs()
            writeText("x")
            setLastModified(
                now - 2 * CacheCleanup.KEEP_MS,
            )
        }

        val removed = CacheCleanup.removeOld(dir, now)

        assertThat(removed).isEqualTo(2)
        assertThat(oldQr.exists()).isFalse()
        assertThat(oldPhoto.exists()).isFalse()
        assertThat(File(dir, "ai").exists()).isFalse()
        assertThat(newQr.exists()).isTrue()
        dir.deleteRecursively()
    }
}
