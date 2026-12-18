package nl.hnogames.domoticz.ui.device.detail

import nl.hnogames.domoticz.ui.device.SparkKey
import nl.hnogames.domoticz.ui.device.spark.FetchOutcome
import nl.hnogames.domoticz.ui.device.spark.RawPoint
import nl.hnogames.domoticz.ui.device.spark.SparkPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GraphStoreTest {
    private var clock = 1_000L
    private var server = "s1"
    private val calls = ArrayList<GraphKey>()
    private val pending = ArrayList<(FetchOutcome) -> Unit>()
    private val store = GraphStore({ key, cb -> calls.add(key); pending.add(cb) }, { clock }, { server })
    private val spark = SparkKey(5, "temp")

    private fun rows() = FetchOutcome.Rows(
        listOf(
            RawPoint("2024-05-01 10:00", mapOf("te" to "1")),
            RawPoint("2024-05-01 10:30", mapOf("te" to "3")),
        )
    )

    private fun key(range: GraphRange) = store.key(spark, range)

    @Test
    fun theFirstAskFetchesAndTheAnswerIsKept() {
        assertEquals(GraphState.Loading, store.state(key(GraphRange.DAY)))
        assertEquals(GraphState.Loading, store.state(key(GraphRange.DAY)))
        assertEquals(1, calls.size)
        pending[0](rows())
        val ready = store.state(key(GraphRange.DAY)) as GraphState.Ready
        assertEquals(GraphStats(1f, 3f, 3f, false), ready.stats)
        assertEquals(1, calls.size)
    }

    @Test
    fun weekRowsAreKeptOtherRangesKeepNone() {
        val counter = SparkKey(7, "counter")
        val week = FetchOutcome.Rows(
            listOf(RawPoint("2024-05-01", mapOf("v" to "1")), RawPoint("2024-05-02", mapOf("v" to "2")))
        )
        store.state(store.key(counter, GraphRange.WEEK))
        store.state(store.key(counter, GraphRange.MONTH))
        pending[0](week)
        pending[1](week)
        assertEquals(2, (store.state(store.key(counter, GraphRange.WEEK)) as GraphState.Ready).rows.size)
        assertTrue((store.state(store.key(counter, GraphRange.MONTH)) as GraphState.Ready).rows.isEmpty())
    }

    @Test
    fun invalidateAsksAgainButNotWhileInFlight() {
        store.state(key(GraphRange.DAY))
        store.invalidate() // in flight: nothing is forgotten, nothing is asked twice
        assertEquals(GraphState.Loading, store.state(key(GraphRange.DAY)))
        assertEquals(1, calls.size)
        pending[0](rows())
        assertTrue(store.state(key(GraphRange.DAY)) is GraphState.Ready)
        store.invalidate()
        assertEquals(GraphState.Loading, store.state(key(GraphRange.DAY)))
        assertEquals(2, calls.size)
    }

    @Test
    fun togglingBackAndForthFetchesEachRangeOnce() {
        for (r in listOf(GraphRange.DAY, GraphRange.MONTH, GraphRange.DAY, GraphRange.MONTH)) {
            store.state(key(r))
            while (pending.isNotEmpty()) pending.removeAt(0)(rows())
        }
        assertEquals(listOf(GraphRange.DAY, GraphRange.MONTH), calls.map { it.range })
    }

    @Test
    fun theListenerHearsTheResult() {
        val heard = ArrayList<GraphState>()
        store.setListener(this) { _, s -> heard.add(s) }
        store.state(key(GraphRange.DAY))
        pending[0](rows())
        assertTrue(heard.single() is GraphState.Ready)
        store.clearListener(this)
        store.state(key(GraphRange.MONTH))
        pending[1](rows())
        assertEquals(1, heard.size)
    }

    @Test
    fun aListenerOfAnotherOwnerIsNotCleared() {
        val heard = ArrayList<GraphState>()
        store.setListener("a") { _, s -> heard.add(s) }
        store.clearListener("b")
        store.state(key(GraphRange.DAY))
        pending[0](rows())
        assertEquals(1, heard.size)
    }

    @Test
    fun aResultAfterCloseIsIgnored() {
        val heard = ArrayList<GraphState>()
        store.setListener(this) { _, s -> heard.add(s) }
        store.state(key(GraphRange.DAY))
        store.close()
        pending[0](rows())
        assertTrue(heard.isEmpty())
        assertEquals(GraphState.Loading, store.state(key(GraphRange.DAY)))
        assertEquals(1, calls.size)
    }

    @Test
    fun noRowsAndOnePointAreEmpty() {
        store.state(key(GraphRange.DAY))
        pending[0](FetchOutcome.Rows(emptyList()))
        assertEquals(GraphState.Empty, store.state(key(GraphRange.DAY)))
        store.state(key(GraphRange.MONTH))
        pending[1](FetchOutcome.Rows(listOf(RawPoint("2024-05-01", mapOf("ta" to "1")))))
        assertEquals(GraphState.Empty, store.state(key(GraphRange.MONTH)))
        store.state(key(GraphRange.YEAR))
        pending[2](FetchOutcome.Failed(true))
        assertEquals(GraphState.Empty, store.state(key(GraphRange.YEAR)))
    }

    @Test
    fun aFailureIsNotAskedAgainUntilItsTtlExpires() {
        store.state(key(GraphRange.DAY))
        pending[0](FetchOutcome.Failed(false))
        assertEquals(GraphState.Error, store.state(key(GraphRange.DAY)))
        assertEquals(1, calls.size)
        clock += SparkPolicy.ERROR_TTL_MS + 1
        assertEquals(GraphState.Loading, store.state(key(GraphRange.DAY)))
        assertEquals(2, calls.size)
    }

    @Test
    fun retryAsksAgainAtOnce() {
        store.state(key(GraphRange.DAY))
        pending[0](FetchOutcome.Failed(false))
        assertEquals(GraphState.Loading, store.retry(key(GraphRange.DAY)))
        assertEquals(2, calls.size)
    }

    @Test
    fun threeFailuresPauseTheServerAndOthersAreNotAffected() {
        for (r in listOf(GraphRange.DAY, GraphRange.MONTH, GraphRange.YEAR)) {
            store.state(key(r))
            pending.removeAt(0)(FetchOutcome.Failed(false))
        }
        val before = calls.size
        // a new range and a retry are held back while the server is paused
        assertEquals(GraphState.Paused, store.state(store.key(SparkKey(6, "temp"), GraphRange.DAY)))
        assertEquals(GraphState.Paused, store.retry(key(GraphRange.DAY)))
        assertEquals(GraphState.Paused, store.state(key(GraphRange.DAY)))
        assertEquals(before, calls.size)
        server = "s2"
        assertEquals(GraphState.Loading, store.state(key(GraphRange.DAY)))
        server = "s1"
        clock += SparkPolicy.BREAKER_PAUSE_MS + 1
        assertEquals(GraphState.Loading, store.state(store.key(SparkKey(6, "temp"), GraphRange.DAY)))
    }

    @Test
    fun thePauseShowsAsPausedWithTimeLeftAndEndsByItself() {
        val heard = ArrayList<GraphState>()
        store.setListener(this) { _, s -> heard.add(s) }
        for (r in listOf(GraphRange.DAY, GraphRange.MONTH, GraphRange.YEAR)) {
            store.state(key(r))
            pending.removeAt(0)(FetchOutcome.Failed(false))
        }
        assertEquals(listOf(GraphState.Error, GraphState.Error, GraphState.Paused), heard)
        assertEquals(SparkPolicy.BREAKER_PAUSE_MS, store.pauseLeftMs("s1"))
        assertEquals(0L, store.pauseLeftMs("s2"))
        clock += SparkPolicy.BREAKER_PAUSE_MS - 10
        assertEquals(10L, store.pauseLeftMs("s1"))
        clock += 11
        assertEquals(0L, store.pauseLeftMs("s1"))
        // the pause is over, so the old failure is asked again
        assertEquals(GraphState.Loading, store.state(key(GraphRange.YEAR)))
    }

    @Test
    fun aListenerClearedWhileAFetchIsInFlightHearsItAfterBeingSetAgain() {
        val first = ArrayList<GraphState>()
        val second = ArrayList<GraphState>()
        store.setListener("old") { _, s -> first.add(s) }
        store.state(key(GraphRange.DAY))
        store.clearListener("old") // rotation: the view is gone, the fetch is not
        store.setListener("new") { _, s -> second.add(s) }
        pending[0](rows())
        assertTrue(first.isEmpty())
        assertTrue(second.single() is GraphState.Ready)
        assertEquals(1, calls.size)
    }

    @Test
    fun aResultWithNoListenerIsKeptForTheNextAsk() {
        store.setListener("old") { _, _ -> }
        store.state(key(GraphRange.DAY))
        store.clearListener("old")
        pending[0](rows())
        assertTrue(store.state(key(GraphRange.DAY)) is GraphState.Ready)
        assertEquals(1, calls.size)
    }

    @Test
    fun anotherServerIsAnotherKeyAndIsFetchedAgain() {
        val k1 = key(GraphRange.DAY)
        store.state(k1)
        pending[0](rows())
        server = "s2"
        val k2 = key(GraphRange.DAY)
        assertEquals("s2", k2.serverKey)
        assertTrue(k1 != k2)
        assertEquals(GraphState.Loading, store.state(k2))
        assertEquals(2, calls.size)
        server = "s1"
        assertTrue(store.state(key(GraphRange.DAY)) is GraphState.Ready)
    }

    @Test
    fun readyCarriesTheFieldOfTheValues() {
        store.state(key(GraphRange.DAY))
        pending[0](FetchOutcome.Rows(listOf(RawPoint("2024-05-01 10:00", mapOf("hu" to "40")), RawPoint("2024-05-01 10:30", mapOf("hu" to "41")))))
        assertEquals("hu", (store.state(key(GraphRange.DAY)) as GraphState.Ready).field)
    }

    @Test
    fun aSuccessResetsTheErrorCount() {
        for (i in 1..2) { store.state(key(GraphRange.entries[i])); pending.removeAt(0)(FetchOutcome.Failed(false)) }
        store.state(key(GraphRange.DAY)); pending.removeAt(0)(rows())
        store.state(key(GraphRange.entries[3]).copy(idx = 9)); pending.removeAt(0)(FetchOutcome.Failed(false))
        assertEquals(GraphState.Loading, store.state(key(GraphRange.entries[3]).copy(idx = 10)))
    }

    @Test
    fun aDroppedFetchIsNotCountedAsAnError() {
        for (i in 1..4) { store.state(key(GraphRange.DAY).copy(idx = i)); pending.removeAt(0)(FetchOutcome.Dropped) }
        assertEquals(GraphState.Loading, store.state(key(GraphRange.DAY).copy(idx = 99)))
    }

    @Test
    fun theChosenRangeIsKept() {
        assertEquals(null, store.selectedRange)
        store.selectedRange = "month"
        assertEquals(GraphRange.MONTH, GraphRange.resolve(store.selectedRange, "temp"))
    }

    @Test
    fun aCustomKeyIsCachedSeparately() {
        val day = key(GraphRange.DAY)
        val custom = store.key(spark, GraphRange.DAY, "2024-05-01T2024-05-03")
        assertEquals("2024-05-01T2024-05-03", custom.requestRange)
        assertEquals("day", day.requestRange)
        store.state(day)
        store.state(custom)
        assertEquals(2, calls.size)
        pending[0](rows())
        pending[1](rows())
        assertTrue(store.state(day) is GraphState.Ready)
        assertTrue(store.state(custom) is GraphState.Ready)
        assertEquals(2, calls.size)
        assertTrue(day != custom)
    }

    @Test
    fun rowsAreKeptForEveryRangeWhenAsked() {
        val keeping = GraphStore({ k, cb -> calls.add(k); pending.add(cb) }, { clock }, { server }, keepAllRows = true)
        val k = keeping.key(spark, GraphRange.DAY)
        keeping.state(k)
        pending[0](rows())
        assertEquals(2, (keeping.state(k) as GraphState.Ready).rows.size)
    }
}
