package nl.hnogames.domoticz.utils

import android.content.Context
import android.view.View
import android.widget.TextView
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.helpers.StaticHelper
import nl.hnogames.domoticz.ui.device.history.TimerTogglePolicy
import nl.hnogames.domoticzapi.Containers.LoginInfo
import nl.hnogames.domoticzapi.Domoticz
import nl.hnogames.domoticzapi.Interfaces.LoginReceiver

/** Asks what [AdminAccess] needs to know and shows its outcome in the banner of the page. */
object AdminRightsCheck {
    fun interface Result {
        fun onState(state: AdminAccess.State)
    }

    @JvmStatic
    fun run(context: Context, result: Result) {
        val domoticz = StaticHelper.getDomoticz(context)
        val username = domoticz.getUserCredentials(Domoticz.Authentication.USERNAME)
        val password = domoticz.getUserCredentials(Domoticz.Authentication.PASSWORD)
        val unreadable = StaticHelper.getServerUtil(context).activeServer.hasUnreadableLogin()
        if (!AdminAccess.usesLogin(username, password, unreadable)) {
            result.onState(AdminAccess.State.FULL)
            return
        }

        fun finish(server: Int?) {
            val saved = runCatching {
                val config = StaticHelper.getServerUtil(context).activeServer.getConfigInfo(context)
                TimerTogglePolicy.rightsOf(config, username)
            }.getOrNull()
            result.onState(AdminAccess.decide(true, server, saved))
        }

        fun ask(answer: (Int?) -> Unit) {
            domoticz.getUserAuthenticationRights(object : LoginReceiver {
                override fun OnReceive(info: LoginInfo?) = answer(AdminAccess.rightsIn(info?.json))

                override fun onError(error: Exception?) = answer(null)
            })
        }

        ask { first ->
            if (first != null || unreadable) {
                // without the password there is nothing to log in with
                finish(first)
            } else {
                // No session yet: log in, as the main screen does, and ask again
                domoticz.checkLogin(object : LoginReceiver {
                    override fun OnReceive(info: LoginInfo?) = ask(::finish)

                    override fun onError(error: Exception?) = finish(null)
                })
            }
        }
    }

    /** Explains a read-only page, with a retry while the rights are unknown. */
    @JvmStatic
    fun showBanner(page: View, state: AdminAccess.State, retry: Runnable) {
        val banner = page.findViewById<View>(R.id.rightsBanner) ?: return
        banner.visibility = if (state == AdminAccess.State.FULL) View.GONE else View.VISIBLE
        page.findViewById<TextView>(R.id.rightsText).setText(
            if (state == AdminAccess.State.UNKNOWN) R.string.rights_unknown else R.string.rights_read_only
        )
        page.findViewById<View>(R.id.rightsRetry).apply {
            visibility = if (state == AdminAccess.State.UNKNOWN) View.VISIBLE else View.GONE
            setOnClickListener { retry.run() }
        }
    }
}
