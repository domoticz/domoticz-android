package nl.hnogames.domoticz.ui.device.history

import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.ui.device.UiText
import nl.hnogames.domoticzapi.Containers.NotificationInfo
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class NotificationFormatterTest {
    private fun info(custom: String? = null, params: String? = null, priority: Int = 0, systems: String? = null) =
        NotificationInfo(JSONObject().apply {
            put("idx", 1)
            custom?.let { put("CustomMessage", it) }
            params?.let { put("Params", it) }
            put("Priority", priority)
            systems?.let { put("ActiveSystems", it) }
        })

    @Test
    fun customMessageWinsOverParams() {
        assertEquals(UiText.Raw("Door open"), NotificationFormatter.format(info(custom = "Door open", params = "1;2")).title)
    }

    @Test
    fun paramsReplaceSemicolonsWithSpaces() {
        assertEquals(UiText.Raw("temp 1 above"), NotificationFormatter.format(info(custom = " ", params = "temp;1;above")).title)
        assertEquals(UiText.Raw(""), NotificationFormatter.format(info()).title)
    }

    @Test
    fun priorityLabels() {
        val expected = mapOf(
            0 to R.string.normal, 1 to R.string.high, 2 to R.string.emergency, -1 to R.string.low, -2 to R.string.verylow
        )
        for ((p, res) in expected) {
            assertEquals(UiText.Labeled(UiText.Res(R.string.priority), UiText.Res(res)), NotificationFormatter.format(info(priority = p)).priority)
        }
        assertEquals(UiText.Labeled(UiText.Res(R.string.priority), UiText.Raw("7")), NotificationFormatter.format(info(priority = 7)).priority)
    }

    @Test
    fun systems() {
        assertEquals(UiText.Res(R.string.allsystems), NotificationFormatter.format(info()).systems)
        assertEquals(UiText.Res(R.string.allsystems), NotificationFormatter.format(info(systems = "")).systems)
        assertEquals(
            UiText.Labeled(UiText.Res(R.string.systems), UiText.Raw("gcm, http")),
            NotificationFormatter.format(info(systems = "gcm;http")).systems
        )
    }
}
