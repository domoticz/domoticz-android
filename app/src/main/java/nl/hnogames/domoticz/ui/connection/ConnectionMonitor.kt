package nl.hnogames.domoticz.ui.connection

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.os.Handler
import android.os.Looper
import nl.hnogames.domoticz.app.AppController
import nl.hnogames.domoticz.helpers.StaticHelper
import nl.hnogames.domoticzapi.Utils.RequestUtil

/** The one [ConnectionTracker] of the process. Everything runs on the main thread. */
object ConnectionMonitor {
    /** Longer than a request with its second try takes. */
    private const val GIVE_UP_MS = 15_000L

    private val main = Handler(Looper.getMainLooper())
    private var callback: ConnectivityManager.NetworkCallback? = null
    private val giveUp = Runnable { tracker.gaveUp() }

    private val tracker = ConnectionTracker(
        server = { StaticHelper.getServerUtil(AppController.getInstance()).activeServer?.serverName.orEmpty() },
        now = System::currentTimeMillis,
    )

    val state: ConnectionState get() = tracker.state

    /** Whether Domoticz cannot be reached, which the bar tells: nothing else needs to. */
    @JvmStatic
    fun tells(): Boolean = state.phase != ConnectionState.Phase.OK

    @JvmStatic
    fun install() {
        RequestUtil.connectionListener = RequestUtil.ConnectionListener { server, answered ->
            main.post { tracker.outcome(server, answered) }
        }
    }

    /** For the screen which shows the bar, while it is started. The network is only watched then. */
    fun watch(context: Context, onChange: () -> Unit, onReconnect: () -> Unit) {
        tracker.onChange = {
            main.removeCallbacks(giveUp)
            if (state.phase == ConnectionState.Phase.RECONNECTING) main.postDelayed(giveUp, GIVE_UP_MS)
            onChange()
            // Domoticz answers again without a new try: a list which stayed is still old
            if (state.phase == ConnectionState.Phase.OK && KeptList.pages.takeStale()) main.post(onReconnect)
        }
        tracker.onReconnect = {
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

    fun unwatch(context: Context) {
        callback?.let { context.getSystemService(ConnectivityManager::class.java)?.unregisterNetworkCallback(it) }
        callback = null
        tracker.onChange = null
        tracker.onReconnect = null
        KeptList.pages.onChange = null
        main.removeCallbacks(giveUp)
    }

    fun retry() = tracker.retry()

    fun listKept() = tracker.unreached()
}
