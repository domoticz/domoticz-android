package nl.hnogames.domoticz.ui.servers

import android.content.Context
import android.preference.PreferenceManager
import com.android.volley.RequestQueue
import nl.hnogames.domoticz.app.AppController
import nl.hnogames.domoticz.helpers.StaticHelper
import nl.hnogames.domoticz.permissions.Feature
import nl.hnogames.domoticz.permissions.LocalNetwork
import nl.hnogames.domoticz.permissions.PermissionGate
import nl.hnogames.domoticzapi.Containers.DevicesInfo
import nl.hnogames.domoticzapi.Containers.LoginInfo
import nl.hnogames.domoticzapi.Containers.ServerInfo
import nl.hnogames.domoticzapi.Containers.VersionInfo
import nl.hnogames.domoticzapi.Domoticz
import nl.hnogames.domoticzapi.Interfaces.DevicesReceiver
import nl.hnogames.domoticzapi.Interfaces.LoginReceiver
import nl.hnogames.domoticzapi.Interfaces.VersionReceiver
import nl.hnogames.domoticzapi.Utils.SessionUtil
import nl.hnogames.domoticzapi.Utils.SignInNeededException
import nl.hnogames.domoticzapi.Utils.TwoFactor

/**
 * Tries the address of a server form without saving it or touching the active server. It only reads, over the app's
 * request queue, so certificates are asked about as everywhere else. Use from the main thread.
 *
 * [Domoticz.BasicAuthDetected] is global: it is put back after a test, and a request made elsewhere during one may see
 * the changed value and then recovers through its own retry. A request that waits for a certificate answer keeps
 * waiting after a cancel.
 */
class ConnectionTester(
    context: Context,
    private val queue: RequestQueue = AppController.getInstance().requestQueue,
) {
    private val context = context.applicationContext
    private var running: ConnectionTestRun? = null

    /** The session of the last test which a code signed in, with what it was for. Only in memory. */
    private var signedIn: Pair<ServerInfo, String>? = null

    /** Cancels a test that still runs: to test both addresses, start the second from the result of the first. */
    fun test(
        draft: ServerDraft, stored: ServerInfo?, tested: TestedAddress, code: String?,
        onResult: (ConnectionTestResult) -> Unit,
    ) {
        cancel()
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        // what a test left behind when the process died
        SessionUtil.removeSessions(prefs, SCOPE)
        // its own scope per test: a late reply of a cancelled one cannot log this one in
        val scope = "${SCOPE}_${System.nanoTime()}"
        val server = testServer(draft, stored, tested, scope)
        val basicAuth = Domoticz.BasicAuthDetected
        Domoticz.BasicAuthDetected = false
        val cleanup = {
            SessionUtil.removeSession(prefs, scope)
            SessionUtil.removeSession(prefs, SessionUtil.serverScope(scope))
        }
        val restore = { Domoticz.BasicAuthDetected = basicAuth }
        val run = ConnectionTestRun(Client(server, scope, code), cleanup, restore, onResult)
        // set before the start: a test can end at once, and its result may start the next one
        running = run
        run.start()
    }

    /** Gives [saved] the session of the test, so that it does not ask for a second code. */
    fun handOver(saved: ServerInfo) {
        val (tested, cookie) = signedIn ?: return
        if (!sameSignIn(tested, saved)) return
        signedIn = null
        val name = saved.serverName ?: return
        SessionUtil(context, SessionUtil.serverScope(name)).apply {
            putSessionCookie(cookie)
            setSecondFactor(name, TwoFactor.State.SESSION)
        }
        if (StaticHelper.getServerUtil(context).activeServer?.serverName == name) {
            SessionUtil(context).putSessionCookie(cookie)
        }
    }

    fun cancel() {
        running?.cancel()
        running = null
    }

    private inner class Client(
        private val server: ServerInfo, private val scope: String, private val code: String?,
    ) : ConnectionTestClient {
        private val domoticz by lazy {
            // not from the cache and not joined to another login's request
            Domoticz(context, queue, server, scope).apply { setFreshRequests(true) }
        }

        override fun blocked(done: (Boolean) -> Unit) {
            if (PermissionGate.isUsable(context, Feature.LOCAL_NETWORK)) done(false)
            else LocalNetwork.usesLocalNetworkAsync(server) { done(it) }
        }

        override fun login(done: (TestLogin) -> Unit) {
            if (code == null) domoticz.checkLogin(object : LoginReceiver {
                override fun OnReceive(mLoginInfo: LoginInfo?) = done(TestLogin.DONE)

                // for any other error the reads that follow tell what is wrong
                override fun onError(error: Exception?) =
                    done(if (error is SignInNeededException) TestLogin.CODE_NEEDED else TestLogin.DONE)
            }) else domoticz.signIn(code) { result ->
                val cookie = domoticz.sessionUtil.sessionCookie
                if (result == TwoFactor.CodeResult.SIGNED_IN && cookie.isNotEmpty()) signedIn = server to cookie
                done(if (result == TwoFactor.CodeResult.WRONG) TestLogin.CODE_WRONG else TestLogin.DONE)
            }
        }

        override fun version(done: (String?, Exception?) -> Unit) = domoticz.getServerVersion(object : VersionReceiver {
            override fun onReceiveVersion(version: VersionInfo?) = done(version?.version, null)
            override fun onError(error: Exception?) = done(null, error ?: Exception())
        })

        override fun devices(done: (Int, Exception?) -> Unit) = domoticz.getDevices(object : DevicesReceiver {
            override fun onReceiveDevices(mDevicesInfo: ArrayList<DevicesInfo>?) = done(mDevicesInfo?.size ?: 0, null)
            override fun onReceiveDevice(mDevicesInfo: DevicesInfo?) = Unit
            override fun onError(error: Exception?) = done(0, error ?: Exception())
        }, 0, null)
    }

    private companion object {
        const val SCOPE = "setup_test"
    }
}
