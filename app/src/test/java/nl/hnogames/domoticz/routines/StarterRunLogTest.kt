package nl.hnogames.domoticz.routines

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StarterRunLogTest {
    private class MapStore : StarterRunStore {
        val map = HashMap<String, String>()
        override fun get(key: String): String? = map[key]
        override fun put(key: String, value: String) {
            map[key] = value
        }
        override fun remove(key: String) {
            map.remove(key)
        }
    }

    @Test fun codecRoundTripsEveryEventAndOutcome() {
        for (e in StarterEvent.values()) for (o in RunOutcome.values()) {
            val run = StarterLastRun(1_700_000_000_123L, e, o)
            assertEquals(run, StarterRunCodec.decode(StarterRunCodec.encode(run)))
        }
    }

    @Test fun refusedRoundTrips() {
        val run = StarterLastRun(7, StarterEvent.FIRE, RunOutcome.REFUSED)
        assertEquals("7|FIRE|REFUSED", StarterRunCodec.encode(run))
        assertEquals(run, StarterRunCodec.decode("7|FIRE|REFUSED"))
    }

    @Test fun valueFormat() {
        assertEquals("42|ENTER|SENT", StarterRunCodec.encode(StarterLastRun(42, StarterEvent.ENTER, RunOutcome.SENT)))
    }

    @Test fun malformedValueReadsAsNull() {
        val bad = listOf(
            null, "", "|", "||", "x", "1|ENTER", "1|ENTER|SENT|more", "abc|ENTER|SENT", "-1|ENTER|SENT", "1.5|ENTER|SENT",
            "1|enter|SENT", "1|NOPE|SENT", "1|ENTER|NOPE", "1|ENTER|", "|ENTER|SENT", " 1|ENTER|SENT", "99999999999999999999|ENTER|SENT",
        )
        for (raw in bad) assertNull("[$raw]", StarterRunCodec.decode(raw))
    }

    @Test fun keyIsPrefKeyBarId() {
        assertEquals("nfc_tags|04:AA", StarterRunCodec.key(StarterKind.NFC, "04:AA"))
        assertEquals("geofence_locations|7", StarterRunCodec.key(StarterKind.GEOFENCE, "7"))
        assertEquals("qr_codes|a|b", StarterRunCodec.key(StarterKind.QR, "a|b"))
        assertNull(StarterRunCodec.key(StarterKind.WIFI, null))
    }

    @Test fun recordAndReadBack() {
        val store = MapStore()
        val log = StarterRunLog(store)
        val run = StarterLastRun(5, StarterEvent.DISCONNECT, RunOutcome.WRONG_CODE)
        log.record(StarterKind.BLUETOOTH, "AA:BB", run)
        assertEquals(run, log.last(StarterKind.BLUETOOTH, "AA:BB"))
        assertEquals("5|DISCONNECT|WRONG_CODE", store.map["bluetooth|AA:BB"])
        assertNull(log.last(StarterKind.NFC, "AA:BB"))
        val newer = run.copy(epochMs = 9, outcome = RunOutcome.SENT)
        log.record(StarterKind.BLUETOOTH, "AA:BB", newer)
        assertEquals(newer, log.last(StarterKind.BLUETOOTH, "AA:BB"))
    }

    @Test fun entryWithoutIdRecordsNothing() {
        val store = MapStore()
        StarterRunLog(store).record(StarterKind.WIFI, null, StarterLastRun(1, StarterEvent.CONNECT, RunOutcome.SENT))
        assertTrue(store.map.isEmpty())
        assertNull(StarterRunLog(store).last(StarterKind.WIFI, null))
    }

    @Test fun unreadableStoredValueReadsAsNull() {
        val store = MapStore()
        store.map["nfc_tags|x"] = "garbage"
        assertNull(StarterRunLog(store).last(StarterKind.NFC, "x"))
    }

    @Test fun failingStoreNeverThrows() {
        val broken = object : StarterRunStore {
            override fun get(key: String): String? = throw IllegalStateException("boom")
            override fun put(key: String, value: String) = throw IllegalStateException("boom")
            override fun remove(key: String) = throw IllegalStateException("boom")
        }
        val log = StarterRunLog(broken)
        log.record(StarterKind.NFC, "x", StarterLastRun(1, StarterEvent.FIRE, RunOutcome.FAILED))
        assertNull(log.last(StarterKind.NFC, "x"))
        log.forget(StarterKind.NFC, "x")
    }

    @Test fun forgetDropsOnlyThatEntry() {
        val log = StarterRunLog(MapStore())
        val run = StarterLastRun(1, StarterEvent.FIRE, RunOutcome.SENT)
        log.record(StarterKind.QR, "a", run)
        log.record(StarterKind.QR, "b", run)
        log.record(StarterKind.NFC, "a", run)
        log.forget(StarterKind.QR, "a")
        log.forget(StarterKind.QR, null)
        assertNull(log.last(StarterKind.QR, "a"))
        assertEquals(run, log.last(StarterKind.QR, "b"))
        assertEquals(run, log.last(StarterKind.NFC, "a"))
    }

    @Test fun livesInItsOwnFile() {
        assertEquals("trigger_runs", StarterRunLog.FILE)
    }

    @Test fun storedRecordHasExactlyThreeFieldsAndNoPassword() {
        // a run record is epochMs|event|OUTCOME and nothing else; a password field would make a 4th field
        val store = MapStore()
        val log = StarterRunLog(store)
        for (e in StarterEvent.values()) for (o in RunOutcome.values()) {
            log.record(StarterKind.QR, "secret-hunter2", StarterLastRun(77, e, o))
            val stored = store.map.values.single()
            val fields = stored.split("|")
            assertEquals(stored, 3, fields.size)
            assertEquals("77", fields[0])
            assertEquals(e.name, fields[1])
            assertEquals(o.name, fields[2])
        }
    }
}
