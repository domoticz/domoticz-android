package nl.hnogames.domoticz.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import java.io.File

class CommandAnnouncementTest {
    @Test
    fun onlyToAScreenReaderNotOverTheLockAndNotTwice() {
        for (reader in listOf(false, true)) for (locked in listOf(false, true)) for (speaks in listOf(false, true)) {
            assertEquals(
                "$reader $locked $speaks", reader && !locked && !speaks,
                CommandAnnouncement.wanted(reader, locked, speaks),
            )
        }
    }

    /** What only a device could show otherwise: no command answers with a vibration alone. */
    @Test
    fun eachTakenCommandIsAnnounced() {
        val main = File("src/main/java/nl/hnogames/domoticz")
        for (file in listOf("ui/ThermostatCommands.kt", "ui/device/color/ColorCommands.kt")) {
            assertFalse(file, File(main, file).readText().contains("Haptics.confirm("))
        }
    }
}
