package nl.hnogames.domoticz.ui.device.detail

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import nl.hnogames.domoticz.helpers.StaticHelper
import nl.hnogames.domoticz.ui.device.history.AndroidHistorySource
import java.time.ZoneId

/** Holds the [HistoryPreviewStore] of one detail sheet: it survives a rotation and is closed when the sheet is gone for good. */
class DetailHistoryViewModel(app: Application) : AndroidViewModel(app) {
    val store = HistoryPreviewStore(
        AndroidHistorySource(app),
        { runCatching { StaticHelper.getServerUtil(app).activeServer.serverUniqueId }.getOrNull().orEmpty() },
        ZoneId.systemDefault()
    )

    override fun onCleared() {
        store.close()
    }
}
