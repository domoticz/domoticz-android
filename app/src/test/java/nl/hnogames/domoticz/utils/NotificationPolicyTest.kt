package nl.hnogames.domoticz.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationPolicyTest {
    @Test
    fun theAlarmAndAPlainNotificationComeBeforeTheDeviceIsAsked() {
        val done = mutableListOf<String>()
        var answer: Runnable? = null
        NotificationPolicy.present(true, { done.add("sound") }, { done.add("plain") }) {
            done.add("asked")
            answer = Runnable { done.add("replaced") }
        }
        assertEquals(listOf("sound", "plain", "asked"), done)
        answer!!.run()
        assertEquals(listOf("sound", "plain", "asked", "replaced"), done)
    }

    @Test
    fun aFailingAlarmStillShowsTheNotification() {
        val done = mutableListOf<String>()
        val failed = NotificationPolicy.present(false, { throw IllegalStateException() }, { done.add("plain") }) {
            done.add("device")
        }
        assertEquals("IllegalStateException", failed)
        assertEquals(listOf("plain"), done)
    }

    private fun show(muted: List<String>?, title: String = "Door", text: String = "Door opened", enabled: Boolean = true) =
        NotificationPolicy.shouldShow(enabled, muted, title, text, APP)

    @Test
    fun shownWhenNothingWasEverMuted() = assertTrue(show(null))

    @Test
    fun shownWhenTheMuteListIsEmpty() = assertTrue(show(emptyList()))

    @Test
    fun hiddenWhenNotificationsAreOff() {
        assertFalse(show(null, enabled = false))
        assertFalse(show(emptyList(), enabled = false))
    }

    @Test
    fun mutedByText() = assertFalse(show(listOf("Door opened")))

    @Test
    fun mutedByTitle() = assertFalse(show(listOf("Door")))

    @Test
    fun appNameTitleIsMutedByItsTextOnly() {
        assertFalse(show(listOf("Door opened"), title = APP))
        assertTrue(show(listOf(APP), title = APP))
    }

    @Test
    fun anotherMuteDoesNotHideIt() = assertTrue(show(listOf("Window")))

    @Test
    fun eachTextHasItsOwnTapTargetUnlessOnlyTheLatestIsKept() {
        val first = NotificationPolicy.notificationId(false, "Door opened", 12345)
        val second = NotificationPolicy.notificationId(false, "Window opened", 12345)
        assertTrue(first != second)
        assertTrue(NotificationPolicy.notificationId(true, "Door opened", 12345) == 12345)
    }

    @Test
    fun negativePrioritiesAreRead() {
        assertTrue(NotificationPolicy.priority("-2") == -2)
        assertTrue(NotificationPolicy.priority("-1") == -1)
        assertTrue(NotificationPolicy.priority("2") == 2)
        assertTrue(NotificationPolicy.priority(null) == 0)
        assertTrue(NotificationPolicy.priority("high") == 0)
    }

    @Test
    fun aLowPriorityNeverLowersTheChannels() {
        assertTrue(NotificationPolicy.channelPriority(-2) == 0)
        assertTrue(NotificationPolicy.channelPriority(1) == 1)
        assertTrue(NotificationPolicy.isSilent(-1))
        assertTrue(!NotificationPolicy.isSilent(0))
    }

    @Test fun aDeviceAnswerReplacesOnlyANotificationThatIsStillShown() {
        assertTrue(NotificationPolicy.mayReplace(intArrayOf(3, 7), 7, true))
        assertFalse(NotificationPolicy.mayReplace(intArrayOf(3), 7, true))
        assertFalse(NotificationPolicy.mayReplace(IntArray(0), 7, true))
        assertFalse(NotificationPolicy.mayReplace(null, 7, true))
        assertFalse(NotificationPolicy.mayReplace(intArrayOf(7), 7, false))
    }

    @Test fun anOldDeviceAnswerDoesNotReplaceANewerNotification() {
        val tickets = NotificationTickets()
        val posted = ArrayList<String>()
        val first = tickets.take(7)
        tickets.post(7, first) { posted.add("first") }
        val other = tickets.take(8)
        val second = tickets.take(7)
        tickets.post(7, second) { posted.add("second") }
        tickets.post(7, first) { posted.add("first late") }
        tickets.replace(7, first, intArrayOf(7)) { posted.add("first answer") }
        tickets.replace(7, second, intArrayOf(7)) { posted.add("second answer") }
        tickets.replace(8, other, intArrayOf(8)) { posted.add("other answer") }
        assertEquals(listOf("first", "second", "second answer", "other answer"), posted)
    }

    @Test fun bothWaysOfShowingOneNotificationShareItsTicket() {
        val tickets = NotificationTickets()
        val posted = ArrayList<String>()
        var late: NotificationTickets.Replacer? = null
        tickets.present(7, true, {}, { it.post { posted.add("plain") } }) { late = it }
        late!!.replace(intArrayOf(7)) { posted.add("device") }
        tickets.present(7, false, {}, { it.post { posted.add("newer") } }) { error("no device asked for") }
        late!!.replace(intArrayOf(7)) { posted.add("old answer") }
        assertEquals(listOf("plain", "device", "newer"), posted)
    }

    private companion object {
        const val APP = "Domoticz"
    }
}
