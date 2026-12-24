package nl.hnogames.domoticz.utils

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class VolleyCacheCleanupTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun theRequestCacheIsEmptiedOnceAndNothingElse() {
        val cache = folder.newFolder("cache")
        val volley = File(cache, "volley").apply { mkdir() }
        val old = File(volley, "123").apply { writeText("passcode") }
        val other = File(cache, "image").apply { writeText("x") }
        val marker = File(folder.root, "marker")

        VolleyCacheCleanup.clearOnce(cache, marker)

        assertFalse(old.exists())
        assertTrue(volley.isDirectory)
        assertTrue(other.exists())
        assertTrue(marker.exists())

        val later = File(volley, "456").apply { writeText("devices") }
        VolleyCacheCleanup.clearOnce(cache, marker)
        assertTrue(later.exists())
    }

    @Test
    fun aMissingCacheIsDoneToo() {
        val marker = File(folder.root, "marker")
        VolleyCacheCleanup.clearOnce(folder.newFolder("cache"), marker)
        assertTrue(marker.exists())
    }
}
