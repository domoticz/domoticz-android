package nl.hnogames.domoticz.app

import androidx.lifecycle.ViewModel
import nl.hnogames.domoticz.ui.connection.StartUp
import nl.hnogames.domoticz.utils.SettingsSnapshot
import nl.hnogames.domoticzapi.Containers.ConfigInfo

/**
 * State of MainActivity that must survive a configuration change (rotation) without reloading the
 * server config, and the settings snapshot taken before Settings opened (MainActivity can be
 * recreated while Settings is on top). Not kept over process death: the page name is saved in the
 * instance state instead.
 */
class MainStateViewModel : ViewModel() {
    var config: ConfigInfo? = null
    /** Startup security was asked and not passed yet: a rotation must not skip it. */
    @Volatile var authPending: Boolean = false
    /** The start-up, which may not be finished yet. */
    val startUp = StartUp()
    var settingsSnapshot: SettingsSnapshot? = null
}
