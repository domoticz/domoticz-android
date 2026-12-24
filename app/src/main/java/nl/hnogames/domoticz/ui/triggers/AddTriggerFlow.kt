package nl.hnogames.domoticz.ui.triggers

import nl.hnogames.domoticz.triggers.TriggerKind

/** Geofence radius rules, in metres. */
object TriggerRadius {
    const val MIN = 50
    const val MAX = 10000
    const val DEFAULT = 400
    val RANGE = MIN..MAX
}

enum class AddStep { SOURCE, CAPTURE, NAME_REVIEW }

/**
 * Where the add-trigger flow stands. [captured] is the identifying text of the chosen source (SSID, tag id, address, phrase, ...).
 */
data class AddTriggerState(
    val step: AddStep = AddStep.SOURCE,
    val kind: TriggerKind? = null,
    val captured: String? = null,
    /** A readable name of the captured source when it has one apart from [captured] (Bluetooth: the device name; [captured] is its address). Not a secret. */
    val capturedLabel: String? = null,
    /** A beacon's major and minor ([captured] is its UUID); 0 for every other kind. Plain numbers, not secrets. */
    val major: Int = 0,
    val minor: Int = 0,
    /** A place's centre and radius in metres (geofence; the address, if any, is [capturedLabel]). Plain numbers, not secrets. */
    val latitude: Double? = null,
    val longitude: Double? = null,
    val radius: Int = TriggerRadius.DEFAULT,
    val name: String = "",
    /** True once the user typed the name, so a suggestion never overwrites it. */
    val nameEdited: Boolean = false,
    /** True when the flow changes a starter that exists: it opens at the capture step and cannot go back to another kind. */
    val changing: Boolean = false,
) {
    /** True when the same trigger is chosen as in [other]; the name is not part of it. */
    fun sameChoice(other: AddTriggerState): Boolean = captured == other.captured && major == other.major &&
        minor == other.minor && latitude == other.latitude && longitude == other.longitude && radius == other.radius

    /** Without what was captured or typed: a tag id, network name, address or place never ends up in a log. */
    override fun toString(): String = "AddTriggerState($step, $kind, radius=$radius, changing=$changing)"

    /** Plain values only (String, Int, Double, Boolean), so it fits a Bundle or SavedStateHandle. */
    fun toMap(): Map<String, Any?> = mapOf(
        K_STEP to step.name, K_KIND to kind?.name, K_CAPTURED to captured, K_LABEL to capturedLabel, K_MAJOR to major, K_MINOR to minor, K_LAT to latitude, K_LNG to longitude, K_RADIUS to radius, K_NAME to name, K_EDITED to nameEdited, K_CHANGING to changing,
    )

    companion object {
        private const val K_STEP = "step"
        private const val K_KIND = "kind"
        private const val K_CAPTURED = "captured"
        private const val K_LABEL = "capturedLabel"
        private const val K_MAJOR = "major"
        private const val K_MINOR = "minor"
        private const val K_LAT = "latitude"
        private const val K_LNG = "longitude"
        private const val K_RADIUS = "radius"
        private const val K_NAME = "name"
        private const val K_EDITED = "nameEdited"
        private const val K_CHANGING = "changing"

        /** Reads a map written by [toMap]; anything missing or of the wrong type falls back to the start value. */
        fun fromMap(m: Map<String, Any?>?): AddTriggerState {
            if (m == null) return AddTriggerState()
            val kind = (m[K_KIND] as? String)?.let { n -> TriggerKind.values().firstOrNull { it.name == n } }
            val step = (m[K_STEP] as? String)?.let { n -> AddStep.values().firstOrNull { it.name == n } } ?: AddStep.SOURCE
            // a step past the source without a kind cannot be resumed
            if (kind == null) return AddTriggerState()
            val lat = (m[K_LAT] as? Number)?.toDouble()
            val lng = (m[K_LNG] as? Number)?.toDouble()
            // a place is both coordinates or none
            val place = lat != null && lng != null && TriggerAddPlace.validCoordinates(lat, lng)
            val radius = (m[K_RADIUS] as? Number)?.toDouble()?.takeIf { it.isFinite() }?.toInt()?.takeIf { it in TriggerRadius.RANGE } ?: TriggerRadius.DEFAULT
            return AddTriggerState(
                step = step, kind = kind,
                captured = m[K_CAPTURED] as? String,
                capturedLabel = m[K_LABEL] as? String,
                major = (m[K_MAJOR] as? Number)?.toInt() ?: 0,
                minor = (m[K_MINOR] as? Number)?.toInt() ?: 0,
                latitude = if (place) lat else null,
                longitude = if (place) lng else null,
                radius = radius,
                name = m[K_NAME] as? String ?: "",
                nameEdited = m[K_EDITED] as? Boolean ?: false,
                changing = m[K_CHANGING] as? Boolean ?: false,
            )
        }
    }
}

/** Pure steps of the add-trigger flow: SOURCE, CAPTURE, NAME_REVIEW. */
object AddTriggerFlow {
    fun start(): AddTriggerState = AddTriggerState()

    /** Choosing another source drops what was captured for the old one. */
    fun chooseKind(s: AddTriggerState, kind: TriggerKind): AddTriggerState =
        if (s.kind == kind) s else s.copy(kind = kind, captured = null, capturedLabel = null, major = 0, minor = 0, latitude = null, longitude = null, radius = TriggerRadius.DEFAULT)

    fun capture(s: AddTriggerState, captured: String?, label: String? = null): AddTriggerState =
        s.copy(captured = captured, capturedLabel = label, major = 0, minor = 0, latitude = null, longitude = null, radius = TriggerRadius.DEFAULT)

    /** A place was chosen; [label] is its address, if any. Unchanged when the coordinates are not valid. */
    fun capturePlace(s: AddTriggerState, lat: Double, lng: Double, label: String?): AddTriggerState =
        if (!TriggerAddPlace.validCoordinates(lat, lng)) s
        else s.copy(captured = null, capturedLabel = label?.trim()?.takeIf { it.isNotEmpty() }, major = 0, minor = 0, latitude = lat, longitude = lng)

    /** Back from the radius to the choice of a place; the radius is kept. */
    fun chooseOtherPlace(s: AddTriggerState): AddTriggerState = s.copy(latitude = null, longitude = null, capturedLabel = null)

    /** The radius in metres, kept within [TriggerRadius.RANGE]. */
    fun setRadius(s: AddTriggerState, r: Int): AddTriggerState = s.copy(radius = r.coerceIn(TriggerRadius.MIN, TriggerRadius.MAX))

    /** A beacon was chosen: its UUID is the captured text. */
    fun captureBeacon(s: AddTriggerState, uuid: String, major: Int, minor: Int): AddTriggerState =
        s.copy(captured = uuid, capturedLabel = null, major = major, minor = minor)

    /** The user typed [name]. */
    fun rename(s: AddTriggerState, name: String): AddTriggerState = s.copy(name = name, nameEdited = true)

    /** Fills in [suggestion] unless the user typed a name. */
    fun suggestName(s: AddTriggerState, suggestion: String): AddTriggerState = if (s.nameEdited) s else s.copy(name = suggestion)

    fun canAdvance(s: AddTriggerState): Boolean = when (s.step) {
        AddStep.SOURCE -> s.kind != null
        AddStep.CAPTURE ->
            if (s.kind == TriggerKind.GEOFENCE) s.latitude != null && s.longitude != null && TriggerAddPlace.validCoordinates(s.latitude, s.longitude) && s.radius in TriggerRadius.RANGE
            else !s.captured.isNullOrBlank()
        AddStep.NAME_REVIEW -> s.name.isNotBlank()
    }

    /** The next step, or [s] unchanged when it cannot advance or is at the last step (the last step is finished by saving). */
    fun next(s: AddTriggerState): AddTriggerState {
        if (!canAdvance(s)) return s
        val to = when (s.step) {
            AddStep.SOURCE -> AddStep.CAPTURE
            AddStep.CAPTURE -> AddStep.NAME_REVIEW
            AddStep.NAME_REVIEW -> return s
        }
        return s.copy(step = to)
    }

    /** True when [s] is the last step and can be saved. */
    fun canSave(s: AddTriggerState): Boolean = s.step == AddStep.NAME_REVIEW && canAdvance(s)

    /** The previous step; null means leave the flow: at [AddStep.SOURCE], or at the capture step when a starter is changed. */
    fun back(s: AddTriggerState): AddTriggerState? = when (s.step) {
        AddStep.SOURCE -> null
        // the radius sub-step: back goes to the place choice
        AddStep.CAPTURE ->
            if (s.kind == TriggerKind.GEOFENCE && (s.latitude != null || s.longitude != null)) s.copy(latitude = null, longitude = null, capturedLabel = null)
            else if (s.changing) null
            else s.copy(step = AddStep.SOURCE)
        AddStep.NAME_REVIEW -> s.copy(step = AddStep.CAPTURE)
    }
}
