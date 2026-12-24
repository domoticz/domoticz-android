package nl.hnogames.domoticz.ui.routines.editor

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import nl.hnogames.domoticz.routines.StarterKind
import nl.hnogames.domoticz.routines.engine.RoutineStarter
import nl.hnogames.domoticz.ui.routines.AddStep
import nl.hnogames.domoticz.ui.routines.AddStarterState
import nl.hnogames.domoticz.ui.routines.StarterRadius

/** Pure: changing what starts a starter the routine owns, with the add flow of its kind. */
internal object StarterChange {
    /** The stored fields the add flow decides; every other field of the data is kept. */
    private fun known(kind: StarterKind): List<String> = when (kind) {
        StarterKind.NFC, StarterKind.QR -> emptyList()
        StarterKind.WIFI -> listOf("ssid")
        StarterKind.BLUETOOTH -> listOf("address", "id", "name")
        StarterKind.BEACON -> listOf("uuid", "major", "minor", "region")
        StarterKind.GEOFENCE -> listOf("latitude", "longitude", "radius", "address")
        StarterKind.SPEECH -> listOf("phrase", "alias")
    }

    private fun primitive(data: JsonObject?, key: String): JsonElement? = data?.get(key)?.takeIf { it.isJsonPrimitive }

    private fun text(data: JsonObject?, key: String): String? = primitive(data, key)?.asString?.ifEmpty { null }

    private fun number(data: JsonObject?, key: String): Double? = text(data, key)?.toDoubleOrNull()

    /** The capture step of the add flow, filled with what [row] has now. */
    fun flowState(row: SourceRow): AddStarterState {
        val d = row.data
        val s = AddStarterState(
            step = AddStep.CAPTURE, kind = row.kind, name = row.name.orEmpty(), nameEdited = true, changing = true,
        )
        return when (row.kind) {
            StarterKind.NFC, StarterKind.QR -> s.copy(captured = row.source)
            StarterKind.WIFI -> s.copy(captured = text(d, "ssid") ?: row.source)
            StarterKind.BLUETOOTH -> {
                val address = text(d, "address")
                s.copy(
                    captured = address ?: text(d, "id") ?: row.source,
                    // the name of a device known by its address is not stored; the flow looks it up
                    capturedLabel = if (address != null) null else text(d, "name"),
                )
            }
            StarterKind.BEACON -> s.copy(
                captured = text(d, "uuid"), major = number(d, "major")?.toInt() ?: 0,
                minor = number(d, "minor")?.toInt() ?: 0,
            )
            StarterKind.GEOFENCE -> {
                val radius = number(d, "radius")?.toInt()?.takeIf { it > 0 } ?: StarterRadius.DEFAULT
                s.copy(
                    latitude = number(d, "latitude"), longitude = number(d, "longitude"),
                    radius = radius.coerceIn(StarterRadius.MIN, StarterRadius.MAX),
                )
            }
            StarterKind.SPEECH -> s.copy(captured = text(d, "phrase") ?: row.source)
        }
    }

    /** True when [name] is one of the [suggestions] the flow makes by itself, or one with a number after it. */
    fun generated(name: String, suggestions: List<String>): Boolean = suggestions.any {
        it.isNotBlank() && (name == it || name.startsWith("$it ") && name.substring(it.length + 1).toIntOrNull() != null)
    }

    /** True when [new], made from what the flow captured, is started by the same as [row]. */
    fun sameValue(row: SourceRow, new: RoutineStarter, normalize: (String?) -> String): Boolean {
        val old = flowState(row)
        return when (row.kind) {
            StarterKind.NFC, StarterKind.QR, StarterKind.WIFI -> new.source == row.source
            StarterKind.BLUETOOTH -> new.source.equals(old.captured, ignoreCase = true)
            StarterKind.BEACON -> text(new.data, "uuid").equals(old.captured, ignoreCase = true) &&
                (number(new.data, "major")?.toInt() ?: 0) == old.major &&
                (number(new.data, "minor")?.toInt() ?: 0) == old.minor
            StarterKind.GEOFENCE -> old.latitude != null && old.longitude != null &&
                number(new.data, "latitude") == old.latitude && number(new.data, "longitude") == old.longitude &&
                number(new.data, "radius")?.toInt() == old.radius
            StarterKind.SPEECH -> normalize(text(new.data, "phrase")) == normalize(old.captured)
        }
    }

    /** [old] with the known fields of [new] in place of its own. */
    fun data(kind: StarterKind, old: JsonObject?, new: JsonObject?): JsonObject? {
        val out = old?.deepCopy() ?: JsonObject()
        // "missing" marks a starter whose stored trigger was not found
        (known(kind) + "missing").forEach { out.remove(it) }
        new?.entrySet()?.forEach { (key, value) -> out.add(key, value.deepCopy()) }
        return out.takeIf { it.size() > 0 }
    }
}
