package nl.hnogames.domoticz.ui.triggers.routine

import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.triggers.routine.Routine
import nl.hnogames.domoticz.triggers.routine.RoutineTrigger
import nl.hnogames.domoticz.triggers.routine.StarterMatch
import nl.hnogames.domoticz.ui.triggers.TriggerAddPlace

/*
 * The decisions on starters that a routine owns: which id, region or phrase one may have beside the other routines.
 * A starter is a list of rows with one source, one row per event. What the add flow captured is turned into one by
 * RoutineMigration.starters. The editor does not use these yet.
 */
internal object RoutineStarterRules {
    /** The starter of [kind] and [source] as a routine has it, to add to another one: same id, name and data, switched on. */
    fun copy(routines: List<Routine>, kind: TriggerKind, source: String): List<RoutineTrigger> =
        routines.firstNotNullOfOrNull { r -> r.triggers.filter { it.kind == kind && it.source == source }.ifEmpty { null } }
            .orEmpty()
            .map { it.copy(enabled = true, data = it.data?.deepCopy(), extra = it.extra.deepCopy()) }

    private fun others(routines: List<Routine>, routineId: String) = routines.filter { it.id != routineId }

    /** The names of the other routines that the same tag, code, network, device, beacon or place starts. */
    fun alsoUsedBy(
        routines: List<Routine>, routineId: String, starter: RoutineTrigger, normalize: (String?) -> String,
    ): List<String> = others(routines, routineId)
        .filter { r -> r.triggers.any { StarterMatch.collides(it, starter, normalize) } }
        .map { it.name }

    /**
     * The other routine that has the phrase or alias of a voice [starter]; a phrase belongs to one routine only. It
     * compares whole phrases: who matches what was heard must try the full phrase before stripping an on or off word.
     */
    fun phraseTaken(
        routines: List<Routine>, routineId: String, starter: RoutineTrigger, normalize: (String?) -> String,
    ): String? = if (starter.kind != TriggerKind.SPEECH) null
    else alsoUsedBy(routines, routineId, starter, normalize).firstOrNull()

    private fun placeSources(routines: List<Routine>) =
        routines.flatMap { it.triggers }.filter { it.kind == TriggerKind.GEOFENCE }.map { it.source }

    /** An id no stored place and no routine has, the switched off ones included. */
    fun newPlaceId(routines: List<Routine>, listIds: Collection<Int>): Int =
        TriggerAddPlace.nextId(listIds, placeSources(routines))

    /**
     * The source for a place of the routine [routineId] after its position or size was changed to what [edited] holds.
     * The system knows one area per id, so a place that another routine has differently gets a new id.
     */
    fun placeSourceAfterEdit(
        routines: List<Routine>, routineId: String, edited: RoutineTrigger, listIds: Collection<Int>,
    ): String {
        val differs = others(routines, routineId).flatMap { it.triggers }.any {
            it.kind == TriggerKind.GEOFENCE && it.source == edited.source && it.data != edited.data
        }
        return if (differs) newPlaceId(routines, listIds).toString() else edited.source
    }

    /**
     * The region name to register a beacon under. The system knows a region by its name, so two beacons never share one:
     * [wanted], or it with a number. [listBeacons] are the stored beacons as name to source.
     */
    fun regionName(
        wanted: String, source: String, routines: List<Routine>, listBeacons: List<Pair<String?, String?>>,
    ): String {
        val used = routines.flatMap { it.triggers }
            .filter { it.kind == TriggerKind.BEACON && it.source != source }
            .map { it.data?.get("region")?.takeIf { v -> v.isJsonPrimitive }?.asString ?: it.name } +
            listBeacons.filter { it.second != source }.map { it.first }
        // a beacon that has a name already keeps it, so both routines register one region
        routines.flatMap { it.triggers }.firstOrNull { it.kind == TriggerKind.BEACON && it.source == source }
            ?.data?.get("region")?.takeIf { it.isJsonPrimitive }?.asString?.let { return it }
        var name = wanted
        var n = 2
        while (name in used) name = "$wanted ${n++}"
        return name
    }
}
