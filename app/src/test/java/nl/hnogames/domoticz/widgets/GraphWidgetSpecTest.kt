package nl.hnogames.domoticz.widgets

import nl.hnogames.domoticz.ui.device.detail.GraphRange
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GraphWidgetSpecTest {
    @Test fun roundTrip() {
        val spec = GraphWidgetSpec.of("counter", GraphRange.WEEK)!!
        assertEquals(spec, GraphWidgetSpec.parse(spec.toJson()))
    }

    @Test fun parsesCustomValue() =
        assertEquals(GraphWidgetSpec("temp", GraphRange.MONTH), GraphWidgetSpec.parse("""{"sensor":"temp","range":"month"}"""))

    @Test fun unknownRangeIsDay() =
        assertEquals(GraphRange.DAY, GraphWidgetSpec.parse("""{"sensor":"temp","range":"decade"}""")!!.range)

    @Test fun missingRangeIsDay() =
        assertEquals(GraphRange.DAY, GraphWidgetSpec.parse("""{"sensor":"temp"}""")!!.range)

    @Test fun yearIsNotAWidgetRange() =
        assertEquals(GraphRange.DAY, GraphWidgetSpec.parse("""{"sensor":"temp","range":"year"}""")!!.range)

    @Test fun rangeTheSensorDoesNotHaveIsDay() =
        assertEquals(GraphRange.DAY, GraphWidgetSpec.parse("""{"sensor":"temp","range":"week"}""")!!.range)

    @Test fun blankSensorIsInvalid() {
        assertNull(GraphWidgetSpec.parse("""{"sensor":"  ","range":"day"}"""))
        assertNull(GraphWidgetSpec.parse("""{"range":"day"}"""))
        assertNull(GraphWidgetSpec.parse("""{"sensor":null,"range":"day"}"""))
    }

    @Test fun unknownSensorIsInvalid() = assertNull(GraphWidgetSpec.parse("""{"sensor":"plasma","range":"day"}"""))

    @Test fun garbageIsInvalid() {
        assertNull(GraphWidgetSpec.parse(null))
        assertNull(GraphWidgetSpec.parse(""))
        assertNull(GraphWidgetSpec.parse("not json"))
        assertNull(GraphWidgetSpec.parse("[1,2]"))
    }

    @Test fun widgetRangesAreDayWeekMonthAtMost() {
        assertEquals(listOf(GraphRange.DAY, GraphRange.WEEK, GraphRange.MONTH), GraphWidgetSpec.rangesFor("counter"))
        assertEquals(listOf(GraphRange.DAY, GraphRange.MONTH), GraphWidgetSpec.rangesFor("temp"))
        assertEquals(emptyList<GraphRange>(), GraphWidgetSpec.rangesFor("plasma"))
        assertEquals(emptyList<GraphRange>(), GraphWidgetSpec.rangesFor(null))
    }
}
