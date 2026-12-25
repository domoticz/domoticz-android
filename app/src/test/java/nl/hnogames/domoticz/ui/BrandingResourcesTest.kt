package nl.hnogames.domoticz.ui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BrandingResourcesTest {

    private fun res(path: String): String {
        val candidates = listOf(File("src/main/res/$path"), File("app/src/main/res/$path"))
        return candidates.first { it.isFile }.readText()
    }

    // Without its own app_name the app gets the one of a library ("Seekarc_library").
    @Test
    fun theAppOwnsItsName() {
        val name = Regex("<string name=\"app_name\" translatable=\"false\">([^<]*)</string>")
            .find(res("values/strings.xml"))?.groupValues?.get(1)
        assertEquals("Domoticz", name)
    }

    // The mark must not depend on the launcher icon: that did not show on a device.
    @Test
    fun theMarkIsSelfContained() {
        val mark = res("drawable/ic_domoticz_mark.xml")
        assertTrue(mark.contains("<vector"))
        assertFalse(mark.contains("@mipmap/"))
    }
}
