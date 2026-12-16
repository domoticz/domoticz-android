package nl.hnogames.domoticz.ui.energy

import android.app.Application
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import nl.hnogames.domoticz.helpers.StaticHelper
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

    private val loader = EnergyLoader(
        DomoticzEnergySource(app),
        EnergyFormat(Locale.getDefault()),
        { SystemClock.elapsedRealtime() },
        { _state.value = it },
    )

    /** Loads when there is no data yet. */
    fun start() = loader.start()

    /** Pull to refresh: everything. */
    fun refresh() = loader.refresh()

    /** The auto-refresh timer: devices, and the balance once a minute. */
    fun tick() = loader.tick()

    /** Shows a day of the balance ("yyyy-MM-dd"), null for today. */
    fun selectDay(day: String?) = loader.selectDay(day)

    override fun onCleared() = loader.close()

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
