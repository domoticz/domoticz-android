package nl.hnogames.domoticz.ui.signin

import org.junit.Assert.assertEquals
import org.junit.Test

class SignInDeskTest {
    private val desk = SignInDesk()
    private var notices = 0
    private val once = { notices++ == 0 }

    private fun needed(server: String = "a", background: Boolean = false, onScreen: Boolean = true) =
        desk.needed(server, background, onScreen, once)

    @Test fun parallelRequestsGiveOnePrompt() {
        assertEquals(SignInAction.PROMPT, needed())
        assertEquals(SignInAction.NOTHING, needed())
        assertEquals(SignInAction.NOTHING, needed("b"))
    }

    @Test fun backgroundNeverPromptsAndNotifiesOnce() {
        assertEquals(SignInAction.NOTIFY, needed(background = true))
        assertEquals(SignInAction.NOTHING, needed(background = true))
        assertEquals(SignInAction.NOTHING, needed(onScreen = false))
        assertEquals(null, desk.prompting)
    }

    @Test fun nothingWhileTheAppIsLockedAndAPromptAfterTheUnlock() {
        assertEquals(SignInAction.NOTHING, desk.needed("a", false, true, once, locked = true))
        assertEquals(SignInAction.NOTHING, desk.needed("a", true, true, once, locked = true))
        assertEquals(0, notices)
        assertEquals(SignInAction.PROMPT, needed())
    }

    @Test fun aSettledServerFreesItsPromptOnly() {
        needed()
        desk.settled("b")
        assertEquals("a", desk.prompting)
        desk.settled("a")
        assertEquals(null, desk.prompting)
    }

    @Test fun aCancelledPromptStaysAwayUntilAskedFor() {
        needed()
        desk.cancelled("a")
        assertEquals(SignInAction.NOTHING, needed())
        desk.asked()
        assertEquals(SignInAction.PROMPT, needed())
        desk.signedIn("a")
        assertEquals(SignInAction.PROMPT, needed("b"))
    }

    @Test
    fun anUnreadablePasswordIsToldOnceOnScreenAndOnceByNotification() {
        val desk = SignInDesk()
        assertEquals(SignInAction.NOTHING, desk.unreadable(onScreen = false, inForeground = true, locked = false))
        assertEquals(SignInAction.NOTHING, desk.unreadable(onScreen = true, inForeground = true, locked = true))
        assertEquals(SignInAction.NOTIFY, desk.unreadable(onScreen = false, inForeground = false, locked = false))
        assertEquals(SignInAction.NOTHING, desk.unreadable(onScreen = false, inForeground = false, locked = false))
        assertEquals(SignInAction.PROMPT, desk.unreadable(onScreen = true, inForeground = true, locked = false))
        assertEquals(SignInAction.NOTHING, desk.unreadable(onScreen = true, inForeground = true, locked = false))
    }

    @Test
    fun whoEntersThePasswordIsNotToldAgain() {
        val desk = SignInDesk()
        desk.enteringPassword()
        assertEquals(SignInAction.NOTHING, desk.unreadable(onScreen = true, inForeground = true, locked = false))
    }
}
