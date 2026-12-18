package nl.hnogames.domoticz.ui.device.detail

import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.ui.device.DeviceControl
import nl.hnogames.domoticz.ui.device.DeviceFamily
import nl.hnogames.domoticz.ui.device.DeviceUiModel
import nl.hnogames.domoticz.ui.device.SparkKey
import nl.hnogames.domoticz.ui.device.UiText
import nl.hnogames.domoticz.ui.device.detail.DetailFixtures as F
import nl.hnogames.domoticz.ui.device.detail.DetailSection.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DetailSectionsTest {
    private fun of(model: DeviceUiModel) = DetailSections.of(model)

    @Test
    fun toggleShowsSwitchValuesAndLog() {
        val l = of(F.toggle())
        assertEquals(listOf(HEADER, CONTROLS, VALUES, LOG), l.sections)
        assertTrue(l.controls.single() is DeviceControl.Switch)
    }

    @Test
    fun dimmerShowsSwitchAndLevelSlider() {
        val l = of(F.dimmer())
        assertTrue(CONTROLS in l && LEVEL_SLIDER in l)
        assertTrue(l.controls.single() is DeviceControl.Switch)
    }

    @Test
    fun colourLightShowsSwatchAndSlider() {
        val l = of(F.colour())
        assertEquals(listOf(HEADER, CONTROLS, LEVEL_SLIDER, COLOR), l.sections.filter { it in setOf(HEADER, CONTROLS, LEVEL_SLIDER, COLOR) })
        assertTrue(l.controls.single() is DeviceControl.Switch)
        assertTrue(l.color is DeviceControl.ColorSwatch)
    }

    @Test
    fun dimmerAndToggleHaveNoColourSection() {
        assertFalse(COLOR in of(F.dimmer()))
        assertFalse(COLOR in of(F.toggle()))
        assertNull(of(F.dimmer()).color)
    }

    @Test
    fun percentBlindShowsBlindsAndSlider() {
        val l = of(F.blindsPercent())
        assertTrue(LEVEL_SLIDER in l)
        assertTrue(l.controls.single() is DeviceControl.Blinds)
    }

    @Test
    fun plainBlindHasNoSlider() {
        val l = of(F.blinds())
        assertFalse(LEVEL_SLIDER in l)
        assertTrue(l.controls.single() is DeviceControl.Blinds)
    }

    @Test
    fun selectorShowsItsSelector() {
        val l = of(F.selector())
        assertTrue(l.controls.single() is DeviceControl.Selector)
        assertFalse(LEVEL_SLIDER in l)
    }

    @Test
    fun thermostatShowsSetpointModeAndGraph() {
        val l = of(F.thermostat(modes = true))
        assertEquals(listOf(HEADER, SETPOINT, MODE, VALUES, GRAPH), l.sections)
        assertTrue(l.setpointEditable)
        assertEquals(SparkKey(12, "temp"), l.graph)
        assertEquals(listOf("Off", "Heat"), l.modes!!.modes)
        assertTrue(l.controls.isEmpty())
    }

    @Test
    fun thermostatWithoutModesHasNoModeSection() {
        val l = of(F.thermostat())
        assertFalse(MODE in l)
        assertNull(l.modes)
        assertTrue(SETPOINT in l)
    }

    @Test
    fun evohomeZoneShowsFollowScheduleOnlyWhenNotAuto() {
        assertTrue(FOLLOW_SCHEDULE in of(F.evohomeZone(status = "TemporaryOverride")))
        assertTrue(FOLLOW_SCHEDULE in of(F.evohomeZone(status = "PermanentOverride")))
        assertFalse(FOLLOW_SCHEDULE in of(F.evohomeZone(status = "Auto")))
        assertFalse(FOLLOW_SCHEDULE in of(F.thermostat(modes = true)))
    }

    @Test
    fun thermostatModeShowsOnlyModes() {
        val l = of(F.thermostatMode())
        assertEquals(listOf(HEADER, MODE, VALUES, LOG), l.sections)
    }

    @Test
    fun securityAndEvohomeControllerShowTheirControl() {
        assertTrue(of(F.security()).controls.single() is DeviceControl.SecurityArm)
        assertTrue(of(F.evohomeController()).controls.single() is DeviceControl.EvohomeMode)
    }

    @Test
    fun sensorShowsGraphOnlyWithASparkKey() {
        assertTrue(GRAPH in of(F.sensor(spark = true)))
        assertFalse(GRAPH in of(F.sensor(spark = false)))
        assertNull(of(F.sensor(spark = false)).graph)
        // a sensor keeps its log without a graph; with a graph the graph shows the history
        assertTrue(LOG in of(F.sensor(spark = false)))
        assertFalse(LOG in of(F.sensor(spark = true)))
    }

    @Test
    fun textAndBinarySensorHaveNoGraph() {
        for (model in listOf(F.textSensor(), F.binarySensor())) {
            assertFalse("${model.family}", GRAPH in of(model))
            // even a stray spark key does not make a graph
            assertFalse("${model.family}", GRAPH in of(model.copy(spark = SparkKey(1, "temp"))))
        }
    }

    @Test
    fun sceneShowsActivateLogTimers() {
        val l = of(F.scene(timers = true))
        assertEquals(listOf(HEADER, CONTROLS, VALUES, LOG, TIMERS), l.sections)
        assertTrue(l.controls.single() == DeviceControl.Activate)
    }

    @Test
    fun groupShowsOnOff() {
        val l = of(F.group())
        assertTrue(l.controls.single() == DeviceControl.OnOff)
        assertFalse(LEVEL_SLIDER in l)
    }

    @Test
    fun timersNotificationsCameraOnlyWhenPresent() {
        val base = F.toggle().copy(hasTimers = false, hasNotifications = false, cameraIdx = null)
        val none = of(base)
        assertFalse(TIMERS in none || NOTIFICATIONS in none || CAMERA in none)
        assertEquals(listOf(HEADER, CONTROLS, VALUES, CAMERA, LOG, TIMERS, NOTIFICATIONS), of(base.copy(hasTimers = true, hasNotifications = true, cameraIdx = 4)).sections)
        assertTrue(TIMERS in of(base.copy(hasTimers = true)))
        assertTrue(NOTIFICATIONS in of(base.copy(hasNotifications = true)))
        assertTrue(CAMERA in of(base.copy(cameraIdx = 4)))
    }

    @Test
    fun sensorWithSecondaryValuesHasValuesBeforeTheGraph() {
        val model = F.sensor().copy(secondary = listOf(UiText.Labeled(UiText.Res(R.string.humidity), UiText.Raw("Dry"))))
        val sections = of(model).sections
        assertTrue(VALUES in sections)
        assertTrue(sections.indexOf(VALUES) < sections.indexOf(GRAPH))
        assertTrue(sections.indexOf(VALUES) > sections.indexOf(HEADER))
    }

    @Test
    fun plainSwitchAlwaysHasValuesForTheIdx() {
        val toggle = F.toggle()
        assertTrue(VALUES in of(toggle))
        assertTrue(VALUES in of(toggle.copy(meta = toggle.meta.copy(lastUpdateMillis = 1_000L))))
        assertTrue(VALUES in of(toggle.copy(meta = toggle.meta.copy(battery = 80))))
        assertTrue(VALUES in of(toggle.copy(meta = toggle.meta.copy(signal = 7))))
    }

    @Test
    fun sceneAndGroupShowValuesForTheirLastUpdate() {
        assertTrue(VALUES in of(F.scene()))
        assertTrue(VALUES in of(F.group()))
        val scene = F.scene()
        assertTrue(VALUES in of(scene.copy(meta = scene.meta.copy(lastUpdateMillis = null))))
    }

    @Test
    fun valuesComeAfterTheControlsAndBeforeTheGraph() {
        val model = F.thermostat(modes = true).copy(meta = F.thermostat().meta.copy(lastUpdateMillis = 5L))
        assertEquals(listOf(HEADER, SETPOINT, MODE, VALUES, GRAPH), of(model).sections)
    }

    @Test
    fun sectionsAreInFixedOrder() {
        val order = DetailSection.entries
        for (model in F.all().map { it.copy(hasTimers = true, hasNotifications = true, cameraIdx = 2) }) {
            val sections = of(model).sections
            assertEquals("${model.family}", sections.sortedBy { order.indexOf(it) }, sections)
            assertEquals("${model.family}", sections.distinct(), sections)
        }
        assertEquals(
            listOf(HEADER, CONTROLS, LEVEL_SLIDER, COLOR, SETPOINT, MODE, FOLLOW_SCHEDULE, RANGE, VALUES, GRAPH, CAMERA, LOG, TIMERS, NOTIFICATIONS),
            order
        )
    }

    @Test
    fun graphWithoutRangesKeepsTheLogRow() {
        val model = F.sensor(spark = true)
        assertFalse(LOG in of(model))
        assertTrue(LOG in of(model.copy(spark = SparkKey(1, "unknown"))))
    }

    @Test
    fun everyFamilyHasHeaderAndValuesAndLogOnlyWithoutGraph() {
        val models = F.all()
        assertEquals(DeviceFamily.entries.toSet() - DeviceFamily.UNKNOWN, models.map { it.family }.toSet())
        for (model in models + F.toggle().copy(family = DeviceFamily.UNKNOWN, controls = emptyList())) {
            val sections = of(model).sections
            assertEquals("${model.family}", HEADER, sections.first())
            assertTrue("${model.family}", VALUES in sections)
            // the fixtures of the sensor and thermostat families carry a graph with ranges, so they show no log row; all others do
            val graphFamily = model.family == DeviceFamily.SENSOR || model.family == DeviceFamily.THERMOSTAT
            assertEquals("${model.family}", !graphFamily, LOG in sections)
        }
    }

    @Test
    fun noModelControlIsDropped() {
        for (model in F.all()) {
            val l = of(model)
            val shown = l.controls + listOfNotNull(l.setpoint, l.modes, l.color)
            assertEquals("${model.family}", model.controls.toSet(), shown.toSet())
        }
    }

    @Test
    fun protectedEvohomeSetpointIsReadOnly() {
        val zone = of(F.evohomeZone(protected = true))
        assertTrue(SETPOINT in zone)
        assertFalse(zone.setpointEditable)
        assertFalse(FOLLOW_SCHEDULE in zone)
        // a protected plain thermostat is editable: the password is asked per send
        assertTrue(of(F.thermostat(protected = true)).setpointEditable)
        assertTrue(of(F.evohomeZone()).setpointEditable)
    }

    @Test
    fun rangeSectionIsForASensorOrThermostatWithRanges() {
        val sensor = F.rangeSensor()
        assertTrue(RANGE in of(sensor))
        assertFalse(RANGE in of(F.sensor()))
        assertFalse(RANGE in of(F.dimmer()))
        // only the families with a graph carry the section, whatever a model holds
        assertFalse(RANGE in of(F.dimmer().copy(rangeBar = sensor.rangeBar)))
        val sections = of(sensor).sections
        assertTrue(sections.indexOf(RANGE) < sections.indexOf(VALUES))
        assertTrue(sections.indexOf(RANGE) > sections.indexOf(HEADER))
        assertTrue(RANGE in of(sensor.copy(spark = null)))
    }

    @Test
    fun rangeEditingFollowsTheRights() {
        val bar = F.rangeSensor()
        val bare = F.sensor().copy(rangeFormat = bar.rangeFormat)
        assertTrue(bar.rangeFormat != null && bare.rangeFormat != null)
        // an editable device without a bar shows the section for admins and unknown rights only
        assertTrue(RANGE in DetailSections.of(bare))
        assertTrue(DetailSections.of(bare).rangeEditable)
        assertTrue(RANGE in DetailSections.of(bare, 2))
        assertFalse(RANGE in DetailSections.of(bare, 1))
        assertFalse(RANGE in DetailSections.of(bare, 0))
        // a non-admin sees the bar but cannot edit
        val viewer = DetailSections.of(bar, 1)
        assertTrue(RANGE in viewer)
        assertFalse(viewer.rangeEditable)
        assertTrue(DetailSections.of(bar, 2).rangeEditable)
        assertTrue(DetailSections.of(F.thermostat().copy(rangeFormat = bar.rangeFormat)).rangeEditable)
    }

    @Test
    fun aLampOrAnotherFamilyNeverEditsRanges() {
        for (model in listOf(F.colour(), F.dimmer(), F.toggle(), F.textSensor(), F.scene(), F.group())) {
            val l = DetailSections.of(model)
            assertFalse(l.rangeEditable)
            assertFalse(RANGE in l)
        }
        val lamp = F.colour().copy(rangeFormat = nl.hnogames.domoticz.ui.device.range.RangeFormat.Flat)
        assertFalse(DetailSections.of(lamp).rangeEditable)
    }
}
