package nl.hnogames.domoticz.ui.device.card

import nl.hnogames.domoticz.ui.device.DeviceKey
import nl.hnogames.domoticz.ui.device.KeySource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class TakenMarksTest {
    private var now = 5_000L
    private val marks = TakenMarks { now }
    private val push = DeviceKey(KeySource.DEVICE, 7)

    @Test
    fun aMarkShowsForASecondOnItsOwnDeviceOnly() {
        assertEquals(0, marks.remaining(push))
        marks.mark(push)
        assertEquals(1000, marks.remaining(push))
        assertEquals(0, marks.remaining(DeviceKey(KeySource.SCENE, 7)))
        assertEquals(0, marks.remaining(DeviceKey(KeySource.DEVICE, 8)))
        assertEquals(0, marks.remaining(null))
        now += 999
        assertEquals(1, marks.remaining(push))
        now += 1
        assertEquals(0, marks.remaining(push))
    }

    @Test
    fun whatIsOnScreenHearsOfANewMark() {
        var heard = 0
        val watcher: () -> Unit = { heard++ }
        marks.watch(watcher)
        marks.watch(watcher)
        marks.mark(push)
        marks.unwatch(watcher)
        marks.mark(push)
        assertEquals(1, heard)
    }

    private fun source(path: String) = File("src/main/java/nl/hnogames/domoticz/$path").readText()

    @Test
    fun onlyATakenMomentaryCommandIsMarked() {
        for (page in listOf("Switches", "Dashboard", "Plan")) {
            val source = source("fragments/$page.java")
            assertEquals(page, 2, Regex("""TakenMarks\.taken\(""").findAll(source).count())
            assertTrue(page, Regex("""if \(BlindActions\.isStop\(jsonAction\)\)\s+TakenMarks\.taken""").containsMatchIn(source))
            val button = source.substringAfter("private void toggleButton(").substringBefore("protected void failed(")
            assertTrue(page, button.contains("TakenMarks.taken(DeviceCardModels.keyOf(clickedSwitch));"))
        }
        val scene = source("fragments/Scenes.java").substringAfter("public void setScene(")
        assertTrue(scene.substringBefore("protected void failed(").contains("TakenMarks.taken("))
    }

    /** A card which is bound again, or for another device, takes the mark of that device or none. */
    @Test
    fun theCardFollowsTheDeviceItShows() {
        val card = source("ui/device/card/DeviceCardView.kt")
        assertTrue(card.substringAfter("private fun bindTile(").contains("takenCheck.key = model.key"))
        assertTrue(card.substringAfter("fun clear() {").substringBefore("fun setFillFraction").contains("takenCheck.key = null"))
    }
}
