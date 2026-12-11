package nl.hnogames.domoticz.ui.device.card

import nl.hnogames.domoticz.ui.device.DeviceCategory
import nl.hnogames.domoticz.ui.device.DeviceFixtures.device
import nl.hnogames.domoticz.ui.device.DeviceFixtures.mapper
import nl.hnogames.domoticz.ui.device.DeviceFamily
import nl.hnogames.domoticz.ui.device.UiText
import org.junit.Assert.assertEquals
import org.junit.Test

class TileSpanTest {
    private val m = mapper()
    private val base = m.fromDevice(device())
    private fun text(s: String, category: DeviceCategory = DeviceCategory.NEUTRAL) =
        base.copy(family = DeviceFamily.TEXT, status = UiText.Raw(s), category = category)

    @Test fun plainDeviceIsOne() = assertEquals(1, TileSpan.of(base))

    @Test fun cameraIsTwoForAnyFamily() {
        assertEquals(2, TileSpan.of(base.copy(cameraIdx = 3)))
        assertEquals(2, TileSpan.of(text("x").copy(cameraIdx = 3)))
    }

    @Test fun shortTextIsOne() = assertEquals(1, TileSpan.of(text("a".repeat(24))))

    @Test fun longTextIsTwo() = assertEquals(2, TileSpan.of(text("a".repeat(25))))

    @Test fun multilineTextIsTwo() = assertEquals(2, TileSpan.of(text("a\nb")))

    @Test fun alertTextIsTwo() = assertEquals(2, TileSpan.of(text("ok", DeviceCategory.ALERT)))

    @Test fun sensorBySecondaryCount() {
        val s = base.copy(family = DeviceFamily.SENSOR)
        assertEquals(1, TileSpan.of(s))
        assertEquals(1, TileSpan.of(s.copy(secondary = listOf(UiText.Raw("a")))))
        assertEquals(2, TileSpan.of(s.copy(secondary = listOf(UiText.Raw("a"), UiText.Raw("b")))))
    }

    @Test fun otherFamiliesAreOne() {
        for (f in listOf(DeviceFamily.BLINDS_PERCENT, DeviceFamily.SELECTOR, DeviceFamily.SECURITY, DeviceFamily.THERMOSTAT)) {
            assertEquals(f.name, 1, TileSpan.of(base.copy(family = f, secondary = listOf(UiText.Raw("a"), UiText.Raw("b")))))
        }
    }

    @Test fun mappedAlertIsTwo() {
        val alert = m.fromDevice(nl.hnogames.domoticz.ui.device.DeviceFixtures.sensor(type = "General", subType = "Alert", data = "Level 1", typeImg = "Alert"))
        assertEquals(2, TileSpan.of(alert))
    }

    @Test fun mappedSensorBySecondaryCount() {
        val one = m.fromDevice(nl.hnogames.domoticz.ui.device.DeviceFixtures.sensor(data = "21.5 C") { put("Temp", 21.5) })
        assertEquals(1, one.secondary.size)
        assertEquals(1, TileSpan.of(one))
        val two = m.fromDevice(nl.hnogames.domoticz.ui.device.DeviceFixtures.sensor(data = "21.5 C, 45 %") {
            put("Temp", 21.5); put("HumidityStatus", "Comfortable")
        })
        assertEquals(2, two.secondary.size)
        assertEquals(2, TileSpan.of(two))
    }

    @Test fun mappedLongTextIsTwoAndShortTextIsOne() {
        fun mapped(s: String) = m.fromDevice(nl.hnogames.domoticz.ui.device.DeviceFixtures.sensor(type = "General", subType = "Text", data = s, typeImg = "text"))
        assertEquals(1, TileSpan.of(mapped("a".repeat(24))))
        assertEquals(2, TileSpan.of(mapped("a".repeat(25))))
        assertEquals(2, TileSpan.of(mapped("a\nb")))
    }
}
