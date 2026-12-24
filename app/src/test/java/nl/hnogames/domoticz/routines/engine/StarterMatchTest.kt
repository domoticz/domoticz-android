package nl.hnogames.domoticz.routines.engine

import com.google.gson.JsonObject
import nl.hnogames.domoticz.routines.StarterEvent
import nl.hnogames.domoticz.routines.StarterKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StarterMatchTest {
    private val normalize: (String?) -> String = { it.orEmpty().lowercase() }

    private fun routine(id: String, vararg triggers: RoutineStarter) =
        RoutineFixtures.routine(id).copy(triggers = triggers.toList())

    private fun starter(
        kind: StarterKind, source: String, name: String? = null, enabled: Boolean = true,
        data: Map<String, String> = emptyMap(), event: StarterEvent = StarterEvent.CONNECT,
    ) = RoutineStarter(
        kind, source, event, name = name, enabled = enabled,
        data = if (data.isEmpty()) null else JsonObject().also { o -> data.forEach { o.addProperty(it.key, it.value) } },
    )

    private fun hits(observed: Observed, vararg routines: Routine) =
        StarterMatch.hits(routines.toList(), observed, StarterEvent.CONNECT, normalize)

    @Test fun theAddressBeatsTheName() {
        val byName = routine("name", starter(StarterKind.BLUETOOTH, "Car", name = "Car"))
        val byAddress = routine("address", starter(StarterKind.BLUETOOTH, "AA:BB:CC:DD:EE:FF", name = "Car"))
        assertEquals(
            listOf("address"),
            hits(Observed.Bluetooth("AA:BB:CC:DD:EE:FF", "Car"), byName, byAddress).map { it.routineId },
        )
    }

    @Test fun aSwitchedOffAddressStillKeepsTheNameOut() {
        val byName = routine("name", starter(StarterKind.BLUETOOTH, "Car", name = "Car"))
        val off = routine("address", starter(StarterKind.BLUETOOTH, "AA:BB:CC:DD:EE:FF", enabled = false))
        assertEquals(emptyList<StarterHit>(), hits(Observed.Bluetooth("AA:BB:CC:DD:EE:FF", "Car"), byName, off))
    }

    @Test fun aSecondBeaconOfTheSameNameInAnotherRegionIsNotStarted() {
        val hall = routine("hall", starter(StarterKind.BEACON, "u1", data = mapOf("region" to "Hall")))
        val other = routine("other", starter(StarterKind.BEACON, "u1", data = mapOf("region" to "Shed")))
        assertEquals(listOf("hall"), hits(Observed.Beacon("Hall"), hall, other).map { it.routineId })
    }

    @Test fun theStoredSourceAndNameComeBack_oncePerRoutine() {
        val r = routine(
            "r1", starter(StarterKind.BLUETOOTH, "Car", name = "My car"),
            starter(StarterKind.BLUETOOTH, "Car", name = "Again"),
        )
        assertEquals(listOf(StarterHit("r1", "Car", "My car")), hits(Observed.Bluetooth(null, "Car"), r))
    }

    @Test fun anEmptyOrNullEventNeverMatches() {
        // starters that hold nothing, which the reader refuses: matching must not rely on that alone
        val blank = StarterKind.values().mapIndexed { i, kind ->
            routine("r$i", starter(kind, "", name = "", data = mapOf("region" to "", "name" to "", "phrase" to "")))
        }
        val events = StarterKind.values().map { Observed.Source(it, "") } + listOf(
            Observed.Bluetooth(null, null), Observed.Bluetooth("", ""), Observed.Beacon(null), Observed.Beacon(""),
            Observed.Speech(""),
        )
        events.forEach {
            assertEquals("$it", emptyList<StarterHit>(), StarterMatch.hits(blank, it, StarterEvent.CONNECT, normalize))
        }
    }

    @Test fun aQrCodeThatIsKnownButOff() {
        val on = routine("on", starter(StarterKind.QR, "a", event = StarterEvent.FIRE))
        val starterOff = routine("off", starter(StarterKind.QR, "b", enabled = false, event = StarterEvent.FIRE))
        val routineOff = routine("r", starter(StarterKind.QR, "c", event = StarterEvent.FIRE)).copy(enabled = false)
        val all = listOf(on, starterOff, routineOff)
        assertFalse(StarterMatch.qrKnownButOff(all, "a"))
        assertTrue(StarterMatch.qrKnownButOff(all, "b"))
        assertTrue(StarterMatch.qrKnownButOff(all, "c"))
        assertFalse(StarterMatch.qrKnownButOff(all, "unknown"))
    }
}
