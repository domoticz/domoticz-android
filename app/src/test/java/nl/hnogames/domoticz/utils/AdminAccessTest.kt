package nl.hnogames.domoticz.utils

import nl.hnogames.domoticz.utils.AdminAccess.State
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AdminAccessTest {
    @Test
    fun aSecondRefreshSharesThePendingRightsCheck() {
        var loads = 0
        val asked = mutableListOf<AfterRights>()
        val page = RightsBeforeLoad({ _, _ -> }, { loads++ }) { asked.add(it) }
        page.refresh()
        page.refresh()
        assertEquals(1, asked.size)
        asked.single().start()
        assertEquals(1, loads)
        // answered: the next refresh asks again
        page.refresh()
        assertEquals(2, asked.size)
    }

    @Test
    fun theLoadStartsOnceAfterTheAnswerOrAfterTheTimeout() {
        var loads = 0
        val timeouts = mutableListOf<Runnable>()
        val answered = AfterRights({ task, _ -> timeouts.add(task) }) { loads++ }
        assertEquals(0, loads)
        answered.start()
        timeouts.single().run()
        assertEquals(1, loads)

        timeouts.clear()
        val silent = AfterRights({ task, _ -> timeouts.add(task) }) { loads++ }
        timeouts.single().run()
        silent.start()
        assertEquals(2, loads)
    }

    @Test
    fun withoutLoginEverythingIsAllowed() {
        assertTrue(AdminAccess.usesLogin("someone", "", unreadable = true))
        assertFalse(AdminAccess.usesLogin("", "", unreadable = true))
        assertFalse(AdminAccess.usesLogin("", ""))
        assertFalse(AdminAccess.usesLogin("someone", null))
        assertEquals(State.FULL, AdminAccess.decide(false, null, null))
        assertEquals(State.FULL, AdminAccess.decide(false, null, 0))
    }

    @Test
    fun administratorsKeepFullUse() {
        assertEquals(State.FULL, AdminAccess.decide(true, 2, null))
        assertEquals(State.FULL, AdminAccess.decide(true, null, 2))
        // the answer of the server wins over an old configuration
        assertEquals(State.FULL, AdminAccess.decide(true, 2, 0))
    }

    @Test
    fun knownOtherUsersAreReadOnly() {
        assertEquals(State.READ_ONLY, AdminAccess.decide(true, 0, null))
        assertEquals(State.READ_ONLY, AdminAccess.decide(true, 1, 2))
        assertEquals(State.READ_ONLY, AdminAccess.decide(true, null, 1))
    }

    @Test
    fun nothingKnownWithLoginIsUnknown() {
        assertEquals(State.UNKNOWN, AdminAccess.decide(true, null, null))
    }

    @Test
    fun replyWithoutRightsIsNotViewer() {
        assertNull(AdminAccess.rightsIn(null))
        assertNull(AdminAccess.rightsIn(JSONObject("""{"status":"OK"}""")))
        assertEquals(0, AdminAccess.rightsIn(JSONObject("""{"status":"OK","rights":0}""")))
    }

    @Test
    fun onlyAnOkReplyIsSuccess() {
        assertFalse(AdminAccess.commandFailed("""{"status":"OK"}"""))
        assertTrue(AdminAccess.commandFailed("""{"status":"ERR"}"""))
        assertTrue(AdminAccess.commandFailed("<html>"))
        assertTrue(AdminAccess.commandFailed(null))
    }
}
