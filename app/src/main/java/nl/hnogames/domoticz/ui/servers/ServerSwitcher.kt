package nl.hnogames.domoticz.ui.servers

import android.content.Context
import nl.hnogames.domoticz.helpers.StaticHelper
import nl.hnogames.domoticz.widgets.WidgetUpdateHelper
import nl.hnogames.domoticzapi.Containers.ServerInfo

/** Makes a server the one in use. The screen that called reloads itself. */
object ServerSwitcher {
    @JvmStatic
    fun switchTo(context: Context, server: ServerInfo) {
        StaticHelper.getServerUtil(context).setActiveServer(server)
        // widgets without a pinned server follow the active server: forced, so the redraw throttle cannot skip it
        WidgetUpdateHelper.requestImmediateReload(context.applicationContext)
        StaticHelper.getDomoticz(context).sessionUtil.clearSessionCookie()
    }
}
