package nl.hnogames.domoticz.ui.triggers

import nl.hnogames.domoticz.speech.SpeechMatcher
import nl.hnogames.domoticz.triggers.TriggerKind
import java.util.Locale

/** Pure checks of a new or edited trigger entry. */
object TriggerValidation {
    enum class Problem { BLANK_NAME, BAD_RADIUS, DUPLICATE, DUPLICATE_BEACON_NAME }

    fun nameProblem(name: String?): Problem? = if (name.isNullOrBlank()) Problem.BLANK_NAME else null

    fun radiusProblem(radius: Int?): Problem? = if (radius == null || radius !in TriggerRadius.RANGE) Problem.BAD_RADIUS else null

    /**
     * True when [id] is already used by one of [existing]. A null id never counts. Speech keys are compared normalized
     * (pass the matcher's [normalize]); every other kind compares the text exactly.
     */
    fun isDuplicate(kind: TriggerKind, existing: List<TriggerKey>, id: String?, normalize: (String?) -> String = defaultNormalize): Boolean {
        if (id == null) return false
        return if (kind == TriggerKind.SPEECH) {
            val n = normalize(id)
            existing.any { it.id != null && normalize(it.id) == n }
        } else existing.any { it.id == id }
    }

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

    /**
     * All problems of a new entry: name, the radius for a geofence (it needs one: null is a bad radius), a duplicate id, and for a
     * beacon a name that another beacon already has ([existingBeaconNames]).
     */
    fun validateNew(
        kind: TriggerKind, name: String?, id: String?, existing: List<TriggerKey>, radius: Int? = null,
        normalize: (String?) -> String = defaultNormalize,
        existingBeaconNames: List<String?> = emptyList(),
    ): List<Problem> = listOfNotNull(
        nameProblem(name),
        if (kind == TriggerKind.GEOFENCE) radiusProblem(radius) else null,
        if (isDuplicate(kind, existing, id, normalize)) Problem.DUPLICATE else null,
        if (kind == TriggerKind.BEACON && isDuplicateBeaconName(existingBeaconNames, name)) Problem.DUPLICATE_BEACON_NAME else null,
    )

    private val defaultNormalize: (String?) -> String = SpeechMatcher("", "", Locale.getDefault())::normalize
}
