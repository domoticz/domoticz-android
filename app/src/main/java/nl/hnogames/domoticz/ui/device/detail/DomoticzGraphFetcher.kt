package nl.hnogames.domoticz.ui.device.detail

import android.app.Application
import android.os.Handler
import android.os.Looper
import nl.hnogames.domoticz.helpers.StaticHelper
import nl.hnogames.domoticz.ui.device.spark.FetchOutcome
import nl.hnogames.domoticzapi.Containers.GraphPointInfo
import nl.hnogames.domoticzapi.Interfaces.GraphDataReceiver

/**
 * `Domoticz.getGraphData(idx, range, sensor)` as a [GraphFetcher], shared by the detail sheet and the energy screen;
 * made on the main thread, as Volley and [StaticHelper] expect.
 */
internal class DomoticzGraphFetcher(private val app: Application) : GraphFetcher {
    private val main = Handler(Looper.getMainLooper())

    override fun fetch(key: GraphKey, onResult: (FetchOutcome) -> Unit) {
        main.post {
            try {
                // the active server may have changed since the sheet asked: do not read another server's graph
                if (StaticHelper.getServerUtil(app).activeServer.serverUniqueId != key.serverKey) {
                    onResult(FetchOutcome.Dropped)
                    return@post
                }
                StaticHelper.getDomoticz(app).getGraphData(key.idx, key.requestRange, key.sensor, object : GraphDataReceiver {
                    override fun onReceive(mGraphList: java.util.ArrayList<GraphPointInfo>?) {
                        onResult(
                            try {
                                FetchOutcome.Rows(GraphRows.rows(mGraphList))
                            } catch (e: Exception) {
                                FetchOutcome.Failed(false)
                            }
                        )
                    }

                    override fun onError(error: Exception?) {
                        onResult(FetchOutcome.Failed(error is NullPointerException))
                    }
                })
            } catch (e: Exception) {
                onResult(FetchOutcome.Failed(false))
            }
        }
    }
}
