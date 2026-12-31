package nl.hnogames.domoticz.utils

import nl.hnogames.domoticz.containers.NotificationInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Date

class ClearedNotificationsTest {
    private fun cleared(at: Long, received: Set<String>?) = SharedPrefUtil.ClearedNotifications(
        listOf(NotificationInfo(0, "title", "t$at", 0, Date(at))), received,
    )

    @Test
    fun aSecondClearKeepsWhatTheFirstOneStillOffers() {
        val both = cleared(2_000, setOf("b")).with(cleared(1_000, setOf("a")))
        assertEquals(listOf("t1000", "t2000"), both.log.map { it.text })
        assertEquals(setOf("a", "b"), both.received)
        assertNull(cleared(2_000, null).with(cleared(1_000, null)).received)
    }
}
