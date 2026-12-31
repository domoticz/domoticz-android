package nl.hnogames.domoticz.ui.message

import nl.hnogames.domoticz.ui.message.MessageRules.Place
import nl.hnogames.domoticz.ui.message.MessageRules.Replace
import org.junit.Assert.assertEquals
import org.junit.Test

class MessageRulesTest {
    private fun message(
        text: String = "a", kind: MessageKind = MessageKind.INFO, action: Boolean = false, sticky: Boolean = false,
        long: Boolean = false, key: String? = null,
    ) = AppMessage(
        text, kind, long, if (action) "Undo" else null, if (action) Runnable {} else null, key, sticky,
    )

    private fun place(
        locked: Boolean = false, resumed: Boolean = true, sheet: Boolean = false, anchored: Boolean = false,
        hasAction: Boolean = false, focused: Boolean = true, fixed: Boolean = false,
    ) = MessageRules.place(locked, resumed, sheet, anchored, hasAction, focused, fixed)

    @Test
    fun nothingShowsOverTheAppLock() {
        assertEquals(Place.NOWHERE, place(locked = true))
        assertEquals(Place.NOWHERE, place(locked = true, resumed = false))
        assertEquals(Place.NOWHERE, place(locked = true, sheet = true, hasAction = true))
    }

    @Test
    fun aTextWithoutNamesIsAToastWhileTheLockedAppIsAway() {
        assertEquals(Place.TOAST, place(locked = true, resumed = false, fixed = true))
        assertEquals(Place.NOWHERE, place(locked = true, fixed = true))
        assertEquals(Place.NOWHERE, place(locked = true, resumed = false))
    }

    @Test
    fun behindTheAppLockOnlyATextWithoutNamesIsTold() {
        assertEquals("nameless", MessageRules.text(true, false, "Kitchen", "nameless"))
        assertEquals("fixed", MessageRules.text(true, true, "fixed", "nameless"))
        assertEquals("Kitchen", MessageRules.text(false, false, "Kitchen", "nameless"))
    }

    @Test
    fun theBarGoesToWhatIsOnTop() {
        assertEquals(Place.SCREEN, place())
        assertEquals(Place.TOAST, place(resumed = false, hasAction = true))
        assertEquals(Place.SHEET, place(sheet = true, focused = false))
        // a dialog may cover the screen
        assertEquals(Place.TOAST, place(focused = false))
        assertEquals(Place.SCREEN, place(focused = false, anchored = true))
        assertEquals(Place.SCREEN, place(focused = false, hasAction = true))
    }

    @Test
    fun howLongItStays() {
        assertEquals(MessageRules.SHORT, MessageRules.duration(message()))
        assertEquals(MessageRules.LONG, MessageRules.duration(message(long = true)))
        assertEquals(MessageRules.WITH_ACTION, MessageRules.duration(message(action = true)))
        assertEquals(MessageRules.STICKY, MessageRules.duration(message(action = true, sticky = true)))
    }

    @Test
    fun theSameMessageIsNotToldAgain() {
        assertEquals(Replace.KEEP, MessageRules.replace(message(), message(), false))
        assertEquals(Replace.SHOW, MessageRules.replace(message("b"), message(), false))
        assertEquals(Replace.SHOW, MessageRules.replace(message(key = "k"), message(), false))
        // a new action is not the old one
        assertEquals(Replace.SHOW, MessageRules.replace(message(action = true), message(action = true), true))
    }

    @Test
    fun newsDoesNotTakeThePlaceOfAnOffer() {
        val held = listOf(
            message(action = true), message(sticky = true), message(kind = MessageKind.UNDO),
        )
        held.forEach {
            assertEquals(Replace.TOAST, MessageRules.replace(message("b"), it, false))
            assertEquals(Replace.TOAST, MessageRules.replace(message("b", MessageKind.SUCCESS), it, false))
            assertEquals(Replace.SHOW, MessageRules.replace(message("b", MessageKind.ERROR), it, false))
            assertEquals(Replace.SHOW, MessageRules.replace(message("b", action = true), it, false))
        }
        // a bar with a button which was not made here
        assertEquals(Replace.TOAST, MessageRules.replace(message(), null, true))
        assertEquals(Replace.SHOW, MessageRules.replace(message(), null, false))
    }

    @Test
    fun whenTheAppLockHoldsMessagesBack() {
        fun locked(exempt: Boolean = false, lock: Boolean = false, seen: Boolean = true, app: Boolean = true) =
            MessageRules.locked(exempt, lock, seen, app)
        assertEquals(true, locked())
        assertEquals(false, locked(app = false))
        // widgets, tiles and NFC tags in a process which showed no screen
        assertEquals(false, locked(seen = false))
        assertEquals(true, locked(lock = true, seen = false, app = false))
        assertEquals(false, locked(exempt = true, lock = true))
    }

    /** Speech says no more than the bar: no address, and no words of the server over the app lock. */
    @Test
    fun whatIsSaidAloudIsWhatABarWouldShow() {
        val told = "Domoticz: see http://192.168.1.10:8080"
        assertEquals("general", MessageRules.spoken(false, told, emptyList(), "general"))
        assertEquals("general", MessageRules.spoken(false, "Domoticz: ask myhost.lan", listOf("myhost.lan"), "general"))
        assertEquals("Domoticz: busy", MessageRules.spoken(false, "Domoticz: busy", emptyList(), "general"))
        assertEquals("general", MessageRules.spoken(true, "Domoticz: Kitchen is busy", emptyList(), "general"))
    }
}
