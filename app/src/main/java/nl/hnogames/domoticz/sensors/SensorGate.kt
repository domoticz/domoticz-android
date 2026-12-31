package nl.hnogames.domoticz.sensors

import nl.hnogames.domoticz.permissions.Feature
import nl.hnogames.domoticzapi.Containers.ServerInfo
import nl.hnogames.domoticzapi.Utils.ServerMatch
import java.util.Locale

/** Why a chosen sensor may not send now, the first which applies. The choice stays, and sending resumes by itself. */
enum class SensorBlock { CONSENT, PERMISSION, PRECISE, BACKGROUND, LOCATION_OFF, NOT_SECURE, ADDRESS_UNKNOWN, NOT_HOME, NO_HOME_WIFI, VPN,
    HEALTH_APP, HEALTH_CONSENT, HEALTH_PERMISSION, HEALTH_BACKGROUND,
}

/** What a sensor needs before its value may leave the phone. */
data class SensorNeeds(val location: Boolean = false, val feature: Feature? = null, val health: HealthKind? = null) {
    /** Needs a consent, and a safe address to go to. */
    val private: Boolean get() = location || health != null
}

val PhoneSensor.needs: SensorNeeds get() = SensorNeeds(location, feature, health)

/** What the phone allows now. Nothing is allowed which was not said. */
data class PhoneFacts(
    val permission: Boolean = false,
    val precise: Boolean = false,
    val background: Boolean = false,
    val locationOn: Boolean = false,
    /** Health Connect is there and up to date. */
    val healthApp: Boolean = false,
)

/** [consent] is the one which the needs ask for: to the location warning, or to that of the health group. */
data class GateFacts(val consent: Boolean, val phone: PhoneFacts, val address: AddressVerdict)

/** The one place which says whether a sensor may send. */
object SensorGate {
    /** The version of the location warning: raised when its text promises something else. */
    const val CONSENT_VERSION = 1

    fun block(needs: SensorNeeds, facts: GateFacts): SensorBlock? = when {
        needs.health != null -> health(facts) ?: address(facts.address)
        needs.private && !facts.consent -> SensorBlock.CONSENT
        (needs.private || needs.feature != null) && !facts.phone.permission -> SensorBlock.PERMISSION
        !needs.private -> null
        needs.location && !facts.phone.precise -> SensorBlock.PRECISE
        needs.location && !facts.phone.background -> SensorBlock.BACKGROUND
        needs.location && !facts.phone.locationOn -> SensorBlock.LOCATION_OFF
        else -> address(facts.address)
    }

    private fun health(facts: GateFacts): SensorBlock? = when {
        !facts.phone.healthApp -> SensorBlock.HEALTH_APP
        !facts.consent -> SensorBlock.HEALTH_CONSENT
        !facts.phone.permission -> SensorBlock.HEALTH_PERMISSION
        !facts.phone.background -> SensorBlock.HEALTH_BACKGROUND
        else -> null
    }

    private fun address(verdict: AddressVerdict): SensorBlock? = when {
        verdict == AddressVerdict.NOT_SECURE -> SensorBlock.NOT_SECURE
        verdict == AddressVerdict.UNKNOWN -> SensorBlock.ADDRESS_UNKNOWN
        verdict == AddressVerdict.NOT_HOME -> SensorBlock.NOT_HOME
        verdict == AddressVerdict.NO_HOME_WIFI -> SensorBlock.NO_HOME_WIFI
        verdict == AddressVerdict.VPN -> SensorBlock.VPN
        else -> null
    }

    /** The hosts with their ports which the app can send to for [server], whatever the scheme. */
    fun hosts(server: ServerInfo): Set<String> = listOfNotNull(
        server.remoteServerUrl?.let { it to server.remoteServerPort },
        server.localServerUrl?.takeIf { server.isLocalServerAddressDifferent || server.useOnlyLocal }
            ?.let { it to server.localServerPort },
    ).mapNotNull { (url, port) ->
        val host = url.trim().substringAfter("://").substringBefore('/').lowercase(Locale.ROOT)
        if (host.isEmpty()) null else "$host:${port.orEmpty().trim()}"
    }.toHashSet()

    /**
     * A consent counts for the server it was given for, at the hosts and ports it had then, and for the warning as it is now.
     */
    fun consented(consent: Consent?, target: ServerInfo, servers: List<ServerInfo>): Boolean =
        consent != null && consent.version >= CONSENT_VERSION &&
            boundTo(consent.serverId, consent.serverName, consent.hosts, target, servers)

    /** Whether what was agreed to for this server and these [hosts] still holds for [target]. */
    fun boundTo(
        serverId: String, serverName: String, hosts: Set<String>, target: ServerInfo, servers: List<ServerInfo>,
    ): Boolean = ServerMatch.find(servers, serverId, serverName) === target && hosts.containsAll(hosts(target))
}
