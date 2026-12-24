package nl.hnogames.domoticz.speech

import nl.hnogames.domoticz.triggers.routine.SensorValues
import nl.hnogames.domoticz.ui.device.DeviceFamily
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

class VoiceAnswerTest {
    private val questions = VoiceAskStrings.questions()

    private fun device(
        idx: Int, name: String, family: DeviceFamily, vararg quantities: VoiceQuantity,
        refused: VoiceRefusal? = null, rooms: List<Int> = emptyList(),
    ) = VoiceCandidate(VoiceKey(VoiceTargetKind.DEVICE, idx), name, family, refused, null, false, rooms, quantities.toList())

    private val catalog = VoiceCatalog(
        "srv",
        listOf(
            device(1, "Kitchen light", DeviceFamily.TOGGLE),
            device(2, "Front door lock", DeviceFamily.TOGGLE, refused = VoiceRefusal.LOCK),
            device(3, "Safe", DeviceFamily.TOGGLE, refused = VoiceRefusal.PROTECTED),
            device(4, "Living room thermostat", DeviceFamily.THERMOSTAT, VoiceQuantity.SETPOINT, rooms = listOf(9)),
        ),
        0L, rooms = listOf(VoiceRoom(9, "Living room"), VoiceRoom(8, "Attic")),
        sensors = listOf(
            device(5, "Sensor A", DeviceFamily.SENSOR, VoiceQuantity.TEMPERATURE, VoiceQuantity.HUMIDITY, rooms = listOf(9)),
            device(6, "Outside temperature", DeviceFamily.SENSOR, VoiceQuantity.TEMPERATURE),
            device(7, "Washer", DeviceFamily.SENSOR, VoiceQuantity.POWER),
            device(8, "Dryer", DeviceFamily.SENSOR, VoiceQuantity.POWER),
        ),
    )

    private fun find(said: String) = VoiceAnswer.find(questions.read(listOf(said))!!.parses, catalog, setOf("the"), Locale.ENGLISH)

    private fun idx(said: String) = (find(said) as VoiceTarget.Read).candidate.key.idx

    @Test fun findsTheDevice() {
        assertEquals(1, idx("is the kitchen light on"))
        assertEquals(5, idx("how warm is the living room?"))
        assertEquals(5, idx("how humid is it in the living room"))
        assertEquals(4, idx("what is the living room set to"))
        assertEquals(6, idx("what is the temperature outside"))
        assertEquals(8, idx("how much power is the dryer using"))
        val power = find("how much power are we using") as VoiceTarget.Choose
        assertEquals(listOf(7, 8), power.candidates.map { it.key.idx })
        assertEquals(VoiceTarget.None, find("how warm is the attic"))
        assertEquals(VoiceTarget.None, find("is the spaceship open"))
    }

    @Test fun locksAndProtectedDevicesAreRefused() {
        assertEquals(VoiceTarget.Refused("Front door lock", VoiceRefusal.LOCK), find("is the front door lock open"))
        assertEquals(VoiceTarget.Refused("Safe", VoiceRefusal.PROTECTED), find("is the safe on"))
    }

    private fun read(
        json: String, subject: VoiceSubject, family: DeviceFamily = DeviceFamily.SENSOR, levels: List<String>? = null,
    ) = VoiceAnswer.read(JSONObject(json), SensorValues.Units("C", ""), subject, family, levels, "2026-12-24 12:00:00")

    private fun value(vararg parts: VoicePart, age: Long? = null) = VoiceReading.Value(parts.toList(), age)

    @Test fun readsTheServersValues() {
        assertEquals(
            value(
                VoicePart.Number(21.5, "°C", VoiceQuantity.TEMPERATURE), VoicePart.Number(55.0, "%", VoiceQuantity.HUMIDITY),
            ),
            read("""{"Temp":21.5,"Humidity":55,"LastUpdate":"2026-12-24 11:59:00"}""", VoiceSubject.TEMPERATURE),
        )
        assertEquals(
            value(VoicePart.Number(320.0, "Watt", VoiceQuantity.POWER), age = 90),
            read("""{"Usage":"320 Watt","LastUpdate":"2026-12-24 10:30:00"}""", VoiceSubject.POWER),
        )
        assertEquals(value(VoicePart.Text("about 3 kWh")), read("""{"CounterToday":"about 3 kWh"}""", VoiceSubject.ENERGY))
        assertEquals(VoiceReading.Unreachable, read("""{"Temp":1,"HaveTimeout":true}""", VoiceSubject.TEMPERATURE))
        assertEquals(VoiceReading.Unknown, read("{}", VoiceSubject.TEMPERATURE))
    }

    @Test fun readsStatesAndLevels() {
        assertEquals(
            value(VoicePart.State(VoiceStatus.OPEN)), read("""{"Status":"Open"}""", VoiceSubject.STATE, DeviceFamily.BINARY_SENSOR),
        )
        assertEquals(
            value(VoicePart.State(VoiceStatus.OFF)),
            read("""{"Status":"Off","LevelInt":50}""", VoiceSubject.LEVEL, DeviceFamily.DIMMER),
        )
        assertEquals(
            value(VoicePart.Number(47.0, "%")),
            read("""{"Status":"Set Level","LevelInt":7,"MaxDimLevel":15}""", VoiceSubject.LEVEL, DeviceFamily.DIMMER),
        )
        assertEquals(
            value(VoicePart.Text("Away")),
            read("""{"Status":"Set Level","LevelInt":10}""", VoiceSubject.STATE, DeviceFamily.SELECTOR, listOf("Off", "Away")),
        )
    }

    @Test fun aLockNamedAsItsRoomGivesTheRoomsSensors() {
        val garage = VoiceCatalog(
            "srv",
            listOf(
                device(1, "Garage", DeviceFamily.TOGGLE, VoiceQuantity.TEMPERATURE, refused = VoiceRefusal.LOCK, rooms = listOf(3)),
            ),
            0L, rooms = listOf(VoiceRoom(3, "Garage")),
            sensors = listOf(
                device(2, "Sensor B", DeviceFamily.SENSOR, VoiceQuantity.TEMPERATURE, rooms = listOf(3)),
                device(3, "Sensor C", DeviceFamily.SENSOR, VoiceQuantity.TEMPERATURE, refused = VoiceRefusal.PROTECTED, rooms = listOf(3)),
            ),
        )
        fun ask(said: String, catalog: VoiceCatalog = garage) =
            VoiceAnswer.find(questions.read(listOf(said))!!.parses, catalog, setOf("the"), Locale.ENGLISH)

        assertEquals(2, (ask("what is the temperature in the garage") as VoiceTarget.Read).candidate.key.idx)
        val refused = VoiceTarget.Refused("Garage", VoiceRefusal.LOCK)
        assertEquals(refused, ask("is the garage open"))
        // nothing in the room may be read for it: refused as before
        assertEquals(refused, ask("what is the humidity in the garage"))
        assertEquals(refused, ask("what is the temperature in the garage", garage.copy(sensors = garage.sensors.drop(1))))
    }

    @Test fun saysWhenNotEveryDeviceIsOffered() {
        fun meters(n: Int) = VoiceCatalog(
            "srv", emptyList(), 0L,
            sensors = (1..n).map { device(it, "Meter $it", DeviceFamily.SENSOR, VoiceQuantity.POWER) },
        )
        fun ask(n: Int) = VoiceAnswer.find(
            questions.read(listOf("how much power are we using"))!!.parses, meters(n), setOf("the"), Locale.ENGLISH,
        ) as VoiceTarget.Choose
        assertEquals(false, ask(VoiceAnswer.MAX_CHOICES).more)
        assertEquals(true, ask(VoiceAnswer.MAX_CHOICES + 1).more)
        assertEquals(VoiceAnswer.MAX_CHOICES, ask(VoiceAnswer.MAX_CHOICES + 1).candidates.size)
    }
}
