package nl.hnogames.domoticz.sensors

/** What the user agrees to at once. [id] is stored and may not change. */
enum class HealthGroup(val id: String) {
    ACTIVITY("activity"), SLEEP("sleep"), BODY("body"), MEDICAL("medical")
}
