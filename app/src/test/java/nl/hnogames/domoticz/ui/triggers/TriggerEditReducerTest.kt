package nl.hnogames.domoticz.ui.triggers

import com.google.android.gms.maps.model.LatLng
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TriggerEditReducerTest {
    private val blank = TriggerDraft(TriggerKey("tag"), name = "Door", serverId = "s1", serverName = "Home")
    private val linked = blank.copy(deviceIdx = 5, deviceName = "Lamp", value = "Level 2", password = "pw", enabled = true)

    private fun reduce(d: TriggerDraft, e: TriggerEdit, missing: Boolean = false) = TriggerEditReducer.reduce(d, e, missing)

    @Test fun toStringMasksPassword() {
        val secret = "s3cr3t-pw"
        val d = linked.copy(password = secret)
        val all = listOf(
            d, TriggerEdit.Link(5, "Lamp", false, secret, null), TriggerEdit.SetPassword(secret),
            TriggerEditReducer.Result(d), TriggerEditReducer.reduce(d, TriggerEdit.SetPassword(secret)),
        )
        for (o in all) assertFalse(o.toString(), o.toString().contains(secret))
    }

    @Test fun moveToBlankServerRefused() {
        for ((id, name) in listOf<Pair<String?, String?>>(null to null, "" to "", "  " to null, null to "Office")) {
            val r = reduce(linked, TriggerEdit.MoveToActiveServer(id, name), missing = true)
            assertEquals(linked, r.draft)
            assertEquals(TriggerEffect.Refused(TriggerRefusal.NO_SERVER), r.effect)
        }
    }

    @Test fun renameTrims() {
        val r = reduce(blank, TriggerEdit.Rename("  Front  "))
        assertEquals("Front", r.draft.name)
        assertEquals(TriggerEffect.None, r.effect)
    }

    @Test fun blankRenameRefused() {
        for (n in listOf("", "   ")) {
            val r = reduce(blank, TriggerEdit.Rename(n))
            assertEquals(blank, r.draft)
            assertEquals(TriggerEffect.Refused(TriggerRefusal.BLANK_NAME), r.effect)
        }
    }

    @Test fun linkSetsDeviceAndEnables() {
        val r = reduce(blank, TriggerEdit.Link(7, "Fan", true, "x", "On")).draft
        assertEquals(7, r.deviceIdx)
        assertEquals("Fan", r.deviceName)
        assertTrue(r.isSceneOrGroup)
        assertEquals("x", r.password)
        assertEquals("On", r.value)
        assertTrue(r.enabled)
    }

    @Test fun linkSameDeviceNullPasswordKeepsSaved() {
        assertEquals("pw", reduce(linked, TriggerEdit.Link(5, "Lamp", false, null, null)).draft.password)
    }

    @Test fun linkDifferentDeviceNullPasswordBecomesEmpty() {
        assertEquals("", reduce(linked, TriggerEdit.Link(6, "Other", false, null, null)).draft.password)
    }

    @Test fun linkSameIdxOtherSceneFlagNullPasswordBecomesEmpty() {
        assertEquals("", reduce(linked, TriggerEdit.Link(5, "Lamp", true, null, null)).draft.password)
    }

    @Test fun linkSameDeviceExplicitPasswordWins() {
        assertEquals("new", reduce(linked, TriggerEdit.Link(5, "Lamp", false, "new", null)).draft.password)
        assertEquals("", reduce(linked, TriggerEdit.Link(5, "Lamp", false, "", null)).draft.password)
    }

    @Test fun relinkToNewIdxDropsOldLevel() {
        val r = reduce(linked, TriggerEdit.Link(6, "Other", false, null, null)).draft
        assertEquals(6, r.deviceIdx)
        assertNull(r.value)
    }

    @Test fun relinkToNewIdxTakesNewLevel() {
        assertEquals("A", reduce(linked, TriggerEdit.Link(6, "Other", false, null, "A")).draft.value)
    }

    @Test fun relinkSameDeviceKeepsLevel() {
        assertEquals("Level 2", reduce(linked, TriggerEdit.Link(5, "Lamp", false, "pw", null)).draft.value)
    }

    @Test fun sameIdxButSceneFlagChangedDropsLevel() {
        assertNull(reduce(linked, TriggerEdit.Link(5, "Lamp", true, null, null)).draft.value)
    }

    @Test fun linkWithoutIdxRefused() {
        val r = reduce(blank, TriggerEdit.Link(0, "x", false, null, null))
        assertEquals(blank, r.draft)
        assertEquals(TriggerEffect.Refused(TriggerRefusal.NO_DEVICE), r.effect)
    }

    @Test fun unlinkClearsAndDisables() {
        val r = reduce(linked.copy(isSceneOrGroup = true), TriggerEdit.Unlink).draft
        assertEquals(0, r.deviceIdx)
        assertEquals("", r.deviceName)
        assertNull(r.value)
        assertEquals("", r.password)
        assertFalse(r.isSceneOrGroup)
        assertFalse(r.enabled)
        assertEquals("Door", r.name)
    }

    @Test fun enableWithoutDeviceRequestsLink() {
        val r = reduce(blank, TriggerEdit.SetEnabled(true))
        assertEquals(blank, r.draft)
        assertEquals(TriggerEffect.RequestLink, r.effect)
    }

    @Test fun enableWithDevice() {
        val r = reduce(linked.copy(enabled = false), TriggerEdit.SetEnabled(true))
        assertTrue(r.draft.enabled)
        assertEquals(TriggerEffect.None, r.effect)
    }

    @Test fun disableAlwaysAllowed() {
        assertFalse(reduce(linked, TriggerEdit.SetEnabled(false)).draft.enabled)
        assertFalse(reduce(linked, TriggerEdit.SetEnabled(false), missing = true).draft.enabled)
    }

    @Test fun levelAndPassword() {
        assertEquals("L3", reduce(linked, TriggerEdit.SetLevel("L3")).draft.value)
        assertEquals(blank, reduce(blank, TriggerEdit.SetLevel("L3")).draft)
        assertEquals("n", reduce(linked, TriggerEdit.SetPassword("n")).draft.password)
        assertEquals("", reduce(linked, TriggerEdit.SetPassword(null)).draft.password)
    }

    @Test fun missingServerRefusesEnableAndLink() {
        val off = linked.copy(enabled = false)
        val e = reduce(off, TriggerEdit.SetEnabled(true), missing = true)
        assertEquals(off, e.draft)
        assertEquals(TriggerEffect.Refused(TriggerRefusal.SERVER_MISSING), e.effect)
        val noDevice = reduce(blank, TriggerEdit.SetEnabled(true), missing = true)
        assertEquals(TriggerEffect.Refused(TriggerRefusal.SERVER_MISSING), noDevice.effect)
        val l = reduce(off, TriggerEdit.Link(9, "x", false, null, null), missing = true)
        assertEquals(off, l.draft)
        assertEquals(TriggerEffect.Refused(TriggerRefusal.SERVER_MISSING), l.effect)
    }

    @Test fun moveToActiveServerRestampsUnlinksAndDisables() {
        val r = reduce(linked, TriggerEdit.MoveToActiveServer("s2", "Office"), missing = true)
        assertEquals(TriggerEffect.None, r.effect)
        assertEquals("s2", r.draft.serverId)
        assertEquals("Office", r.draft.serverName)
        assertEquals(0, r.draft.deviceIdx)
        assertEquals("", r.draft.deviceName)
        assertNull(r.draft.value)
        assertEquals("", r.draft.password)
        assertFalse(r.draft.enabled)
        assertEquals("Door", r.draft.name)
    }

    @Test fun radiusRange() {
        val g = blank.copy(radius = 400)
        assertEquals(50, reduce(g, TriggerEdit.SetRadius(50)).draft.radius)
        assertEquals(10000, reduce(g, TriggerEdit.SetRadius(10000)).draft.radius)
        for (bad in listOf(49, 10001, 0, -5)) {
            val r = reduce(g, TriggerEdit.SetRadius(bad))
            assertEquals(400, r.draft.radius)
            assertEquals(TriggerEffect.Refused(TriggerRefusal.BAD_RADIUS), r.effect)
        }
    }

    @Test fun location() {
        val p = LatLng(52.0, 4.5)
        assertEquals(p, reduce(blank, TriggerEdit.SetLocation(p)).draft.latLng)
    }

    @Test fun aRoutineTriggerIsEnabledWithoutADevice() {
        val r = TriggerEditReducer.reduce(blank, TriggerEdit.SetEnabled(true), inRoutine = true)
        assertTrue(r.draft.enabled)
        assertEquals(TriggerEffect.None, r.effect)
    }
}
