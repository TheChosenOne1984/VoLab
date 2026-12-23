package de.volab.app.data.repo

import java.io.File

/**
 * Removes old files from the app's cache at start (audit L10): QR pictures and the redacted photo for a KI-App stay
 * there after sharing, and Android only clears the cache when space runs low. Recent files are kept, so a share that
 * the other app is still reading does not break.
 */
object CacheCleanup {
    const val KEEP_MS = 60 * 60 * 1000L

    /** Deletes files under [dir] older than [keepMs], and folders that end up empty. Returns how many files went. */
    fun removeOld(dir: File, now: Long, keepMs: Long = KEEP_MS): Int {
        var removed = 0
        dir.listFiles()?.forEach { f ->
            if (f.isDirectory) {
                removed += removeOld(f, now, keepMs)
                if (f.list()?.isEmpty() == true) f.delete()
            } else if (now - f.lastModified() > keepMs && f.delete()) {
                removed++
            }
        }
        return removed
    }
}
