package nl.hnogames.domoticz.widgets

import nl.hnogames.domoticz.widgets.GraphWidgetTap.Target
import org.junit.Assert.assertEquals
import org.junit.Test

class GraphWidgetTapTest {
    @Test fun activeServerWithoutLockOpensTheGraph() = assertEquals(Target.GRAPH, GraphWidgetTap.target(false, true))
    @Test fun lockNeverOpensTheGraph() = assertEquals(Target.MAIN, GraphWidgetTap.target(true, true))
    @Test fun otherServerOpensTheApp() = assertEquals(Target.MAIN, GraphWidgetTap.target(false, false))
    @Test fun lockAndOtherServerOpenTheApp() = assertEquals(Target.MAIN, GraphWidgetTap.target(true, false))
}
