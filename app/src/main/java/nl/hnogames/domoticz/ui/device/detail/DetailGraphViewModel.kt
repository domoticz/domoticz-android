package nl.hnogames.domoticz.ui.device.detail

import android.app.Application
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import nl.hnogames.domoticz.helpers.StaticHelper

/** Holds the [GraphStore] of one detail sheet: it survives a rotation and is closed when the sheet is gone for good. */
class DetailGraphViewModel(app: Application) : AndroidViewModel(app) {
    val store = GraphStore(
        DomoticzGraphFetcher(app),
        { SystemClock.elapsedRealtime() },
        { runCatching { StaticHelper.getServerUtil(app).activeServer.serverUniqueId }.getOrNull().orEmpty() }
    )

    override fun onCleared() {
        store.close()
    }
}
