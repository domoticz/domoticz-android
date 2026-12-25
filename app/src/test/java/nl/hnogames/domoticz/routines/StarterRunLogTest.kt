package nl.hnogames.domoticz.routines

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StarterRunLogTest {
    @Test fun codecReadsEveryEventAndOutcome() {
        for (e in StarterEvent.values()) for (o in RunOutcome.values()) {
            assertEquals(
                StarterLastRun(1_700_000_000_123L, e, o),
                StarterRunCodec.decode("1700000000123|${e.name}|${o.name}"),
            )
        }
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

    @Test fun livesInItsOwnFile() {
        assertEquals("trigger_runs", StarterRunLog.FILE)
    }
}
