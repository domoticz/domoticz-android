package nl.hnogames.domoticz.triggers

/**
 * The id an entry's last run is stored under. Most kinds use the entry id as is. A beacon's UUID is shared by every beacon of
 * a set, so its id also holds major and minor. Records stored under the UUID alone (older versions) are simply not found.
 */
object TriggerRunId {
    @JvmStatic
    fun beacon(uuid: String?, major: Int, minor: Int): String? = if (uuid == null) null else "$uuid|$major|$minor"
}
