package nl.hnogames.domoticz.ui.device.history

import android.content.Context
import androidx.fragment.app.FragmentActivity
import nl.hnogames.domoticz.MainActivity
import nl.hnogames.domoticz.PlanActivity
import nl.hnogames.domoticz.helpers.StaticHelper
import nl.hnogames.domoticzapi.Domoticz

/** The rights of the current user as the dashboard pages find them; see [TimerTogglePolicy.allowed] for what they allow. */
object UserRights {
    /** The rights of the current user in the config of the page's [activity]; null when unknown (no config yet, user not listed). */
    @JvmStatic
    fun current(activity: FragmentActivity?, context: Context): Int? = runCatching {
        val config = when (activity) {
            is MainActivity -> activity.config
            is PlanActivity -> activity.config
            else -> null
        }
        val user = StaticHelper.getDomoticz(context).getUserCredentials(Domoticz.Authentication.USERNAME)
        TimerTogglePolicy.rightsOf(config, user)
    }.getOrNull()
}
