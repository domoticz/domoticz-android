package nl.hnogames.domoticz.ui.dialog

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class DevicePickerSingleStateTest {
    private fun dev(idx: Int, name: String, scene: Boolean = false, prot: Boolean = false, sel: Boolean = false, levels: List<String> = emptyList()) =
        DevicePickerResult(idx, name, scene, prot, sel, levels)

    private val devices = listOf(dev(1, "Lamp"), dev(1, "Scene one", scene = true), dev(7, "Heater", sel = true, levels = listOf("Off", "Low")))

    @Test fun loadedKeepsTheSkippedCount() {
        assertEquals(DevicePickerSingleState.Loaded(devices, 2), DevicePickerSingleState.Loading.finished(devices, null, 2))
        assertEquals(0, (DevicePickerSingleState.Loading.finished(devices, null) as DevicePickerSingleState.Loaded).skipped)
    }

    @Test fun loadFinishesLoadedOrOffline() {
        val loaded = DevicePickerSingleState.Loading.finished(devices, null)
        assertTrue(loaded is DevicePickerSingleState.Loaded)
        assertTrue(loaded.canPick)
        val off = DevicePickerSingleState.Loading.finished(null, "x")
        assertEquals(DevicePickerSingleState.Offline("x"), off)
        assertFalse(off.canPick)
    }

    @Test fun retryOnlyFromOffline() {
        assertSame(DevicePickerSingleState.Loading, DevicePickerSingleState.Offline("x").retry())
        val loaded = DevicePickerSingleState.Loaded(devices)
        assertSame(loaded, loaded.retry())
        assertSame(DevicePickerSingleState.Loading, DevicePickerSingleState.Loading.retry())
        assertSame(DevicePickerSingleState.ServerMissing, DevicePickerSingleState.ServerMissing.retry())
    }

    @Test fun serverMissingStaysMissing() {
        assertSame(DevicePickerSingleState.ServerMissing, DevicePickerSingleState.ServerMissing.finished(devices, null))
        assertSame(DevicePickerSingleState.ServerMissing, DevicePickerSingleState.ServerMissing.finished(null, "x"))
        assertFalse(DevicePickerSingleState.ServerMissing.canPick)
    }

    @Test fun filterByNameAndIdx() {
        val s = DevicePickerSingleState.Loaded(devices)
        assertEquals(3, s.shown("").size)
        assertEquals(listOf("Heater"), s.shown("heat").map { it.name })
        assertEquals(listOf("Lamp", "Scene one"), s.shown("1").map { it.name })
        assertTrue(s.shown("zzz").isEmpty())
    }

    @Test fun notLoadedShowsNothing() {
        assertTrue(DevicePickerSingleState.Loading.shown("").isEmpty())
        assertTrue(DevicePickerSingleState.Offline(null).shown("").isEmpty())
        assertTrue(DevicePickerSingleState.ServerMissing.shown("").isEmpty())
    }

    @Test fun pickResolvesByRowPositionNotIdx() {
        val s = DevicePickerSingleState.Loaded(devices)
        val shown = s.shown("1")
        // idx 1 is both a device and a scene
        assertEquals(devices[1], s.pick(shown, 1))
        assertEquals(devices[2], s.pick(s.shown("heat"), 0))
        assertNull(s.pick(shown, 5))
        assertNull(DevicePickerSingleState.Loading.pick(shown, 0))
    }

    @Test fun resultCarriesFlagsAndLevels() {
        val p = DevicePickerSingleState.Loaded(devices).pick(DevicePickerSingleState.Loaded(devices).shown("heat"), 0)!!
        assertTrue(p.isSelector)
        assertEquals(listOf("Off", "Low"), p.levelNames)
        assertFalse(p.isSceneOrGroup)
    }
}
