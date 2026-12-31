package nl.hnogames.domoticz.ui.energy

import nl.hnogames.domoticz.utils.ServerErrors
import nl.hnogames.domoticzapi.Containers.EnergyBalanceInfo
import nl.hnogames.domoticzapi.Containers.EnergyDashboardInfo
import nl.hnogames.domoticzapi.Utils.DomoticzStatusException
import nl.hnogames.domoticzapi.Utils.RequestRules

/** Where the energy screen gets its data. Callbacks arrive on the thread the loader is used on (the main thread). */
interface EnergySource {
    /** Identifies the active server; responses that were requested from another server are dropped. */
    fun serverKey(): String

    fun dashboard(onResult: (Result<EnergyDashboardInfo>) -> Unit)

    fun devices(ids: List<Int>, onResult: (Result<Map<Int, DeviceFields>>) -> Unit)

    /** [day] null asks for the server's today. A status ERR must arrive as a [DomoticzStatusException]. */
    fun balance(day: String?, series: Boolean, onResult: (Result<EnergyBalanceInfo>) -> Unit)
}

/**
 * Drives the energy screen state: a full load (settings, devices, balance), the cheaper auto-refresh tick, and the
 * day selection. Not thread safe: use it from one thread (the main thread). A response is dropped when a newer
 * request of its kind was made or the server changed since.
 */
class EnergyLoader(
    private val source: EnergySource,
    private val format: EnergyFormat,
    private val clock: () -> Long,
    private val onState: (EnergyScreenState) -> Unit,
) {
    private enum class Kind { SETTINGS, DEVICES, BALANCE }

    var state: EnergyScreenState = EnergyScreenState.Loading
        private set

    var wallClock: () -> Long = System::currentTimeMillis

    /** When the meters on screen were read, by the wall clock. */
    var loadedAt: Long? = null
        private set

    private var unreachedNews = false

    /** True once after a load result which newly makes the state [EnergyScreenState.Ready.unreached]. */
    fun takeUnreached(): Boolean = unreachedNews.also { unreachedNews = false }

    private var lastServer: String? = null
    private var setup: EnergySetup? = null
    private var devices: Map<Int, DeviceFields>? = null
    private var balance: EnergyBalanceInfo? = null
    private var stack: EnergyStack? = null
    private var serverToday: String? = null
    private var oldestDay: String? = null
    private var shownDay: String? = null
    private var lastBalanceAt = 0L
    private val seq = IntArray(Kind.entries.size)
    private val failed = BooleanArray(Kind.entries.size)
    /** Of the [failed] ones, those which got no answer. */
    private val silent = BooleanArray(Kind.entries.size)
    private val pastDays = object : LinkedHashMap<String, EnergyBalanceInfo>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, EnergyBalanceInfo>?) = size > PAST_DAYS
    }

    private var chain = 0 // generation of the current full load; a step of an older one stops
    private var chainActive = false
    private var dayLoading = false
    private var closed = false
    private var errorTickSkip = false

    /** Stops the loader for good: answers still in flight are dropped and no new request is made. */
    fun close() {
        closed = true
        chainActive = false
    }

    /** Loads everything unless the screen already has data or a load is running. */
    fun start() {
        if (closed) return
        checkServer()
        if (chainActive || state is EnergyScreenState.Ready) return
        refresh()
    }

    /**
     * Full refresh: settings, devices and the balance of the shown day. [silent] keeps an error screen as it is
     * while the request runs (no Loading flash); a failure leaves the same error.
     */
    fun refresh(silent: Boolean = false) {
        if (closed) return
        checkServer()
        if (!silent) errorTickSkip = false
        val token = ++chain
        chainActive = true
        dayLoading = false
        failed.fill(false)
        if (hasData()) publish() else if (!silent) emit(EnergyScreenState.Loading)
        requestSettings(token)
    }

    /** Auto-refresh: devices only, plus the balance when today is shown and it is 60 s old. */
    fun tick() {
        if (closed) return
        checkServer()
        if (chainActive) return
        if (!hasData()) {
            if (state is EnergyScreenState.Error) {
                // retry quietly, on every other tick only: a down server is not asked every few seconds
                errorTickSkip = !errorTickSkip
                if (!errorTickSkip) refresh(silent = true)
            }
            return
        }
        requestDevices(NO_CHAIN, thenBalance = false)
        if (isTodayShown() && clock() - lastBalanceAt >= BALANCE_INTERVAL_MS) requestBalance(NO_CHAIN)
    }

    /** Shows [day] ("yyyy-MM-dd", null or the server's today for today); an unknown or out of range day is ignored. */
    fun selectDay(day: String?) {
        if (closed) return
        checkServer()
        if (!hasData()) return
        val today = serverToday
        val target = if (day == null || day == today) null else {
            if (today == null) return
            val d = EnergyDay.of(day, oldestDay, today) ?: return
            if (d.day > today || (d.oldestDay != null && d.day < d.oldestDay)) return
            d.day
        }
        chain++ // a running full load stops here and its refreshing mark goes
        chainActive = false
        shownDay = target
        setBalance(null)
        requestBalance(NO_CHAIN)
    }

    private fun hasData() = setup != null && devices != null

    private fun isTodayShown() = shownDay == null || shownDay == serverToday

    private fun checkServer() {
        val key = source.serverKey()
        if (lastServer != null && key != lastServer) {
            for (i in seq.indices) seq[i]++
            chain++
            chainActive = false
            dayLoading = false
            setup = null; devices = null; serverToday = null; oldestDay = null; shownDay = null
            lastBalanceAt = 0L
            loadedAt = null
            failed.fill(false)
            pastDays.clear()
            setBalance(null)
            emit(EnergyScreenState.Loading)
        }
        lastServer = key
    }

    private fun valid(kind: Kind, mine: Int, key: String, token: Int): Boolean =
        !closed && seq[kind.ordinal] == mine && source.serverKey() == key && (token == NO_CHAIN || token == chain)

    private fun requestSettings(token: Int) {
        val mine = ++seq[Kind.SETTINGS.ordinal]
        val key = source.serverKey()
        source.dashboard { r ->
            if (!valid(Kind.SETTINGS, mine, key, token)) return@dashboard
            r.onSuccess { info ->
                failed[Kind.SETTINGS.ordinal] = false
                val s = EnergySetup.from(info)
                setup = s
                if (s.isEmpty) {
                    devices = null
                    finishChain(token)
                    emit(EnergyScreenState.NotConfigured)
                } else {
                    requestDevices(token, thenBalance = true)
                }
            }.onFailure { e ->
                if (e is DomoticzStatusException) {
                    finishChain(token)
                    emit(EnergyScreenState.Unsupported)
                } else fail(Kind.SETTINGS, e, token)
            }
        }
    }

    private fun requestDevices(token: Int, thenBalance: Boolean) {
        val ids = setup?.deviceIds() ?: return
        val mine = ++seq[Kind.DEVICES.ordinal]
        val key = source.serverKey()
        source.devices(ids) { r ->
            if (!valid(Kind.DEVICES, mine, key, token)) return@devices
            r.onSuccess { map ->
                failed[Kind.DEVICES.ordinal] = false
                devices = map
                loadedAt = wallClock()
                if (thenBalance) requestBalance(token) else publish()
            }.onFailure { e -> fail(Kind.DEVICES, e, token) }
        }
    }

    private fun requestBalance(token: Int) {
        val day = shownDay?.takeIf { it != serverToday }
        if (day != null) pastDays[day]?.let {
            ++seq[Kind.BALANCE.ordinal] // an older balance request must not overwrite this day
            failed[Kind.BALANCE.ordinal] = false
            dayLoading = false
            setBalance(it)
            finishChain(token)
            publish()
            return
        }
        val mine = ++seq[Kind.BALANCE.ordinal]
        val key = source.serverKey()
        lastBalanceAt = clock()
        dayLoading = token == NO_CHAIN && day != null
        if (dayLoading) publish()
        source.balance(day, true) { r ->
            if (!valid(Kind.BALANCE, mine, key, token)) return@balance
            if (day != shownDay?.takeIf { it != serverToday }) return@balance
            dayLoading = false
            r.onSuccess { b ->
                if (day != null && b.day != day) return@onSuccess
                failed[Kind.BALANCE.ordinal] = false
                if (day == null) {
                    if (EnergyDay.of(b.day, null, b.day) != null) serverToday = b.day
                    oldestDay = b.oldestDay
                } else pastDays[day] = b
                setBalance(b)
            }.onFailure { e ->
                // ERR means the server has no such balance: show the counter estimate. Anything else keeps the old one.
                val err = e is DomoticzStatusException
                failed[Kind.BALANCE.ordinal] = !err
                silent[Kind.BALANCE.ordinal] = RequestRules.wasAnswered(e) == false
                if (err || day != null) setBalance(null)
            }
            finishChain(token)
            publish()
        }
    }

    private fun setBalance(b: EnergyBalanceInfo?) {
        balance = b
        stack = b?.series?.takeIf { it.isNotEmpty() }?.let { EnergyChartMath.stack(it) }
    }

    private fun fail(kind: Kind, e: Throwable, token: Int) {
        failed[kind.ordinal] = true
        silent[kind.ordinal] = RequestRules.wasAnswered(e) == false
        finishChain(token)
        if (hasData()) publish() else emit(EnergyScreenState.Error(e.message.orEmpty(), ServerErrors.serverMessage(e)))
    }

    private fun finishChain(token: Int) {
        if (token != NO_CHAIN && token == chain) chainActive = false
    }

    private fun publish() {
        val s = setup ?: return
        val dev = devices ?: return
        val live = EnergyReadings.from(s, dev)
        // the counters of the devices are today's: for another day they say nothing
        val forBalance = if (isTodayShown()) live else EMPTY_READINGS
        val built = EnergyScreenBuilder.build(s, live, TodayBalance.from(balance, forBalance), format)
        if (built.isEmpty()) {
            emit(EnergyScreenState.NotConfigured)
            return
        }
        val today = serverToday
        val day = if (today == null) null else EnergyDay.of(shownDay ?: today, oldestDay, today)
        val cards = EnergyDayCards.insert(built, day, stack)
        emit(
            EnergyScreenState.Ready(
                cards = cards,
                refreshing = chainActive || dayLoading,
                transientError = failed.any { it },
                unreached = failed.indices.any { failed[it] && silent[it] },
                day = day,
                stack = stack,
            )
        )
    }

    private fun emit(next: EnergyScreenState) {
        if (next == state) return
        val unreached = (next as? EnergyScreenState.Ready)?.unreached == true
        unreachedNews = unreached && (unreachedNews || (state as? EnergyScreenState.Ready)?.unreached != true)
        state = next
        onState(next)
    }

    companion object {
        const val BALANCE_INTERVAL_MS = 60_000L
        const val PAST_DAYS = 7
        private const val NO_CHAIN = -1

        private val EMPTY_READINGS = EnergyReadings(
            grid = null, solar = null, battery = null, gas = null, water = null, outsideTempC = null,
            text = null, extras = emptyList(), missingIds = emptyList(),
        )
    }
}
