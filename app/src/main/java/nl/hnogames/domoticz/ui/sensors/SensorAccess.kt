package nl.hnogames.domoticz.ui.sensors

import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import androidx.fragment.app.FragmentActivity
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.permissions.Feature
import nl.hnogames.domoticz.permissions.PermissionGate
import nl.hnogames.domoticz.permissions.PermissionManager
import nl.hnogames.domoticz.permissions.PermissionRegistry
import nl.hnogames.domoticz.sensors.Consent
import nl.hnogames.domoticz.sensors.PhoneFacts
import nl.hnogames.domoticz.sensors.PhoneSensor
import nl.hnogames.domoticz.sensors.SensorGate
import nl.hnogames.domoticz.sensors.SensorNeeds
import nl.hnogames.domoticz.sensors.SensorStore
import nl.hnogames.domoticz.sensors.SensorWorker
import nl.hnogames.domoticz.sensors.needs
import nl.hnogames.domoticz.ui.message.AppMessages
import nl.hnogames.domoticzapi.Containers.ServerInfo
import nl.hnogames.domoticzapi.Utils.ServerMatch
import nl.hnogames.domoticzapi.Utils.ServerUtil

/** What is still to be asked before a sensor goes on. */
enum class AskStep { WARNING, PERMISSION, NONE }

/** The warning comes first, then the permission. [usable] says whether a feature has all it needs. */
fun askStep(needs: SensorNeeds, consented: Boolean, usable: (Feature) -> Boolean): AskStep = when {
    needs.location && !consented -> AskStep.WARNING
    needs.feature?.let { !usable(it) } == true -> AskStep.PERMISSION
    else -> AskStep.NONE
}

/** The warning and the permission, for the sensors page and a sensor's own page. */
class SensorAccess(
    private val activity: FragmentActivity,
    private val store: SensorStore,
    /** The activity's only manager; it passes the results of other features than its own to [permission]. */
    private val manager: PermissionManager,
    saved: Bundle?,
    /** All is allowed now. With a sensor when one was waiting to go on. */
    private val allowed: (PhoneSensor?) -> Unit,
) {
    /** Waits for the answers; kept over a rotation. */
    private var pending: PhoneSensor? =
        saved?.getString(STATE_PENDING)?.let { id -> PhoneSensor.values().firstOrNull { it.id == id } }

    fun listen() {
        LocationWarningSheet.listen(activity.supportFragmentManager, activity) { agreed, id, name ->
            if (!agreed) {
                pending = null
                return@listen
            }
            val server = ServerMatch.find(ServerUtil(activity).serverList.orEmpty(), id, name)
            val hosts = server?.let(SensorGate::hosts).orEmpty()
            store.setConsent(Consent(SensorGate.CONSENT_VERSION, id, name, System.currentTimeMillis(), hosts))
            val feature = (pending?.needs ?: LOCATION).feature
            if (feature != null && !PermissionGate.isUsable(activity, feature)) {
                manager.request(feature, explained = true)
            } else {
                done()
            }
        }
    }

    fun save(out: Bundle) = out.putString(STATE_PENDING, pending?.id)

    /**
     * Asks what is still missing; [sensor] is the one which goes on after that, null for those chosen already. True
     * when nothing is to be asked. [server] is the one which the warning names.
     */
    fun ask(sensor: PhoneSensor?, needs: SensorNeeds, server: ServerInfo, servers: List<ServerInfo>): Boolean {
        if (needs.feature?.let { PermissionGate.isAvailable(activity, it) } == false) {
            AppMessages.show(activity, R.string.sensors_status_unavailable)
            return false
        }
        val consented = SensorGate.consented(store.state()?.consent, server, servers)
        val step = askStep(needs, consented) { PermissionGate.isUsable(activity, it) }
        if (step == AskStep.NONE) return true
        pending = sensor
        if (step == AskStep.WARNING) {
            LocationWarningSheet.show(activity.supportFragmentManager, server.serverUniqueId, server.serverName.orEmpty())
        } else {
            needs.feature?.let { manager.request(it) }
        }
        return false
    }

    fun permission(granted: Boolean) {
        if (granted) done() else pending = null
    }

    private fun done() {
        val sensor = pending
        pending = null
        allowed(sensor)
    }

    fun locationSettings() {
        try {
            activity.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
        } catch (e: ActivityNotFoundException) {
            // a device without that page
        }
    }

    companion object {
        private const val STATE_PENDING = "pending_sensor"

        /** For what is asked for the location sensors as a whole. */
        val LOCATION = SensorNeeds(location = true, feature = Feature.SENSOR_LOCATION)

        /**
         * The facts as the page tells them: any location access counts as the permission, so that approximate only and
         * a missing "all the time" are told apart.
         */
        fun facts(activity: FragmentActivity, needs: SensorNeeds): PhoneFacts {
            val facts = SensorWorker.phoneFacts(activity, needs)
            if (!needs.location) return facts
            val any = PermissionGate.isGranted(activity, PermissionRegistry.FINE) ||
                PermissionGate.isGranted(activity, PermissionRegistry.COARSE)
            return facts.copy(permission = any)
        }
    }
}
