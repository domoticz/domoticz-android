package nl.hnogames.domoticz.utils

import java.io.File

/**
 * Older versions cached commands and the device registration, whose URLs hold passcodes and the push token, on disk.
 * The request cache only saves round trips, so it is emptied once.
 */
object VolleyCacheCleanup {
    /** The folder `Volley.newRequestQueue` uses inside the cache folder. */
    private const val FOLDER = "volley"

    /** Deletes the cached replies, once: [marker] is written when none is left. Nothing else is touched. */
    @JvmStatic
    fun clearOnce(cacheDir: File, marker: File) {
        if (marker.exists()) return
        val folder = File(cacheDir, FOLDER)
        val entries = folder.listFiles() ?: if (folder.exists()) return else emptyArray()
        var cleared = true
        for (entry in entries) if (entry.isFile && !entry.delete() && entry.exists()) cleared = false
        if (cleared) runCatching { marker.createNewFile() }
    }
}
