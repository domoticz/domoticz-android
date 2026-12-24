package nl.hnogames.domoticz.ui.triggers.routine

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.triggers.routine.RoutineTrigger
import nl.hnogames.domoticz.ui.triggers.AddStep
import nl.hnogames.domoticz.ui.triggers.AddTriggerState
import nl.hnogames.domoticz.ui.triggers.TriggerRadius

/** Pure: changing what starts a starter the routine owns, with the add flow of its kind. */
internal object StarterChange {
    /** The stored fields the add flow decides; every other field of the data is kept. */
    private fun known(kind: TriggerKind): List<String> = when (kind) {
        TriggerKind.NFC, TriggerKind.QR -> emptyList()
        TriggerKind.WIFI -> listOf("ssid")
        TriggerKind.BLUETOOTH -> listOf("address", "id", "name")
        TriggerKind.BEACON -> listOf("uuid", "major", "minor", "region")
        TriggerKind.GEOFENCE -> listOf("latitude", "longitude", "radius", "address")
        TriggerKind.SPEECH -> listOf("phrase", "alias")
    }

    private fun primitive(data: JsonObject?, key: String): JsonElement? = data?.get(key)?.takeIf { it.isJsonPrimitive }

    private fun text(data: JsonObject?, key: String): String? = primitive(data, key)?.asString?.ifEmpty { null }

    private fun number(data: JsonObject?, key: String): Double? = text(data, key)?.toDoubleOrNull()

    /** The capture step of the add flow, filled with what [row] has now. */
    fun flowState(row: SourceRow): AddTriggerState {
        val d = row.data
        val s = AddTriggerState(
            step = AddStep.CAPTURE, kind = row.kind, name = row.name.orEmpty(), nameEdited = true, changing = true,
        )
        return when (row.kind) {
            TriggerKind.NFC, TriggerKind.QR -> s.copy(captured = row.source)
            TriggerKind.WIFI -> s.copy(captured = text(d, "ssid") ?: row.source)
            TriggerKind.BLUETOOTH -> {
                val address = text(d, "address")
                s.copy(
                    captured = address ?: text(d, "id") ?: row.source,
                    // the name of a device known by its address is not stored; the flow looks it up
                    capturedLabel = if (address != null) null else text(d, "name"),
                )
            }
            TriggerKind.BEACON -> s.copy(
                captured = text(d, "uuid"), major = number(d, "major")?.toInt() ?: 0,
                minor = number(d, "minor")?.toInt() ?: 0,
            )
            TriggerKind.GEOFENCE -> {
                val radius = number(d, "radius")?.toInt()?.takeIf { it > 0 } ?: TriggerRadius.DEFAULT
                s.copy(
                    latitude = number(d, "latitude"), longitude = number(d, "longitude"),
                    radius = radius.coerceIn(TriggerRadius.MIN, TriggerRadius.MAX),
                )
            }
            TriggerKind.SPEECH -> s.copy(captured = text(d, "phrase") ?: row.source)
        }
    }

    /** True when [name] is one of the [suggestions] the flow makes by itself, or one with a number after it. */
    fun generated(name: String, suggestions: List<String>): Boolean = suggestions.any {
        it.isNotBlank() && (name == it || name.startsWith("$it ") && name.substring(it.length + 1).toIntOrNull() != null)
    }

    /** True when [new], made from what the flow captured, is started by the same as [row]. */
    fun sameValue(row: SourceRow, new: RoutineTrigger, normalize: (String?) -> String): Boolean {
        val old = flowState(row)
        return when (row.kind) {
            TriggerKind.NFC, TriggerKind.QR, TriggerKind.WIFI -> new.source == row.source
            TriggerKind.BLUETOOTH -> new.source.equals(old.captured, ignoreCase = true)
            TriggerKind.BEACON -> text(new.data, "uuid").equals(old.captured, ignoreCase = true) &&
                (number(new.data, "major")?.toInt() ?: 0) == old.major &&
                (number(new.data, "minor")?.toInt() ?: 0) == old.minor
            TriggerKind.GEOFENCE -> old.latitude != null && old.longitude != null &&
                number(new.data, "latitude") == old.latitude && number(new.data, "longitude") == old.longitude &&
                number(new.data, "radius")?.toInt() == old.radius
            TriggerKind.SPEECH -> normalize(text(new.data, "phrase")) == normalize(old.captured)
        }
    }

    /** [old] with the known fields of [new] in place of its own. */
    fun data(kind: TriggerKind, old: JsonObject?, new: JsonObject?): JsonObject? {
        val out = old?.deepCopy() ?: JsonObject()
        // "missing" marks a starter whose stored trigger was not found
        (known(kind) + "missing").forEach { out.remove(it) }
        new?.entrySet()?.forEach { (key, value) -> out.add(key, value.deepCopy()) }
        return out.takeIf { it.size() > 0 }
    }
}
