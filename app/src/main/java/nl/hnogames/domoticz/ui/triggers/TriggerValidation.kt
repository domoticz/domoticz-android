package nl.hnogames.domoticz.ui.triggers

/** Pure checks of a new or edited trigger entry. */
object TriggerValidation {
    /**
     * True when [name] is already the name of another beacon in [existingNames]. The name is the id of the beacon region the
     * scanner monitors, so two beacons with one name would be one region. Compared exactly after trimming; blank never counts.
     * When editing an entry, leave its own name out of [existingNames].
     */
    fun isDuplicateBeaconName(existingNames: List<String?>, name: String?): Boolean {
        val n = name?.trim()
        if (n.isNullOrEmpty()) return false
        return existingNames.any { it != null && it.trim() == n }
    }
}
