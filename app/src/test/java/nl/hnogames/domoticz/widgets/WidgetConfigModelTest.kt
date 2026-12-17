package nl.hnogames.domoticz.widgets

import nl.hnogames.domoticz.ui.device.DeviceFixtures
import nl.hnogames.domoticzapi.Containers.ServerInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetConfigModelTest {
    private fun server(name: String, id: String): ServerInfo {
        val s = ServerInfo()
        s.serverName = name
        s.serverUniqueId = id
        s.remoteServerUrl = "host"
        s.remoteServerPort = "8080"
        return s
    }

    private val home = server("Home", "id-home")
    private val office = server("Office", "id-office")

    private fun item(idx: Int, scene: Boolean = false, type: String = "Light/Switch", prot: Boolean = false, json: String? = "{}") =
        ConfigItem(idx, "Item $idx", type, scene, prot, json)

    @Test
    fun deviceSelectionMapsToEntityFields() {
        val sel = WidgetConfigModel.select(item(7, json = "{\"idx\":\"7\"}"), office, null)
        assertEquals(7, sel.entityIdx)
        assertEquals("Item 7", sel.entityName)
        assertEquals("Light/Switch", sel.entityType)
        assertFalse(sel.isScene)
        assertEquals("id-office", sel.serverId)
        assertEquals("Office", sel.serverName)
        assertNull(sel.password)
        assertEquals("{\"idx\":\"7\"}", sel.cacheJson)
    }

    @Test
    fun sceneAndGroupSelectionsAreScenes() {
        val scene = WidgetConfigModel.select(item(3, scene = true, type = "Scene"), home, null)
        assertTrue(scene.isScene)
        assertEquals("Scene", scene.entityType)
        val group = WidgetConfigModel.select(item(4, scene = true, type = "Group"), home, null)
        assertTrue(group.isScene)
        assertEquals("Group", group.entityType)
        assertTrue(ConfigItem.isSceneType("Scene"))
        assertTrue(ConfigItem.isSceneType("Group"))
        assertFalse(ConfigItem.isSceneType("Light/Switch"))
        assertFalse(ConfigItem.isSceneType(null))
    }

    @Test
    fun passcodeIsKeptOnlyForProtectedItemsAndWhenTyped() {
        assertEquals("1234", WidgetConfigModel.select(item(1, prot = true), home, "1234").password)
        assertNull(WidgetConfigModel.select(item(1, prot = true), home, "").password)
        assertNull(WidgetConfigModel.select(item(1, prot = true), home, null).password)
        assertNull(WidgetConfigModel.select(item(1, prot = false), home, "1234").password)
    }

    @Test
    fun emptyJsonDoesNotSeedTheCache() {
        assertNull(WidgetConfigModel.select(item(1, json = ""), home, null).cacheJson)
        assertNull(WidgetConfigModel.select(item(1, json = null), home, null).cacheJson)
    }

    @Test
    fun preselectMatchesIdxAndKind() {
        val items = listOf(item(5), item(5, scene = true, type = "Scene"), item(9))
        assertEquals(0, WidgetConfigModel.preselect(items, 5, false))
        assertEquals(1, WidgetConfigModel.preselect(items, 5, true))
        assertEquals(2, WidgetConfigModel.preselect(items, 9, false))
        assertEquals(-1, WidgetConfigModel.preselect(items, 9, true))
        assertEquals(-1, WidgetConfigModel.preselect(items, 42, false))
        assertEquals(-1, WidgetConfigModel.preselect(items, null, false))
        assertEquals(-1, WidgetConfigModel.preselect(emptyList(), 5, false))
    }

    @Test
    fun serverPickerNeedsMultiServerAndMoreThanOneServer() {
        assertTrue(WidgetConfigModel.showServerPicker(true, 2))
        assertTrue(WidgetConfigModel.showServerPicker(true, 5))
        assertFalse(WidgetConfigModel.showServerPicker(true, 1))
        assertFalse(WidgetConfigModel.showServerPicker(true, 0))
        assertFalse(WidgetConfigModel.showServerPicker(false, 3))
    }

    @Test
    fun initialServerIsThePinnedOneElseTheActiveOne() {
        val list = listOf(home, office)
        assertEquals(1, WidgetConfigModel.initialServerIndex(list, "id-office", "Office", home))
        assertEquals(1, WidgetConfigModel.initialServerIndex(list, "gone", "Office", home))
        // not pinned (saved before pinning) or a new widget: the active server
        assertEquals(1, WidgetConfigModel.initialServerIndex(list, null, null, office))
        // pinned server was removed: the active server, so the widget can be fixed
        assertEquals(0, WidgetConfigModel.initialServerIndex(list, "gone", "Gone", home))
        assertEquals(0, WidgetConfigModel.initialServerIndex(list, null, null, null))
        assertEquals(-1, WidgetConfigModel.initialServerIndex(emptyList(), null, null, home))
    }

    @Test
    fun storedPickAppliesWhenPinnedServerMatches() {
        val list = listOf(home, office)
        assertTrue(WidgetConfigModel.storedPickApplies(list, "id-office", "Office"))
        assertTrue(WidgetConfigModel.storedPickApplies(list, "gone", "Office"))
    }

    @Test
    fun storedPickDoesNotApplyWhenPinnedServerIsGone() {
        val list = listOf(home, office)
        // falls back to the active server: no preselect, no passcode
        assertEquals(0, WidgetConfigModel.initialServerIndex(list, "gone", "Gone", home))
        assertFalse(WidgetConfigModel.storedPickApplies(list, "gone", "Gone"))
    }

    @Test
    fun storedPickAppliesToLegacyUnpinnedRow() {
        val list = listOf(home, office)
        assertEquals(1, WidgetConfigModel.initialServerIndex(list, null, null, office))
        assertTrue(WidgetConfigModel.storedPickApplies(list, null, null))
        assertTrue(WidgetConfigModel.storedPickApplies(list, "", ""))
    }

    private fun row(idx: Int, scene: Boolean = false, serverId: String? = "id-home", custom: String? = "50"): nl.hnogames.domoticz.widgets.data.WidgetEntity {
        val e = nl.hnogames.domoticz.widgets.data.WidgetEntity()
        e.entityIdx = idx
        e.isScene = scene
        e.serverId = serverId
        e.serverName = "Home"
        e.customValue = custom
        return e
    }

    @Test
    fun customValueKeptOnlyForUnchangedEntity() {
        val same = WidgetConfigModel.select(item(7), home, null)
        assertEquals("50", WidgetConfigModel.keptCustomValue(row(7), same))
        assertNull(WidgetConfigModel.keptCustomValue(row(8), same))
        assertNull(WidgetConfigModel.keptCustomValue(row(7, scene = true), same))
        assertNull(WidgetConfigModel.keptCustomValue(row(7, serverId = "id-office"), same))
        assertNull(WidgetConfigModel.keptCustomValue(null, same))
    }

    @Test
    fun failedSaveStaysOpenCancelledAndReenablesSave() {
        val failed = WidgetConfigModel.saveOutcome(false)
        assertFalse(failed.finish)
        assertFalse(failed.resultOk)
        assertTrue(failed.showError)
        assertTrue(failed.enableSave)
        val ok = WidgetConfigModel.saveOutcome(true)
        assertTrue(ok.finish)
        assertTrue(ok.resultOk)
        assertFalse(ok.showError)
    }

    @Test
    fun aDeviceRowHasTheIconTheWidgetShows() {
        for (status in listOf("On", "Off")) {
            val d = DeviceFixtures.device(status = status)
            val item = ConfigItem.fromDevice(d)
            assertEquals(WidgetContent.iconRes(d), item.icon!!.forState(item.iconOn))
        }
    }

    @Test
    fun aSceneAndAGroupRowHaveTheIconTheWidgetShows() {
        for (type in listOf("Scene", "Group")) {
            val scene = DeviceFixtures.scene(type = type, status = "On")
            val item = ConfigItem.fromScene(scene)
            val shown = WidgetContent.iconRes(WidgetCache.sceneToDevice(scene))
            assertEquals(type, shown, item.icon!!.forState(item.iconOn))
        }
    }
}
