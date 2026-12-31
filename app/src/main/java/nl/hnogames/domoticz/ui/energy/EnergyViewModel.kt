package nl.hnogames.domoticz.ui.energy

import android.app.Application
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import nl.hnogames.domoticz.helpers.StaticHelper
import nl.hnogames.domoticz.ui.device.SparkKey
import nl.hnogames.domoticz.ui.device.detail.DomoticzGraphFetcher
import nl.hnogames.domoticz.ui.device.detail.GraphKey
import nl.hnogames.domoticz.ui.device.detail.GraphRange
import nl.hnogames.domoticz.ui.device.detail.GraphState
import nl.hnogames.domoticz.ui.device.detail.GraphStore
import nl.hnogames.domoticzapi.Containers.DevicesInfo
import nl.hnogames.domoticzapi.Containers.EnergyBalanceInfo
import nl.hnogames.domoticzapi.Containers.EnergyDashboardInfo
import nl.hnogames.domoticzapi.Interfaces.DevicesReceiver
import nl.hnogames.domoticzapi.Interfaces.EnergyBalanceReceiver
import nl.hnogames.domoticzapi.Interfaces.EnergyDashboardReceiver
import org.json.JSONObject
import java.util.ArrayList
import java.util.Locale

/**
 * Holds the [EnergyLoader] of the energy screen across a rotation. Call every method on the main thread: Volley delivers
 * there and [StaticHelper] expects it.
 */
class EnergyViewModel(app: Application) : AndroidViewModel(app) {
    private val _state = MutableLiveData<EnergyScreenState>(EnergyScreenState.Loading)
    val state: LiveData<EnergyScreenState> get() = _state

    private val locale = Locale.getDefault()
    private val format = EnergyFormat(locale)
    private var loaderState: EnergyScreenState = EnergyScreenState.Loading

    /** The week graphs of the meters; what was last known stays on the card while a newer graph is on its way. */
    private val weekStore = GraphStore(
        DomoticzGraphFetcher(app),
        { SystemClock.elapsedRealtime() },
        { runCatching { StaticHelper.getServerUtil(app).activeServer.serverUniqueId }.getOrNull().orEmpty() },
    )
    private val lastWeek = HashMap<GraphKey, List<DayBar>>()
    private var weekCheckedAt = SystemClock.elapsedRealtime()

    private val loader = EnergyLoader(
        DomoticzEnergySource(app),
        format,
        { SystemClock.elapsedRealtime() },
        { loaderState = it; publish() },
    )

    init {
        weekStore.setListener(this) { _, _ -> publish() }
    }

    /** The loader's state with the week cards filled in from the graph store (which starts the fetches it lacks). */
    private fun publish() {
        val s = loaderState
        _state.value = if (s is EnergyScreenState.Ready) s.copy(cards = EnergyWeek.apply(s.cards, ::weekFetch, format, locale)) else s
    }

    private fun weekFetch(idx: Int): WeekFetch {
        val key = weekStore.key(SparkKey(idx, "counter"), GraphRange.WEEK)
        val last = lastWeek[key]?.let { WeekFetch.Rows(it) }
        return when (val g = weekStore.state(key)) {
            is GraphState.Ready -> WeekFetch.Rows(EnergyChartMath.weekBars(g.rows)).also { lastWeek[key] = it.bars }
            GraphState.Empty -> { lastWeek.remove(key); WeekFetch.Unavailable }
            GraphState.Loading -> last ?: WeekFetch.Loading
            GraphState.Error, GraphState.Paused -> last ?: WeekFetch.Unavailable
        }
    }

    /** Loads when there is no data yet. */
    val loadedAt: Long? get() = loader.loadedAt

    fun start() = loader.start()

    fun takeUnreached(): Boolean = loader.takeUnreached()

    /** Pull to refresh: everything, the week graphs too. */
    fun refresh() {
        weekStore.invalidate()
        weekCheckedAt = SystemClock.elapsedRealtime()
        loader.refresh()
    }

    /** The auto-refresh timer: devices, and the balance once a minute; the week graphs when they are old. */
    fun tick() {
        val now = SystemClock.elapsedRealtime()
        if (now - weekCheckedAt >= WEEK_REFRESH_MS) {
            weekCheckedAt = now
            weekStore.invalidate()
        }
        loader.tick()
    }

    /** Shows a day of the balance ("yyyy-MM-dd"), null for today. */
    fun selectDay(day: String?) = loader.selectDay(day)

    override fun onCleared() {
        loader.close()
        weekStore.close()
    }

    private companion object {
        const val WEEK_REFRESH_MS = 15 * 60_000L
    }

    /** The Domoticz facade behind an [EnergySource]; a failure to even start a request is a failed result. */
    private class DomoticzEnergySource(private val app: Application) : EnergySource {
        override fun serverKey(): String =
            runCatching { StaticHelper.getServerUtil(app).activeServer.serverUniqueId }.getOrNull().orEmpty()

        override fun dashboard(onResult: (Result<EnergyDashboardInfo>) -> Unit) {
            try {
                StaticHelper.getDomoticz(app).getEnergyDashboard(object : EnergyDashboardReceiver {
                    override fun onReceiveEnergyDashboard(energyDashboard: EnergyDashboardInfo?) {
                        onResult(
                            if (energyDashboard != null) Result.success(energyDashboard)
                            else Result.failure(IllegalStateException("No energy dashboard"))
                        )
                    }

                    override fun onError(error: Exception?) = onResult(Result.failure(error ?: IllegalStateException()))
                })
            } catch (e: Exception) {
                onResult(Result.failure(e))
            }
        }

        override fun devices(ids: List<Int>, onResult: (Result<Map<Int, DeviceFields>>) -> Unit) {
            try {
                StaticHelper.getDomoticz(app).getDevicesByIds(object : DevicesReceiver {
                    override fun onReceiveDevices(mDevicesInfo: ArrayList<DevicesInfo>?) {
                        onResult(
                            try {
                                val out = LinkedHashMap<Int, DeviceFields>()
                                for (d in mDevicesInfo.orEmpty()) {
                                    val f = DeviceJson.parse(JSONObject(d.jsonObject))
                                    if (f.idx > 0) out[f.idx] = f
                                }
                                Result.success(out)
                            } catch (e: Exception) {
                                Result.failure(e)
                            }
                        )
                    }

                    override fun onReceiveDevice(mDevicesInfo: DevicesInfo?) {}

                    override fun onError(error: Exception?) = onResult(Result.failure(error ?: IllegalStateException()))
                }, ids)
            } catch (e: Exception) {
                onResult(Result.failure(e))
            }
        }

        override fun balance(day: String?, series: Boolean, onResult: (Result<EnergyBalanceInfo>) -> Unit) {
            try {
                StaticHelper.getDomoticz(app).getEnergyBalance(day, series, object : EnergyBalanceReceiver {
                    override fun onReceive(balance: EnergyBalanceInfo?) {
                        onResult(
                            if (balance != null) Result.success(balance)
                            else Result.failure(IllegalStateException("No energy balance"))
                        )
                    }

                    override fun onError(error: Exception?) = onResult(Result.failure(error ?: IllegalStateException()))
                })
            } catch (e: Exception) {
                onResult(Result.failure(e))
            }
        }
    }
}
