package nl.hnogames.domoticz.ui.energy

import nl.hnogames.domoticzapi.Containers.EnergyBalanceInfo
import nl.hnogames.domoticzapi.Containers.EnergyDashboardInfo
import nl.hnogames.domoticzapi.Utils.DomoticzStatusException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class EnergyLoaderTest {
    /** Holds every request until the test answers it, so the order and the staleness can be driven. */
    private class FakeSource : EnergySource {
        var key = "A"
        val calls = ArrayList<String>()
        val dashboards = ArrayList<(Result<EnergyDashboardInfo>) -> Unit>()
        val deviceReqs = ArrayList<Pair<List<Int>, (Result<Map<Int, DeviceFields>>) -> Unit>>()
        val balanceReqs = ArrayList<Triple<String?, Boolean, (Result<EnergyBalanceInfo>) -> Unit>>()

        override fun serverKey() = key
        override fun dashboard(onResult: (Result<EnergyDashboardInfo>) -> Unit) { calls.add("settings"); dashboards.add(onResult) }
        override fun devices(ids: List<Int>, onResult: (Result<Map<Int, DeviceFields>>) -> Unit) { calls.add("devices"); deviceReqs.add(ids to onResult) }
        override fun balance(day: String?, series: Boolean, onResult: (Result<EnergyBalanceInfo>) -> Unit) {
            calls.add("balance:$day:$series"); balanceReqs.add(Triple(day, series, onResult))
        }

        fun answerSettings(json: String = EnergyTestData.FULL) = dashboards.removeAt(0)(Result.success(EnergyTestData.dashboard(json)))
        fun answerDevices(map: Map<Int, DeviceFields> = EnergyTestData.devices()) = deviceReqs.removeAt(0).second(Result.success(map))
        fun answerBalance(day: String = "2026-12-15") = balanceReqs.removeAt(0).third(Result.success(EnergyTestData.balance(day)))
    }

    private var now = 1_000_000L
    private val src = FakeSource()
    private val states = ArrayList<EnergyScreenState>()
    private val loader = EnergyLoader(src, EnergyTestData.format, { now }, { states.add(it) })

    private fun ready() = loader.state as EnergyScreenState.Ready

    private fun loadFully() {
        loader.start()
        src.answerSettings(); src.answerDevices(); src.answerBalance()
        src.calls.clear()
    }

    @Test
    fun firstLoadOrder() {
        loader.start()
        assertEquals(EnergyScreenState.Loading, loader.state)
        assertEquals(listOf("settings"), src.calls)
        src.answerSettings()
        assertEquals(listOf("settings", "devices"), src.calls)
        assertEquals(EnergyTestData.setup().deviceIds(), src.deviceReqs[0].first)
        src.answerDevices()
        assertEquals(listOf("settings", "devices", "balance:null:true"), src.calls)
        assertEquals(EnergyScreenState.Loading, loader.state) // nothing shown before the balance came
        src.answerBalance()
        val r = ready()
        assertFalse(r.refreshing)
        assertFalse(r.transientError)
        assertEquals("2026-12-15", r.day!!.day)
        assertTrue(r.day!!.isToday)
        assertNotNull(r.stack)
        assertTrue(r.cards.any { it is EnergyCard.Balance })
    }

    @Test
    fun startWhenReadyDoesNothing() {
        loadFully()
        loader.start()
        assertTrue(src.calls.isEmpty())
    }

    @Test
    fun noValidIdsIsNotConfigured() {
        loader.start()
        src.answerSettings("{}")
        assertEquals(EnergyScreenState.NotConfigured, loader.state)
        assertEquals(listOf("settings"), src.calls)
    }

    @Test
    fun settingsErrIsUnsupported() {
        loader.start()
        src.dashboards.removeAt(0)(Result.failure(DomoticzStatusException("ERR")))
        assertEquals(EnergyScreenState.Unsupported, loader.state)
    }

    @Test
    fun aLoadWithoutAnAnswerIsNewsOnce() {
        loadFully()
        assertFalse(loader.takeUnreached())
        loader.tick()
        src.deviceReqs.removeAt(0).second(Result.failure(com.android.volley.TimeoutError()))
        src.balanceReqs.clear()
        assertTrue(ready().unreached)
        assertTrue(loader.takeUnreached())
        // a new view is given the same state: nothing new happened
        assertFalse(loader.takeUnreached())
        loader.tick()
        src.answerDevices()
        assertFalse(ready().unreached)
        assertFalse(loader.takeUnreached())
    }

    @Test
    fun errorWithoutDataIsError() {
        loader.start()
        src.dashboards.removeAt(0)(Result.failure(IOException("down")))
        assertEquals(EnergyScreenState.Error("down"), loader.state)
        loader.start()
        assertEquals(EnergyScreenState.Loading, loader.state)
    }

    @Test
    fun tickOnErrorRetriesSilentlyOnEveryOtherTick() {
        loader.start()
        src.dashboards.removeAt(0)(Result.failure(IOException("down")))
        assertEquals(EnergyScreenState.Error("down"), loader.state)
        states.clear()
        src.calls.clear()
        loader.tick() // skipped
        assertTrue(src.calls.isEmpty())
        loader.tick() // retries, and shows no Loading
        assertEquals(listOf("settings"), src.calls)
        assertEquals(EnergyScreenState.Error("down"), loader.state)
        src.dashboards.removeAt(0)(Result.failure(IOException("down")))
        assertEquals(EnergyScreenState.Error("down"), loader.state)
        assertTrue(states.isEmpty())
        src.calls.clear()
        loader.tick() // skipped again
        assertTrue(src.calls.isEmpty())
        loader.tick()
        assertEquals(listOf("settings"), src.calls)
        src.answerSettings(); src.answerDevices(); src.answerBalance()
        assertTrue(loader.state is EnergyScreenState.Ready)
        assertFalse(states.contains(EnergyScreenState.Loading))
    }

    @Test
    fun readyCarriesTheDayCardAndFollowsTheSelectedDay() {
        loadFully()
        val today = ready().cards.filterIsInstance<EnergyCard.DayChart>().single()
        assertTrue(today.day.isToday)
        loader.selectDay("2026-12-14")
        assertEquals("2026-12-14", ready().cards.filterIsInstance<EnergyCard.DayChart>().single().day.day)
        loader.selectDay("2026-12-15")
        src.answerBalance("2026-12-14") // the pending day
        src.answerBalance()
        assertTrue(ready().cards.filterIsInstance<EnergyCard.DayChart>().single().day.isToday)
    }

    @Test
    fun errorKeepsTheServerMessage() {
        loader.start()
        src.dashboards.removeAt(0)(Result.failure(Exception("Domoticz returned ERR: nope")))
        assertEquals(EnergyScreenState.Error("Domoticz returned ERR: nope", "nope"), loader.state)
    }

    @Test
    fun tickAskesDevicesOnlyAndBalanceThrottled() {
        loadFully()
        now += 30_000
        loader.tick()
        assertEquals(listOf("devices"), src.calls)
        src.answerDevices()
        src.calls.clear()
        now += 29_999
        loader.tick()
        assertEquals(listOf("devices"), src.calls)
        src.answerDevices()
        src.calls.clear()
        now += 1
        loader.tick()
        assertEquals(listOf("devices", "balance:null:true"), src.calls)
        src.answerDevices(); src.answerBalance()
        src.calls.clear()
        now += 10_000
        loader.tick()
        assertEquals(listOf("devices"), src.calls)
    }

    @Test
    fun fullRefreshAsksEverythingAndShowsRefreshing() {
        loadFully()
        loader.refresh()
        assertTrue(ready().refreshing)
        assertEquals(listOf("settings"), src.calls)
        src.answerSettings(); src.answerDevices()
        assertTrue(ready().refreshing)
        src.answerBalance()
        assertFalse(ready().refreshing)
        assertEquals(listOf("settings", "devices", "balance:null:true"), src.calls)
    }

    @Test
    fun tickDuringFullRefreshIsSkipped() {
        loadFully()
        loader.refresh()
        loader.tick()
        assertEquals(listOf("settings"), src.calls)
    }

    @Test
    fun staleResponseIsDropped() {
        loadFully()
        loader.tick()
        loader.tick()
        assertEquals(2, src.deviceReqs.size)
        val old = src.deviceReqs.removeAt(0).second
        val states0 = states.size
        old(Result.failure(IOException("late")))
        assertEquals(states0, states.size)
        assertFalse(ready().transientError)
        src.answerDevices()
        assertFalse(ready().transientError)
    }

    @Test
    fun otherServerResponseIsDropped() {
        loader.start()
        src.key = "B"
        src.answerSettings()
        assertTrue(src.deviceReqs.isEmpty())
    }

    @Test
    fun serverChangeResetsAndReloads() {
        loadFully()
        src.key = "B"
        loader.tick()
        assertEquals(EnergyScreenState.Loading, loader.state)
        loader.start()
        assertEquals(listOf("settings"), src.calls)
    }

    /** The connection bar shows this as the age of the cards. */
    @Test
    fun theAgeIsThatOfTheLastMetersRead() {
        var wall = 1_000L
        loader.wallClock = { wall }
        loadFully()
        assertEquals(1_000L, loader.loadedAt)
        wall = 2_000L
        loader.tick()
        src.deviceReqs.removeAt(0).second(Result.failure(IOException("x")))
        assertEquals(1_000L, loader.loadedAt)
        src.key = "B"
        loader.tick()
        assertEquals(null, loader.loadedAt)
    }

    @Test
    fun errorWithDataKeepsDataAndFlagsTransient() {
        loadFully()
        val cards = ready().cards
        loader.tick()
        src.deviceReqs.removeAt(0).second(Result.failure(IOException("x")))
        val r = ready()
        assertTrue(r.transientError)
        assertEquals(cards, r.cards)
        loader.tick()
        src.answerDevices()
        assertFalse(ready().transientError)
    }

    @Test
    fun balanceErrFallsBackToCountersWithoutChart() {
        loader.start()
        src.answerSettings(); src.answerDevices()
        src.balanceReqs.removeAt(0).third(Result.failure(DomoticzStatusException("ERR")))
        val r = ready()
        assertNull(r.stack)
        assertNull(r.day)
        assertFalse(r.transientError)
        val b = r.cards.filterIsInstance<EnergyCard.Balance>().single()
        assertTrue(b.estimated)
    }

    @Test
    fun pastDayUsesNoLiveReadingsAndIsCached() {
        loadFully()
        loader.selectDay("2026-12-14")
        assertEquals(listOf("balance:2026-12-14:true"), src.calls)
        assertTrue(ready().refreshing)
        // the server has no data for that day: the fallback must not use today's counters
        src.balanceReqs.removeAt(0).third(Result.failure(DomoticzStatusException("ERR")))
        assertTrue(ready().cards.none { it is EnergyCard.Balance })
        assertEquals("2026-12-14", ready().day!!.day)

        loader.selectDay("2026-12-14")
        src.balanceReqs.removeAt(0).third(Result.success(EnergyTestData.balance("2026-12-14")))
        assertTrue(ready().cards.any { it is EnergyCard.Balance })
        src.calls.clear()
        loader.selectDay(null)
        src.answerBalance()
        assertTrue(ready().day!!.isToday)
        src.calls.clear()
        loader.selectDay("2026-12-14") // cached
        assertTrue(src.calls.isEmpty())
        assertEquals("2026-12-14", ready().day!!.day)
        assertTrue(ready().cards.any { it is EnergyCard.Balance })
    }

    @Test
    fun staleTodayBalanceDoesNotOverwriteCachedPastDay() {
        loadFully()
        loader.selectDay("2026-12-14")
        src.balanceReqs.removeAt(0).third(Result.success(EnergyTestData.balance("2026-12-14")))
        loader.selectDay(null)
        src.answerBalance()
        now += 60_000
        loader.tick()
        src.answerDevices()
        loader.selectDay("2026-12-14") // cached; the tick's balance request is still pending
        val before = ready()
        src.answerBalance()
        assertEquals(before, ready())
        assertEquals("2026-12-14", ready().day!!.day)
    }

    @Test
    fun staleUncachedDayDoesNotOverwriteCachedDay() {
        loadFully()
        loader.selectDay("2026-12-14")
        src.balanceReqs.removeAt(0).third(Result.success(EnergyTestData.balance("2026-12-14")))
        loader.selectDay("2026-12-13") // uncached, loading
        loader.selectDay("2026-12-14") // cached
        val before = ready()
        src.balanceReqs.removeAt(0).third(Result.success(EnergyTestData.balance("2026-12-13")))
        assertEquals(before, ready())
        assertFalse(ready().refreshing)
    }

    @Test
    fun tickOnPastDayAsksDevicesOnly() {
        loadFully()
        loader.selectDay("2026-12-14")
        src.answerBalance("2026-12-14")
        src.calls.clear()
        now += 120_000
        loader.tick()
        assertEquals(listOf("devices"), src.calls)
    }

    @Test
    fun pastDayCacheKeepsSeven() {
        loadFully()
        for (d in 1..8) {
            val day = "2026-12-%02d".format(d)
            loader.selectDay(day)
            src.answerBalance(day)
        }
        src.calls.clear()
        loader.selectDay("2026-12-08")
        assertTrue(src.calls.isEmpty())
        loader.selectDay("2026-12-01") // the eldest was evicted
        assertEquals(listOf("balance:2026-12-01:true"), src.calls)
    }

    @Test
    fun invalidDaysAreIgnored() {
        loadFully()
        loader.selectDay("2026-12-16") // after today
        loader.selectDay("2020-01-01") // before the oldest day
        loader.selectDay("garbage")
        assertTrue(src.calls.isEmpty())
    }

    @Test
    fun closedLoaderDropsAnswersAndMakesNoRequests() {
        loader.start()
        loader.close()
        val before = states.size
        src.answerSettings()
        assertEquals(before, states.size)
        assertEquals(listOf("settings"), src.calls)
        loader.refresh(); loader.tick(); loader.start(); loader.selectDay("2026-12-15")
        assertEquals(listOf("settings"), src.calls)
    }
}
