package nl.hnogames.domoticz.ui.servers

import androidx.annotation.StringRes
import nl.hnogames.domoticz.R
import nl.hnogames.domoticzapi.Utils.ServerUtil

/** Message for a refused server list operation. */
@StringRes
fun errorMessage(result: ServerUtil.Result): Int = when (result) {
    ServerUtil.Result.DUPLICATE_NAME -> R.string.server_must_be_unique
    ServerUtil.Result.LAST_SERVER -> R.string.remove_last_server
    ServerUtil.Result.ACTIVE_SERVER -> R.string.server_active_cannot_disable
    ServerUtil.Result.NOT_FOUND -> R.string.server_no_longer_exists
    else -> R.string.server_list_damaged
}
