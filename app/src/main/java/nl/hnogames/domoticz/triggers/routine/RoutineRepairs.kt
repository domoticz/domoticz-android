package nl.hnogames.domoticz.triggers.routine

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import nl.hnogames.domoticz.triggers.TriggerKind

/** Where a repair item comes from. */
internal enum class RepairOrigin { MIGRATION, IMPORT, RUN }

/** A [MigrationRepair] as it is kept until the user dismisses it. It never holds a code, an id or an address. */
internal data class StoredRepair(
    val kind: TriggerKind?,
    val position: Int,
    val problem: RepairProblem,
    val name: String?,
    val origin: RepairOrigin,
) {
    override fun toString() = "StoredRepair($kind, $position, $problem, $origin)"
}

/**
 * The repair items under their own key, as a JSON array. The key is never exported or imported. Items this version
 * cannot read stay stored.
 */
object RoutineRepairs {
    const val KEY = "routine_repairs"

    private val ADDRESS = Regex("([0-9a-f]{2}[:-]){5}[0-9a-f]{2}", RegexOption.IGNORE_CASE)

    /** A key that belongs to this device alone. */
    @JvmStatic
    fun isPrivateKey(key: String?): Boolean =
        key == KEY || key == RoutineUpgrade.MARKER || key == WifiMemories.KEY || key == WifiMemories.CODES_KEY ||
            key == RoutineFresh.KEY

    internal fun read(raw: String?): List<StoredRepair> = array(raw)?.mapNotNull { item(it) }.orEmpty()

    /**
     * What to store so that [repairs] are kept next to what [raw] holds; empty when nothing is to be written. A value
     * that cannot be read is backed up.
     */
    internal fun add(raw: String?, repairs: List<MigrationRepair>, origin: RepairOrigin): Map<String, String> {
        val stored = array(raw)
        val next = stored?.deepCopy() ?: JsonArray()
        val there = read(raw).toHashSet()
        for (repair in repairs) {
            val item = StoredRepair(repair.kind, repair.position, repair.problem, safeName(repair), origin)
            if (there.add(item)) next.add(json(item))
        }
        if (next.size() == (stored?.size() ?: 0)) return emptyMap()
        val values = LinkedHashMap<String, String>()
        if (stored == null && !raw.isNullOrBlank()) values[RoutineStore.backupKey(KEY)] = raw
        values[KEY] = next.toString()
        return values
    }

    /** [raw] without [repair]; null when it does not hold it. */
    internal fun without(raw: String?, repair: StoredRepair): String? {
        val stored = array(raw) ?: return null
        val left = JsonArray()
        stored.filter { item(it) != repair }.forEach { left.add(it) }
        return left.toString().takeIf { left.size() != stored.size() }
    }

    /** The name of a Wi-Fi entry is often the network name, and a device can be named by its address. */
    private fun safeName(repair: MigrationRepair) =
        repair.name?.takeUnless { repair.kind == TriggerKind.WIFI || ADDRESS.containsMatchIn(it) }

    private fun array(raw: String?): JsonArray? =
        raw?.let { runCatching { JsonParser.parseString(it).asJsonArray }.getOrNull() }

    private fun item(element: JsonElement): StoredRepair? {
        val o = element.takeIf { it.isJsonObject }?.asJsonObject ?: return null
        val problem = RepairProblem.values().firstOrNull { it.name == RoutineJson.stringOrNull(o.get("problem")) }
        val origin = RepairOrigin.values().firstOrNull { it.name == RoutineJson.stringOrNull(o.get("origin")) }
        val position = RoutineJson.intOrNull(o.get("position"))
        if (problem == null || origin == null || position == null) return null
        val kind = RoutineJson.stringOrNull(o.get("kind"))
        return StoredRepair(
            TriggerKind.values().firstOrNull { it.name == kind }, position, problem,
            RoutineJson.stringOrNull(o.get("name")), origin,
        )
    }

    private fun json(item: StoredRepair) = JsonObject().apply {
        item.kind?.let { addProperty("kind", it.name) }
        addProperty("position", item.position)
        addProperty("problem", item.problem.name)
        item.name?.let { addProperty("name", it) }
        addProperty("origin", item.origin.name)
    }
}
