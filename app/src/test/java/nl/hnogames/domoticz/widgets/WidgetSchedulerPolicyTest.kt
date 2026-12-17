package nl.hnogames.domoticz.widgets

import androidx.work.ExistingWorkPolicy
import org.junit.Assert.assertEquals
import org.junit.Test

class WidgetSchedulerPolicyTest {
    @Test fun forcedReplaces() = assertEquals(ExistingWorkPolicy.REPLACE, WidgetScheduler.policyFor(true))

    @Test fun nonForcedKeeps() = assertEquals(ExistingWorkPolicy.KEEP, WidgetScheduler.policyFor(false))
}
