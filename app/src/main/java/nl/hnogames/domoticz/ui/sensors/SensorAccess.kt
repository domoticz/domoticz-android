package nl.hnogames.domoticz.ui.sensors

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.fragment.app.FragmentActivity
import nl.hnogames.domoticz.security.AppLock
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.permissions.Feature
import nl.hnogames.domoticz.permissions.PermissionGate
import nl.hnogames.domoticz.permissions.PermissionManager
import nl.hnogames.domoticz.permissions.PermissionRegistry
import nl.hnogames.domoticz.sensors.Consent
import nl.hnogames.domoticz.sensors.HealthConsent
import nl.hnogames.domoticz.sensors.HealthKind
import nl.hnogames.domoticz.sensors.source.HealthAccess
import nl.hnogames.domoticz.sensors.source.HealthAvailability
import nl.hnogames.domoticz.sensors.source.HealthConnect
import nl.hnogames.domoticz.sensors.PhoneFacts
import nl.hnogames.domoticz.sensors.PhoneSensor
import nl.hnogames.domoticz.sensors.SensorGate
import nl.hnogames.domoticz.sensors.SensorNeeds
import nl.hnogames.domoticz.sensors.SensorStore
import nl.hnogames.domoticz.sensors.SensorWorker
import nl.hnogames.domoticz.sensors.needs
import nl.hnogames.domoticz.ui.message.AppMessage
import nl.hnogames.domoticz.ui.message.AppMessages
import nl.hnogames.domoticz.ui.message.MessageKind
import nl.hnogames.domoticzapi.Containers.ServerInfo
import nl.hnogames.domoticzapi.Utils.ServerMatch
import nl.hnogames.domoticzapi.Utils.ServerUtil

/** What is still to be asked before a sensor goes on. */
enum class AskStep { WARNING, PERMISSION, NONE, HEALTH_APP, HEALTH_WARNING, HEALTH_PERMISSION }

/** For a health sensor: what Health Connect allows, and whether its group's warning was agreed to. */
class HealthAsk(val access: HealthAccess, val consented: Boolean)

/**
 * The warning comes first, then the permission. [usable] says whether a feature has all it needs. Without [health]
 * something is asked for a health sensor, as nothing is known.
 */
fun askStep(
    needs: SensorNeeds, consented: Boolean, health: HealthAsk? = null, usable: (Feature) -> Boolean,
): AskStep = when {
    needs.health != null -> when {
        health == null -> AskStep.HEALTH_PERMISSION
        health.access.availability != HealthAvailability.AVAILABLE -> AskStep.HEALTH_APP
        !health.consented -> AskStep.HEALTH_WARNING
        health.access.missing(needs.health).isNotEmpty() -> AskStep.HEALTH_PERMISSION
        else -> AskStep.NONE
    }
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
    /** Holds what Health Connect allows. */
    private val readings: SensorsViewModel,
    /** All is allowed now. With a sensor when one was waiting to go on. */
    private val allowed: (PhoneSensor?) -> Unit,
) {
    /** Waits for the answers; kept over a rotation. */
    private var pending: PhoneSensor? =
        saved?.getString(STATE_PENDING)?.let { id -> PhoneSensor.values().firstOrNull { it.id == id } }

    private val link = HealthConnect.link(activity)

    /** A tap which came before Health Connect had answered: asked again with the answer. */
    private var early: EarlyAsk? = null

    private class EarlyAsk(
        val sensor: PhoneSensor?, val needs: SensorNeeds, val server: ServerInfo, val servers: List<ServerInfo>,
    )

    // registered while the activity is created, as the result may arrive right after it was made again
    private val healthRequest =
        link?.let { activity.registerForActivityResult(it.permissionContract()) { granted -> healthAnswered(granted) } }

    /** What was asked from Health Connect, and whether reading was allowed before. */
    private var asked: Set<String> = saved?.getStringArray(STATE_ASKED).orEmpty().toSet()
    private var hadRead = saved?.getBoolean(STATE_HAD_READ) == true

    /** What the sensor being asked for reads: only its permission is asked. */
    private var kind: HealthKind? =
        saved?.getString(STATE_KIND)?.let { name -> HealthKind.values().firstOrNull { it.name == name } }

    fun listen() {
        readings.health.observe(activity) { access ->
            val tap = early?.takeIf { access != null } ?: return@observe
            early = null
            if (ask(tap.sensor, tap.needs, tap.server, tap.servers)) allowed(tap.sensor)
        }
        HealthWarningSheet.listen(activity.supportFragmentManager, activity) { agreed, id, name, group ->
            if (!agreed || group == null) {
                pending = null
                return@listen
            }
            val server = ServerMatch.find(ServerUtil(activity).serverList.orEmpty(), id, name)
            val hosts = server?.let(SensorGate::hosts).orEmpty()
            store.setHealthConsent(group, HealthConsent(HealthConsent.VERSION, id, name, System.currentTimeMillis(), hosts))
            // not known after the app was ended meanwhile: the next tap asks
            val access = readings.health.value
            val wanted = kind
            when {
                access == null || wanted == null -> {
                    pending = null
                    readings.loadHealth()
                }
                access.missing(wanted).isNotEmpty() -> requestHealth(access, wanted)
                else -> done()
            }
        }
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

    fun save(out: Bundle) {
        out.putString(STATE_PENDING, pending?.id)
        out.putStringArray(STATE_ASKED, asked.toTypedArray())
        out.putBoolean(STATE_HAD_READ, hadRead)
        out.putString(STATE_KIND, kind?.name)
    }

    /**
     * Asks what is still missing; [sensor] is the one which goes on after that, null for those chosen already. True
     * when nothing is to be asked. [server] is the one which the warning names.
     */
    fun ask(sensor: PhoneSensor?, needs: SensorNeeds, server: ServerInfo, servers: List<ServerInfo>): Boolean {
        early = null
        if (needs.feature?.let { PermissionGate.isAvailable(activity, it) } == false) {
            AppMessages.show(activity, R.string.sensors_status_unavailable)
            return false
        }
        val consented = SensorGate.consented(store.state()?.consent, server, servers)
        val group = needs.health?.group
        var access: HealthAccess? = null
        if (group != null) {
            access = readings.health.value
            // still being asked, which takes a moment only
            if (access == null) {
                early = EarlyAsk(sensor, needs, server, servers)
                readings.loadHealth()
                return false
            }
        }
        val health = access?.let {
            HealthAsk(it, group != null && store.state()?.healthConsented(group, server, servers) == true)
        }
        val step = askStep(needs, consented, health) { PermissionGate.isUsable(activity, it) }
        if (step == AskStep.NONE) return true
        pending = sensor
        kind = needs.health
        when (step) {
            AskStep.WARNING -> LocationWarningSheet.show(
                activity.supportFragmentManager, server.serverUniqueId, server.serverName.orEmpty(),
            )
            AskStep.HEALTH_WARNING -> HealthWarningSheet.show(
                activity.supportFragmentManager, server.serverUniqueId, server.serverName.orEmpty(), group!!,
            )
            AskStep.HEALTH_PERMISSION -> requestHealth(access!!, needs.health!!)
            AskStep.HEALTH_APP -> {
                pending = null
                healthStore()
            }
            else -> needs.feature?.let { manager.request(it) }
        }
        return false
    }

    private fun requestHealth(access: HealthAccess, kind: HealthKind) {
        asked = access.missing(kind)
        hadRead = access.read(kind)
        try {
            healthRequest?.let {
                it.launch(asked)
                // from Android 14 this is a permission request, which the app lock does not see by itself
                AppLock.tripStarted()
            }
        } catch (e: ActivityNotFoundException) {
            pending = null
        }
    }

    private fun healthAnswered(granted: Set<String>) {
        // it can come without a screen having opened
        AppLock.tripAnswered()
        val read = hadRead || kind?.permission in granted
        val refused = !read || asked.none { it in granted }
        readings.expire()
        readings.expireHealth()
        if (read) done() else pending = null
        // after two refusals Health Connect shows its question no more
        if (refused) {
            offer(R.string.sensors_health_refused_offer, R.string.sensors_health_open) { link?.settings() }
        }
    }

    /** Offers the store page of Health Connect. */
    fun healthStore() = offer(R.string.sensors_health_app, R.string.sensors_health_get) {
        Intent(Intent.ACTION_VIEW, Uri.parse(HEALTH_STORE))
    }

    private fun offer(text: Int, label: Int, intent: () -> Intent?) = AppMessages.offer(
        activity.findViewById(R.id.coordinatorLayout),
        AppMessage(
            activity.getString(text), MessageKind.INFO, true, activity.getString(label),
            Runnable {
                try {
                    intent()?.let(activity::startActivity)
                } catch (e: ActivityNotFoundException) {
                    // a device without that page
                }
            },
        ),
    )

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
        private const val STATE_ASKED = "health_asked"
        private const val STATE_HAD_READ = "health_had_read"
        private const val STATE_KIND = "health_kind"
        private const val HEALTH_STORE =
            "market://details?id=com.google.android.apps.healthdata&url=healthconnect%3A%2F%2Fonboarding"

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
