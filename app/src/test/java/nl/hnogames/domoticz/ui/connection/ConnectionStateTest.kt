package nl.hnogames.domoticz.ui.connection

import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.ui.connection.ConnectionState.Phase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ConnectionStateTest {

    private val start = ConnectionState()
    private val unreachable = start.noAnswer().noAnswer()

    @Test
    fun twoFailuresWithoutAnAnswerBetweenThem() {
        assertEquals(Phase.OK, start.noAnswer().phase)
        assertEquals(Phase.OK, start.noAnswer().answered(1).noAnswer().phase)
        assertEquals(Phase.UNREACHABLE, unreachable.phase)
    }

    @Test
    fun anAnswerEndsEveryTroubleAndKeepsItsTime() {
        listOf(unreachable, start.network(false), unreachable.retry()).forEach {
            val after = it.answered(42)
            assertEquals(Phase.OK, after.phase)
            assertEquals(42L, after.lastAnswer)
        }
        assertEquals(7L, start.answered(7).noAnswer().noAnswer().lastAnswer)
    }

    @Test
    fun noNetworkShowsAtOnceAndFailuresDoNotChangeIt() {
        val lost = start.network(false)
        assertEquals(Phase.NO_NETWORK, lost.phase)
        assertEquals(Phase.NO_NETWORK, lost.noAnswer().noAnswer().phase)
    }

    @Test
    fun aReturningNetworkTriesAgainOnlyAfterTrouble() {
        assertEquals(Phase.OK, start.network(true).phase)
        assertEquals(Phase.RECONNECTING, start.network(false).network(true).phase)
        assertEquals(Phase.RECONNECTING, unreachable.network(true).phase)
    }

    @Test
    fun aNewTryEndsWithOneFailureOrByItself() {
        assertEquals(Phase.UNREACHABLE, unreachable.retry().noAnswer().phase)
        assertEquals(Phase.UNREACHABLE, unreachable.retry().gaveUp().phase)
        assertEquals(Phase.NO_NETWORK, start.network(false).retry().noAnswer().phase)
        assertEquals(Phase.NO_NETWORK, start.network(false).retry().gaveUp().phase)
        assertEquals(Phase.OK, start.retry().phase)
        assertEquals(Phase.OK, start.gaveUp().phase)
    }

    @Test
    fun theTrackerLeavesOutOtherServersAndStartsAnewAfterASwitch() {
        var server = "home"
        var reconnects = 0
        val tracker = ConnectionTracker({ server }, { 5 })
        tracker.onReconnect = { reconnects++ }
        tracker.outcome("home", true)
        tracker.outcome("other", false)
        tracker.outcome("other", false)
        assertEquals(Phase.OK, tracker.state.phase)
        tracker.outcome("home", false)
        tracker.outcome("home", false)
        assertEquals(Phase.UNREACHABLE, tracker.state.phase)
        tracker.retry()
        tracker.retry()
        assertEquals(1, reconnects)
        server = "cabin"
        tracker.follow()
        assertEquals(Phase.OK, tracker.state.phase)
        assertNull(tracker.state.lastAnswer)
        // a late failure of the server of before
        tracker.outcome("home", false)
        tracker.outcome("home", false)
        assertEquals(Phase.OK, tracker.state.phase)
    }

    @Test
    fun aKeptListShowsTheBarAtOnce() {
        val start = ConnectionState()
        val kept = start.noAnswer().unreached()
        assertEquals(ConnectionState.Phase.UNREACHABLE, kept.phase)
        // the outcome of the same request may still come after it
        assertEquals(ConnectionState.Phase.UNREACHABLE, kept.noAnswer().phase)
        assertEquals(ConnectionState.Phase.NO_NETWORK, start.network(false).unreached().phase)
    }

    @Test
    fun aLateFailureDuringANewTryDoesNotRaiseTheBar() {
        var clock = 100L
        val tracker = ConnectionTracker({ "home" }, { 5 }, clock = { clock })
        tracker.network(false)
        clock = 200
        tracker.network(true)
        // made before the network was back; the list which it leaves says nothing either
        tracker.unreached()
        tracker.outcome("home", false, sentAt = 150)
        assertEquals(Phase.RECONNECTING, tracker.state.phase)
        tracker.outcome("home", false, sentAt = 210)
        assertEquals(Phase.UNREACHABLE, tracker.state.phase)
    }

    @Test
    fun anUntrustedCertificateEndsTheBar() {
        val tracker = ConnectionTracker({ "home" }, { 5 })
        tracker.outcome("home", false)
        tracker.outcome("home", false)
        tracker.outcome("home", null)
        assertEquals(Phase.OK, tracker.state.phase)
        assertNull(tracker.state.lastAnswer)
    }

    @Test
    fun anEditedAddressStartsAnew() {
        var address = "one"
        var clock = 1L
        val tracker = ConnectionTracker({ "home" }, { 5 }, { address }, { clock })
        tracker.outcome("home", false)
        tracker.outcome("home", false)
        address = "two"
        clock = 10
        tracker.follow()
        assertEquals(Phase.OK, tracker.state.phase)
        // of the old address
        tracker.outcome("home", false, sentAt = 5)
        tracker.outcome("home", false, sentAt = 5)
        assertEquals(Phase.OK, tracker.state.phase)
    }

    @Test
    fun aNewScreenTakesOverTheTimeOfANewTry() {
        val times = mutableListOf<Boolean>()
        val tracker = ConnectionTracker({ "home" }, { 5 }, giveUp = { times += it })
        val first = Any()
        val second = Any()
        tracker.watch(first, {}, {})
        tracker.outcome("home", false)
        tracker.outcome("home", false)
        tracker.retry()
        assertEquals(true, times.last())
        // a rotation
        assertEquals(true, tracker.unwatch(first))
        assertEquals(false, times.last())
        tracker.watch(second, {}, {})
        assertEquals(true, times.last())
    }

    @Test
    fun anOldScreenDoesNotRemoveTheNewOne() {
        var changes = 0
        val tracker = ConnectionTracker({ "home" }, { 5 })
        val first = Any()
        tracker.watch(first, {}, {})
        tracker.watch(Any(), { changes++ }, {})
        assertEquals(false, tracker.unwatch(first))
        tracker.network(false)
        assertEquals(1, changes)
    }

    @Test
    fun theTimeOfTheListInViewGoesBeforeTheLastAnswer() {
        val unreachable = ConnectionState().answered(9).noAnswer().noAnswer()
        val ofList = ConnectionBarModel.of(unreachable, locked = false, errorPage = false, listAt = 3)!!
        assertEquals(3L, ofList.lastUpdate)
        assertEquals(true, ofList.ofList)
        // else it is the time of the last answer, and the bar says so
        val ofAnswer = ConnectionBarModel.of(unreachable, locked = false, errorPage = false)!!
        assertEquals(9L, ofAnswer.lastUpdate)
        assertEquals(false, ofAnswer.ofList)
    }

    @Test
    fun noBarWhenAllIsWellLockedOrOnTheErrorPage() {
        assertNull(ConnectionBarModel.of(start, locked = false, errorPage = false))
        assertNull(ConnectionBarModel.of(unreachable, locked = true, errorPage = false))
        assertNull(ConnectionBarModel.of(unreachable, locked = false, errorPage = true))
        val bar = ConnectionBarModel.of(unreachable.copy(lastAnswer = 9), locked = false, errorPage = false)
        assertEquals(ConnectionBarModel(R.string.connection_unreachable, false, 9), bar)
        assertEquals(true, ConnectionBarModel.of(unreachable.retry(), locked = false, errorPage = false)?.busy)
    }

    @Test
    fun theBarStaysOverAListWhichIsStillOld() {
        val ok = ConnectionState()
        assertNull(ConnectionBarModel.of(ok, locked = false, errorPage = false, listAt = 3))
        val old = ConnectionBarModel.of(ok, locked = false, errorPage = false, listAt = 3, stale = true)
        assertEquals(ConnectionBarModel(R.string.connection_list_stale, false, 3, true), old)
        assertNull(ConnectionBarModel.of(ok, locked = true, errorPage = false, listAt = 3, stale = true))
    }
}
