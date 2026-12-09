package nl.hnogames.domoticz.ui.device.card

import nl.hnogames.domoticz.ads.AdSlot
import nl.hnogames.domoticz.ui.device.DeviceFamily
import nl.hnogames.domoticz.ui.device.DeviceFixtures.mapper
import nl.hnogames.domoticz.ui.device.DeviceFixtures.scene
import nl.hnogames.domoticz.ui.device.DeviceKey
import nl.hnogames.domoticz.ui.device.KeySource
import nl.hnogames.domoticzapi.Containers.SceneInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SceneModelsTest {
    @Test
    fun theAdIsSkippedAndEverythingElseIsMappedWithSceneKeys() {
        val ad = SceneInfo().apply {
            idx = AdSlot.ADS_IDX
            name = "Ads"
            type = "advertisement"
        }
        val list = listOf(scene(idx = 3), ad, scene(type = "Group", status = "On", idx = 4))
        val models = SceneModels.build(list, mapper())
        assertEquals(setOf(3, 4), models.keys)
        assertFalse(models.containsKey(AdSlot.ADS_IDX))
        assertEquals(DeviceKey(KeySource.SCENE, 3), models[3]!!.key)
        assertEquals(DeviceKey(KeySource.SCENE, 4), models[4]!!.key)
        assertEquals(DeviceFamily.SCENE, models[3]!!.family)
        assertEquals(DeviceFamily.GROUP, models[4]!!.family)
    }

    @Test
    fun emptyListGivesNoModels() {
        assertTrue(SceneModels.build(emptyList(), mapper()).isEmpty())
    }
}
