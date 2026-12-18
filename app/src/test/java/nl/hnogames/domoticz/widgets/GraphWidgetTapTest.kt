package nl.hnogames.domoticz.widgets

import nl.hnogames.domoticz.ui.device.detail.GraphRange
import nl.hnogames.domoticz.widgets.GraphWidgetTap.Target
import org.junit.Assert.assertEquals
import org.junit.Test

class GraphWidgetTapTest {
    @Test fun activeServerWithoutLockOpensTheGraph() = assertEquals(Target.GRAPH, GraphWidgetTap.target(false, true))
    @Test fun lockNeverOpensTheGraph() = assertEquals(Target.MAIN, GraphWidgetTap.target(true, true))
    @Test fun otherServerOpensTheApp() = assertEquals(Target.MAIN, GraphWidgetTap.target(false, false))
    @Test fun lockAndOtherServerOpenTheApp() = assertEquals(Target.MAIN, GraphWidgetTap.target(true, false))

    @Test fun soundExtrasFollowTheLockAndServerRule() {
        assertEquals(Target.GRAPH, GraphWidgetTap.decide(false, true, 7, "temp", "day"))
        assertEquals(Target.MAIN, GraphWidgetTap.decide(true, true, 7, "temp", "day"))
        assertEquals(Target.MAIN, GraphWidgetTap.decide(false, false, 7, "temp", "day"))
    }

    @Test fun missingOrInvalidExtrasOpenTheApp() {
        assertEquals(Target.MAIN, GraphWidgetTap.decide(false, true, 0, "temp", "day"))
        assertEquals(Target.MAIN, GraphWidgetTap.decide(false, true, -3, "temp", "day"))
        assertEquals(Target.MAIN, GraphWidgetTap.decide(false, true, 7, null, "day"))
        assertEquals(Target.MAIN, GraphWidgetTap.decide(false, true, 7, "bogus", "day"))
        assertEquals(Target.MAIN, GraphWidgetTap.decide(false, true, 7, "temp", null))
        assertEquals(Target.MAIN, GraphWidgetTap.decide(false, true, 7, "temp", "decade"))
    }

    @Test fun rangeParamsParse() {
        assertEquals(GraphRange.WEEK, GraphWidgetTap.rangeOf("week"))
        assertEquals(null, GraphWidgetTap.rangeOf("Week"))
    }
}
