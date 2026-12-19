package nl.hnogames.domoticz.ui.triggers

import com.google.android.gms.maps.model.LatLng

/**
 * Identity of a stored entry: its id and which occurrence of that id it is in the list (old saves may hold duplicate ids; ids may be null).
 * For a geofence the id is the int id as text.
 */
data class TriggerKey(val id: String?, val occurrence: Int = 0)

/** Geofence radius rules, in metres. */
object TriggerRadius {
    const val MIN = 50
    const val MAX = 10000
    const val DEFAULT = 400
    val RANGE = MIN..MAX
}

/**
 * What the edit screen holds for one trigger entry, whatever its kind. [detail] is the read-only line shown under the name.
 * [radius] and [latLng] are only used by a geofence. [deviceIdx] 0 or less means no device is linked.
 */
data class TriggerDraft(
    val key: TriggerKey,
    val name: String = "",
    val detail: String = "",
    val deviceIdx: Int = 0,
    val deviceName: String = "",
    val isSceneOrGroup: Boolean = false,
    val value: String? = null,
    val password: String = "",
    val enabled: Boolean = false,
    val serverId: String? = null,
    val serverName: String? = null,
    val radius: Int? = null,
    val latLng: LatLng? = null,
    /** The id the last run of this entry is stored under (see TriggerRunId); the key id unless the kind needs more. */
    val runId: String? = key.id,
) {
    val hasDevice: Boolean get() = deviceIdx > 0

    /** Never prints the password. */
    override fun toString(): String =
        "TriggerDraft(key=$key, name=$name, detail=$detail, deviceIdx=$deviceIdx, deviceName=$deviceName, isSceneOrGroup=$isSceneOrGroup, " +
            "value=$value, password=${if (password.isEmpty()) "" else "***"}, enabled=$enabled, serverId=$serverId, serverName=$serverName, " +
            "radius=$radius, latLng=$latLng)"
}
