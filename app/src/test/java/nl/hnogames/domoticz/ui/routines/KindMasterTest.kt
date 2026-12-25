package nl.hnogames.domoticz.ui.routines

import nl.hnogames.domoticz.routines.StarterKind
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class KindMasterTest {
    @Test fun theSwitchIsStoredAndThenSetsItsEffectsInMotion() {
        val events = ArrayList<String>()
        val effects = object : StarterSideEffects {
            override fun masterChanged(kind: StarterKind, on: Boolean) { events.add("effect ${kind.name} $on") }
        }
        KindMaster.set(StarterKind.GEOFENCE, true, { k, on -> events.add("pref ${k.name} $on") }, effects)
        assertEquals(listOf("pref GEOFENCE true", "effect GEOFENCE true"), events)
    }

    @Test fun onlyTheSwitchesAnImportChangedAreActedOn() {
        val events = ArrayList<String>()
        val effects = object : StarterSideEffects {
            override fun masterChanged(kind: StarterKind, on: Boolean) {
                events.add("${kind.name} $on")
                if (kind == StarterKind.WIFI) error("no scheduler")
            }
        }
        KindMaster.follow(
            setOf(StarterKind.BEACON, StarterKind.NFC), setOf(StarterKind.WIFI, StarterKind.GEOFENCE, StarterKind.NFC),
            effects,
        ) { events.add("failed") }
        assertEquals(listOf("WIFI true", "failed", "BEACON false", "GEOFENCE true").sorted(), events.sorted())
    }

    /** A tile or screen that writes the pref itself leaves out what goes with it, as forgetting the state of places. */
    @Test fun nothingElseWritesAMasterPref() {
        val write = Regex("""\.set(NFC|QRCode|Wifi|Bluetooth|Beacon|Geofence|Speech)Enabled\(""")
        val writers = File("src/main/java").walk()
            .filter { it.isFile && write.containsMatchIn(it.readText()) }.map { it.name }.toList()
        assertEquals(listOf("KindMasterController.kt"), writers)
    }
}
