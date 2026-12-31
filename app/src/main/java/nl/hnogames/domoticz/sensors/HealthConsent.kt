package nl.hnogames.domoticz.sensors

import nl.hnogames.domoticzapi.Containers.ServerInfo

/**
 * The user's yes to the health warning of one [HealthGroup], for one server. It is kept apart from the location
 * [Consent]: a yes to one is no yes to the other.
 */
data class HealthConsent(
    val version: Int, val serverId: String, val serverName: String, val time: Long,
    /** The server's hosts as they were when the warning was agreed to. */
    val hosts: Set<String> = emptySet(),
) {
    /** Counts for the server it was given for, at the hosts and ports it had then, and for the warning as it is now. */
    fun countsFor(target: ServerInfo, servers: List<ServerInfo>): Boolean =
        version >= VERSION && SensorGate.boundTo(serverId, serverName, hosts, target, servers)

    override fun toString() = "HealthConsent"

    companion object {
        /** HEALTH_CONSENT_VERSION, the version of the health warning: raised when its text promises something else. */
        const val VERSION = 2
    }
}
