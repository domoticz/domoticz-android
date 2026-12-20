package nl.hnogames.domoticz.triggers

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TriggerRunLogTest {
    private class MapStore : TriggerRunStore {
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
        for (e in TriggerEvent.values()) for (o in TriggerOutcome.values()) {
            val run = TriggerLastRun(1_700_000_000_123L, e, o)
            assertEquals(run, TriggerRunCodec.decode(TriggerRunCodec.encode(run)))
        }
    }

    @Test fun refusedRoundTrips() {
        val run = TriggerLastRun(7, TriggerEvent.FIRE, TriggerOutcome.REFUSED)
        assertEquals("7|FIRE|REFUSED", TriggerRunCodec.encode(run))
        assertEquals(run, TriggerRunCodec.decode("7|FIRE|REFUSED"))
    }

    @Test fun valueFormat() {
        assertEquals("42|ENTER|SENT", TriggerRunCodec.encode(TriggerLastRun(42, TriggerEvent.ENTER, TriggerOutcome.SENT)))
    }

    @Test fun malformedValueReadsAsNull() {
        val bad = listOf(
            null, "", "|", "||", "x", "1|ENTER", "1|ENTER|SENT|more", "abc|ENTER|SENT", "-1|ENTER|SENT", "1.5|ENTER|SENT",
            "1|enter|SENT", "1|NOPE|SENT", "1|ENTER|NOPE", "1|ENTER|", "|ENTER|SENT", " 1|ENTER|SENT", "99999999999999999999|ENTER|SENT",
        )
        for (raw in bad) assertNull("[$raw]", TriggerRunCodec.decode(raw))
    }

    @Test fun keyIsPrefKeyBarId() {
        assertEquals("nfc_tags|04:AA", TriggerRunCodec.key(TriggerKind.NFC, "04:AA"))
        assertEquals("geofence_locations|7", TriggerRunCodec.key(TriggerKind.GEOFENCE, "7"))
        assertEquals("qr_codes|a|b", TriggerRunCodec.key(TriggerKind.QR, "a|b"))
        assertNull(TriggerRunCodec.key(TriggerKind.WIFI, null))
    }

    @Test fun recordAndReadBack() {
        val store = MapStore()
        val log = TriggerRunLog(store)
        val run = TriggerLastRun(5, TriggerEvent.DISCONNECT, TriggerOutcome.WRONG_CODE)
        log.record(TriggerKind.BLUETOOTH, "AA:BB", run)
        assertEquals(run, log.last(TriggerKind.BLUETOOTH, "AA:BB"))
        assertEquals("5|DISCONNECT|WRONG_CODE", store.map["bluetooth|AA:BB"])
        assertNull(log.last(TriggerKind.NFC, "AA:BB"))
        val newer = run.copy(epochMs = 9, outcome = TriggerOutcome.SENT)
        log.record(TriggerKind.BLUETOOTH, "AA:BB", newer)
        assertEquals(newer, log.last(TriggerKind.BLUETOOTH, "AA:BB"))
    }

    @Test fun entryWithoutIdRecordsNothing() {
        val store = MapStore()
        TriggerRunLog(store).record(TriggerKind.WIFI, null, TriggerLastRun(1, TriggerEvent.CONNECT, TriggerOutcome.SENT))
        assertTrue(store.map.isEmpty())
        assertNull(TriggerRunLog(store).last(TriggerKind.WIFI, null))
    }

    @Test fun unreadableStoredValueReadsAsNull() {
        val store = MapStore()
        store.map["nfc_tags|x"] = "garbage"
        assertNull(TriggerRunLog(store).last(TriggerKind.NFC, "x"))
    }

    @Test fun failingStoreNeverThrows() {
        val broken = object : TriggerRunStore {
            override fun get(key: String): String? = throw IllegalStateException("boom")
            override fun put(key: String, value: String) = throw IllegalStateException("boom")
            override fun remove(key: String) = throw IllegalStateException("boom")
        }
        val log = TriggerRunLog(broken)
        log.record(TriggerKind.NFC, "x", TriggerLastRun(1, TriggerEvent.FIRE, TriggerOutcome.FAILED))
        assertNull(log.last(TriggerKind.NFC, "x"))
        log.forget(TriggerKind.NFC, "x")
    }

    @Test fun forgetDropsOnlyThatEntry() {
        val log = TriggerRunLog(MapStore())
        val run = TriggerLastRun(1, TriggerEvent.FIRE, TriggerOutcome.SENT)
        log.record(TriggerKind.QR, "a", run)
        log.record(TriggerKind.QR, "b", run)
        log.record(TriggerKind.NFC, "a", run)
        log.forget(TriggerKind.QR, "a")
        log.forget(TriggerKind.QR, null)
        assertNull(log.last(TriggerKind.QR, "a"))
        assertEquals(run, log.last(TriggerKind.QR, "b"))
        assertEquals(run, log.last(TriggerKind.NFC, "a"))
    }

    @Test fun livesInItsOwnFile() {
        assertEquals("trigger_runs", TriggerRunLog.FILE)
    }

    @Test fun storedRecordHasExactlyThreeFieldsAndNoPassword() {
        // a run record is epochMs|event|OUTCOME and nothing else; a password field would make a 4th field
        val store = MapStore()
        val log = TriggerRunLog(store)
        for (e in TriggerEvent.values()) for (o in TriggerOutcome.values()) {
            log.record(TriggerKind.QR, "secret-hunter2", TriggerLastRun(77, e, o))
            val stored = store.map.values.single()
            val fields = stored.split("|")
            assertEquals(stored, 3, fields.size)
            assertEquals("77", fields[0])
            assertEquals(e.name, fields[1])
            assertEquals(o.name, fields[2])
        }
    }
}
