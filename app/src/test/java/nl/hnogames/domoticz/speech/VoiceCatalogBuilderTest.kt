package nl.hnogames.domoticz.speech

import nl.hnogames.domoticz.ui.device.DeviceCategory
import nl.hnogames.domoticz.ui.device.DeviceFamily
import nl.hnogames.domoticz.ui.device.DeviceFixtures
import nl.hnogames.domoticzapi.Containers.DevicesInfo
import nl.hnogames.domoticzapi.Containers.PlanInfo
import nl.hnogames.domoticzapi.Containers.SceneInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceCatalogBuilderTest {
    private val mapper = DeviceFixtures.mapper()

    private fun build(devices: List<DevicesInfo>, scenes: List<SceneInfo>? = null) =
        VoiceCatalogBuilder.build("srv", "Home", devices, scenes, rooms, ::facts, 42L)

    private val rooms = listOf(VoiceRoom(2, "Kitchen"), VoiceRoom(3, "Hall"))

    private fun facts(d: DevicesInfo): VoiceCatalogFacts {
        val model = mapper.fromDevice(d)
        return VoiceCatalogFacts(model.family, model.category == DeviceCategory.LIGHT)
    }

    private fun plan(idx: Int, name: String) =
        PlanInfo(org.json.JSONObject().put("idx", "$idx").put("Name", name).put("Devices", 1).put("Order", "1"))

    @Test fun hiddenAndUnnamedPlansAreNoRooms() {
        val plans = listOf(plan(2, "Kitchen"), plan(3, "\$Hidden"), plan(4, " "), plan(0, "Zero"), plan(2, "Again"))
        assertEquals(listOf(VoiceRoom(2, "Kitchen")), VoiceCatalogBuilder.rooms(plans))
        assertEquals(
            VoiceCatalogBuilder.MAX_ROOMS,
            VoiceCatalogBuilder.rooms((1..VoiceCatalogBuilder.MAX_ROOMS + 5).map { plan(it, "Room $it") }).size,
        )
    }

    @Test fun plansThatCouldNotBeReadKeepTheRoomsOfTheSameServer() {
        val previous = VoiceCatalog("srv", emptyList(), 1L, rooms = rooms)
        assertEquals(rooms, VoiceCatalogBuilder.rooms(null, previous, "srv"))
        assertEquals(emptyList<VoiceRoom>(), VoiceCatalogBuilder.rooms(null, previous, "other"))
        assertEquals(emptyList<VoiceRoom>(), VoiceCatalogBuilder.rooms(null, null, "srv"))
        assertEquals(emptyList<VoiceRoom>(), VoiceCatalogBuilder.rooms(emptyList(), previous, "srv"))
    }

    @Test fun aDeviceKeepsItsKnownRoomsAndWhetherItIsALight() {
        val c = build(
            listOf(
                dev(1, "Ceiling", extra = { put("PlanIDs", org.json.JSONArray("[2,3,9,0]")); put("TypeImg", "lightbulb") }),
                dev(2, "Kettle", extra = { put("CustomImage", 1); put("Image", "water"); put("TypeImg", "lightbulb") }),
            ),
        )
        assertEquals(rooms, c.rooms)
        assertEquals(listOf(2, 3), c.candidates[0].rooms)
        assertTrue(c.candidates[0].light)
        assertEquals(emptyList<Int>(), c.candidates[1].rooms)
        assertFalse(c.candidates[1].light)
    }

    private fun dev(idx: Int, name: String, extra: org.json.JSONObject.() -> Unit = {}, switchTypeVal: Int = 0, type: String = "Light/Switch") =
        DeviceFixtures.device(idx = idx, name = name, switchTypeVal = switchTypeVal, type = type, extra = extra)

    private fun scene(idx: Int, name: String, type: String = "Scene", prot: Boolean = false) =
        DeviceFixtures.scene(type = type, protected = prot, idx = idx).also { it.name = name }

    @Test fun headerCarriesServerAndTime() {
        val c = build(listOf(dev(1, "Lamp")))
        assertEquals("srv", c.serverId)
        assertEquals("Home", c.serverName)
        assertEquals(42L, c.loadedAt)
    }

    @Test fun aLockIsKeptAsRefused() {
        val c = build(listOf(dev(1, "Front door", switchTypeVal = 19)))
        assertEquals(VoiceRefusal.LOCK, c.candidates.single().refused)
    }

    @Test fun aProtectedDeviceIsKeptAsProtected() {
        val c = build(listOf(dev(1, "Safe light", extra = { put("Protected", true) })))
        assertEquals(VoiceRefusal.PROTECTED, c.candidates.single().refused)
    }

    @Test fun aProtectedSensorIsDropped() {
        assertTrue(build(listOf(DeviceFixtures.sensor(extra = { put("Protected", true) }))).candidates.isEmpty())
    }

    private fun thermostat(idx: Int, type: String, hardware: String? = null) =
        DeviceFixtures.sensor(type = type, subType = "SetPoint", idx = idx, extra = {
            put("SetPoint", "21.5")
            hardware?.let { put("HardwareName", it) }
        }).also { it.name = "Heat $idx" }

    @Test fun aThermostatIsKept() {
        val c = build(listOf(thermostat(1, "Thermostat")))
        assertEquals(DeviceFamily.THERMOSTAT, c.candidates.single().family)
        assertNull(c.candidates.single().refused)
    }

    @Test fun anEvohomeZoneIsSkipped() {
        // only type Heating from the evohome hardware is a zone
        val c = build(listOf(thermostat(1, "Heating", "evohome"), thermostat(2, "Heating", "Dummy"), thermostat(3, "Thermostat", "evohome")))
        assertEquals(listOf(2, 3), c.candidates.map { it.key.idx })
    }

    @Test fun aSensorIsNoCommandTargetButCanBeAskedAbout() {
        val c = build(listOf(DeviceFixtures.sensor()))
        assertTrue(c.candidates.isEmpty())
        assertEquals(1, c.sensors.size)
    }

    @Test fun hiddenAndBlankNamesAreDropped() {
        assertTrue(build(listOf(dev(1, "\$hidden"), dev(2, "  "))).candidates.isEmpty())
    }

    @Test fun sceneRowsOfTheDeviceListAreLeftToTheSceneList() {
        val c = build(listOf(dev(5, "Movie", type = "Scene"), dev(1, "Lamp")), listOf(scene(5, "Movie")))
        assertEquals(listOf(VoiceKey(VoiceTargetKind.DEVICE, 1), VoiceKey(VoiceTargetKind.SCENE, 5)), c.candidates.map { it.key })
    }

    @Test fun duplicateKeysKeepTheFirst() {
        val c = build(listOf(dev(1, "Lamp"), dev(1, "Lamp again")))
        assertEquals("Lamp", c.candidates.single().name)
    }

    @Test fun groupAndSceneKindsAndProtection() {
        val c = build(emptyList(), listOf(scene(1, "Movie"), scene(2, "Downstairs", "Group"), scene(3, "Vault", prot = true)))
        assertEquals(VoiceTargetKind.SCENE, c.candidates[0].key.kind)
        assertEquals(DeviceFamily.SCENE, c.candidates[0].family)
        assertEquals(VoiceTargetKind.GROUP, c.candidates[1].key.kind)
        assertEquals(DeviceFamily.GROUP, c.candidates[1].family)
        assertNull(c.candidates[1].refused)
        assertEquals(VoiceRefusal.PROTECTED, c.candidates[2].refused)
    }

    @Test fun capsAt2000() {
        val c = build((1..2100).map { dev(it, "Lamp $it") })
        assertEquals(2000, c.candidates.size)
    }

    @Test fun devicesCannotStarveScenesAndGroups() {
        val scenes = (1..5).map { scene(it, "Scene $it") } + scene(6, "Floor", "Group")
        val c = build((1..2100).map { dev(it, "Lamp $it") }, scenes)
        assertEquals(2000, c.candidates.size)
        assertEquals(6, c.candidates.count { it.key.kind != VoiceTargetKind.DEVICE })
        assertEquals(1994, c.candidates.count { it.key.kind == VoiceTargetKind.DEVICE })
    }

    @Test fun theSceneReserveIsBounded() {
        val scenes = (1..300).map { scene(it, "Scene $it") }
        val c = build((1..2100).map { dev(it, "Lamp $it") }, scenes)
        assertEquals(2000, c.candidates.size)
        assertEquals(VoiceCatalogBuilder.SCENE_RESERVE, c.candidates.count { it.key.kind == VoiceTargetKind.SCENE })
    }
}
