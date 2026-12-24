package nl.hnogames.domoticz.utils

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationPolicyTest {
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

    private companion object {
        const val APP = "Domoticz"
    }
}
