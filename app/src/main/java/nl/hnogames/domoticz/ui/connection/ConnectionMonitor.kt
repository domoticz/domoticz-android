package nl.hnogames.domoticz.ui.connection

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.os.Handler
import android.os.Looper
import nl.hnogames.domoticz.app.AppController
import nl.hnogames.domoticz.helpers.StaticHelper
import nl.hnogames.domoticzapi.Containers.ServerInfo
import nl.hnogames.domoticzapi.Utils.RequestUtil

/** The one [ConnectionTracker] of the process. Everything runs on the main thread. */
object ConnectionMonitor {
    /** Longer than a request with its second try takes. */
    private const val GIVE_UP_MS = 15_000L

    private val main = Handler(Looper.getMainLooper())
    private var callback: ConnectivityManager.NetworkCallback? = null
    private var reload: (() -> Unit)? = null
    private val timedOut: Runnable = Runnable { tracker.gaveUp() }

    private val tracker: ConnectionTracker = ConnectionTracker(
        server = { activeServer()?.serverName.orEmpty() },
        now = System::currentTimeMillis,
        address = { activeServer()?.let(::addressOf).orEmpty() },
        giveUp = { start ->
            main.removeCallbacks(timedOut)
            if (start) main.postDelayed(timedOut, GIVE_UP_MS)
        },
    )

    private fun activeServer() = StaticHelper.getServerUtil(AppController.getInstance()).activeServer

    val state: ConnectionState get() = tracker.state

    /** Whether Domoticz cannot be reached, which the bar tells: nothing else needs to. */
    @JvmStatic
    fun tells(): Boolean = state.phase != ConnectionState.Phase.OK

    @JvmStatic
    fun install() {
        RequestUtil.connectionListener = RequestUtil.ConnectionListener { server, answered, sentAt ->
            main.post { tracker.outcome(server, answered, sentAt) }
        }
    }

    /** For the screen which shows the bar, while it is started. The network is only watched then. */
    fun watch(context: Context, onChange: () -> Unit, onReconnect: () -> Unit) {
        reload = onReconnect
        tracker.watch(context, {
            onChange()
            // Domoticz answers again without a new try: a list which stayed is still old
            if (state.phase == ConnectionState.Phase.OK && KeptList.pages.takeStale()) main.post(onReconnect)
        }) {
            KeptList.pages.reloading()
            onReconnect()
        }
        // posted: a page is told of before it is resumed
        KeptList.pages.onChange = { main.post(onChange) }
        tracker.follow()
        val connectivity = context.getSystemService(ConnectivityManager::class.java) ?: return
        if (callback != null) return
        // no callback comes while there is no network at all
        if (connectivity.activeNetwork == null) tracker.network(false)
        callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                main.post { if (callback === this) tracker.network(true) }
            }

            override fun onLost(network: Network) {
                main.post { if (callback === this) tracker.network(false) }
            }
        }.also { connectivity.registerDefaultNetworkCallback(it) }
        onChange()
    }

    /** Nothing for a screen which another one took over from, as when a second one starts before the first stops. */
    fun unwatch(context: Context) {
        if (!tracker.unwatch(context)) return
        callback?.let { context.getSystemService(ConnectivityManager::class.java)?.unregisterNetworkCallback(it) }
        callback = null
        KeptList.pages.onChange = null
        reload = null
    }

    /** Also for a list which is still old while Domoticz answers again: it is loaded anew. */
    fun retry() {
        if (state.phase == ConnectionState.Phase.OK && KeptList.pages.staleInView()) reload?.invoke()
        else tracker.retry()
    }

    fun listKept() = tracker.unreached()

    /** Where the server is, to tell an edited one from the one before. Only compared. */
    private fun addressOf(server: ServerInfo): String = listOf(
        server.remoteServerUrl, server.remoteServerPort, server.remoteServerDirectory, server.remoteServerSecure,
        server.getIsLocalServerAddressDifferent(),
        server.localServerUrl, server.localServerPort, server.localServerDirectory, server.localServerSecure,
    ).joinToString("\n")
}
