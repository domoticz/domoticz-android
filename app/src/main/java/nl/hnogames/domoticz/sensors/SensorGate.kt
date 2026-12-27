package nl.hnogames.domoticz.sensors

import nl.hnogames.domoticz.permissions.Feature
import nl.hnogames.domoticzapi.Containers.ServerInfo
import nl.hnogames.domoticzapi.Utils.ServerMatch
import java.util.Locale

/** Why a chosen sensor may not send now, the first which applies. The choice stays, and sending resumes by itself. */
enum class SensorBlock { CONSENT, PERMISSION, PRECISE, BACKGROUND, LOCATION_OFF, NOT_SECURE, ADDRESS_UNKNOWN, NOT_HOME, NO_HOME_WIFI, VPN }

/** What a sensor needs before its value may leave the phone. */
data class SensorNeeds(val location: Boolean = false, val feature: Feature? = null)

val PhoneSensor.needs: SensorNeeds get() = SensorNeeds(location, feature)

/** What the phone allows now. Nothing is allowed which was not said. */
data class PhoneFacts(
    val permission: Boolean = false,
    val precise: Boolean = false,
    val background: Boolean = false,
    val locationOn: Boolean = false,
)

data class GateFacts(val consent: Boolean, val phone: PhoneFacts, val address: AddressVerdict)

/** The one place which says whether a sensor may send. */
object SensorGate {
    /** The version of the location warning: raised when its text promises something else. */
    const val CONSENT_VERSION = 1

    fun block(needs: SensorNeeds, facts: GateFacts): SensorBlock? = when {
        needs.location && !facts.consent -> SensorBlock.CONSENT
        (needs.location || needs.feature != null) && !facts.phone.permission -> SensorBlock.PERMISSION
        !needs.location -> null
        !facts.phone.precise -> SensorBlock.PRECISE
        !facts.phone.background -> SensorBlock.BACKGROUND
        !facts.phone.locationOn -> SensorBlock.LOCATION_OFF
        facts.address == AddressVerdict.NOT_SECURE -> SensorBlock.NOT_SECURE
        facts.address == AddressVerdict.UNKNOWN -> SensorBlock.ADDRESS_UNKNOWN
        facts.address == AddressVerdict.NOT_HOME -> SensorBlock.NOT_HOME
        facts.address == AddressVerdict.NO_HOME_WIFI -> SensorBlock.NO_HOME_WIFI
        facts.address == AddressVerdict.VPN -> SensorBlock.VPN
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
            ServerMatch.find(servers, consent.serverId, consent.serverName) === target &&
            consent.hosts.containsAll(hosts(target))
}
