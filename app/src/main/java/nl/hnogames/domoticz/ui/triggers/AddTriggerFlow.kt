package nl.hnogames.domoticz.ui.triggers

import nl.hnogames.domoticz.triggers.TriggerKind

enum class AddStep { SOURCE, CAPTURE, ACTION, NAME_REVIEW }

/**
 * Where the add-trigger flow stands. [captured] is the identifying text of the chosen source (SSID, tag id, address, phrase, ...).
 * No password is kept here: the state is meant for a SavedStateHandle.
 * [deviceSkipped]: the user chose to link a device later, so the trigger is saved disabled.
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
    val deviceIdx: Int = 0,
    val deviceName: String = "",
    val isSceneOrGroup: Boolean = false,
    val value: String? = null,
    val deviceSkipped: Boolean = false,
    /**
     * The linked device asked for a password. Not a secret: it only says that one was needed, because the password itself
     * is never kept here (it is lost on process death and must then be asked for again).
     */
    val needsPassword: Boolean = false,
    val name: String = "",
    /** True once the user typed the name, so a suggestion never overwrites it. */
    val nameEdited: Boolean = false,
    /** Started from the routine editor: the routine does the work, so no device is linked and the trigger is saved enabled. */
    val forRoutine: Boolean = false,
    /** With [forRoutine]: the routine owns what is captured, so the entry is handed back and not stored in the trigger lists. */
    val returnEntry: Boolean = false,
) {
    val hasDevice: Boolean get() = deviceIdx > 0

    /** A trigger without a device is saved disabled, unless a routine does its work. */
    val enabledOnSave: Boolean get() = hasDevice || forRoutine

    /** The steps this flow goes through. */
    val steps: List<AddStep> get() = AddStep.values().filter { !forRoutine || it != AddStep.ACTION }

    /** Plain values only (String, Int, Double, Boolean), so it fits a Bundle or SavedStateHandle. */
    fun toMap(): Map<String, Any?> = mapOf(
        K_STEP to step.name, K_KIND to kind?.name, K_CAPTURED to captured, K_LABEL to capturedLabel, K_MAJOR to major, K_MINOR to minor, K_LAT to latitude, K_LNG to longitude, K_RADIUS to radius, K_IDX to deviceIdx, K_DEVICE to deviceName,
        K_SCENE to isSceneOrGroup, K_VALUE to value, K_SKIPPED to deviceSkipped, K_NEEDS_PW to needsPassword, K_NAME to name, K_EDITED to nameEdited,
        K_ROUTINE to forRoutine, K_RETURN to returnEntry,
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
        private const val K_IDX = "deviceIdx"
        private const val K_DEVICE = "deviceName"
        private const val K_SCENE = "scene"
        private const val K_VALUE = "value"
        private const val K_SKIPPED = "skipped"
        // Holds only a boolean ("a password was needed"). It must never hold the password or any other secret.
        private const val K_NEEDS_PW = "protectedDevice"
        private const val K_NAME = "name"
        private const val K_EDITED = "nameEdited"
        private const val K_ROUTINE = "forRoutine"
        private const val K_RETURN = "returnEntry"

        /** Reads a map written by [toMap]; anything missing or of the wrong type falls back to the start value. */
        fun fromMap(m: Map<String, Any?>?): AddTriggerState {
            if (m == null) return AddTriggerState()
            val kind = (m[K_KIND] as? String)?.let { n -> TriggerKind.values().firstOrNull { it.name == n } }
            val step = (m[K_STEP] as? String)?.let { n -> AddStep.values().firstOrNull { it.name == n } } ?: AddStep.SOURCE
            // a step past the source without a kind cannot be resumed
            val forRoutine = m[K_ROUTINE] as? Boolean ?: false
            val returnEntry = m[K_RETURN] as? Boolean ?: false
            if (kind == null) return AddTriggerState(forRoutine = forRoutine, returnEntry = returnEntry)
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
                deviceIdx = (m[K_IDX] as? Number)?.toInt() ?: 0,
                deviceName = m[K_DEVICE] as? String ?: "",
                isSceneOrGroup = m[K_SCENE] as? Boolean ?: false,
                value = m[K_VALUE] as? String,
                deviceSkipped = m[K_SKIPPED] as? Boolean ?: false,
                needsPassword = m[K_NEEDS_PW] as? Boolean ?: false,
                name = m[K_NAME] as? String ?: "",
                nameEdited = m[K_EDITED] as? Boolean ?: false,
                forRoutine = forRoutine,
                returnEntry = returnEntry,
            )
        }
    }
}

/** Where the entry of a finished flow went. */
sealed class AddFinished {
    /** Handed back to the routine that asked for it; nothing was stored. */
    object Returned : AddFinished()
    data class Stored(val source: String?) : AddFinished()
}

/** Pure steps of the add-trigger flow: SOURCE, CAPTURE, ACTION, NAME_REVIEW. */
object AddTriggerFlow {
    /** [store] adds the entry to the trigger lists; [giveBack] hands it to the routine, which owns it then. */
    fun finish(s: AddTriggerState, store: () -> String?, giveBack: () -> Unit): AddFinished =
        if (s.returnEntry) {
            giveBack()
            AddFinished.Returned
        } else AddFinished.Stored(store())

    /** The note that finishing turns the kind on. A returned entry turns nothing on. */
    fun showsMasterNote(s: AddTriggerState, turnOn: Boolean, kindOn: Boolean): Boolean =
        !s.returnEntry && s.enabledOnSave && turnOn && !kindOn

    fun start(): AddTriggerState = AddTriggerState()

    /**
     * A QR code scanned outside the flow, as hex: the state at the action step with the code captured, or null when [raw] is not a valid
     * code (see [TriggerAddQr.isValidId]). Back goes to the capture step.
     */
    fun presetQr(raw: String?): AddTriggerState? =
        if (TriggerAddQr.isValidId(raw)) AddTriggerState(step = AddStep.ACTION, kind = TriggerKind.QR, captured = raw) else null

    /** Choosing another source drops what was captured for the old one. */
    fun chooseKind(s: AddTriggerState, kind: TriggerKind): AddTriggerState =
        if (s.kind == kind) s else s.copy(kind = kind, captured = null, capturedLabel = null, major = 0, minor = 0, latitude = null, longitude = null, radius = TriggerRadius.DEFAULT)

    fun capture(s: AddTriggerState, captured: String?, label: String? = null): AddTriggerState =
        s.copy(captured = captured, capturedLabel = label, major = 0, minor = 0, latitude = null, longitude = null, radius = TriggerRadius.DEFAULT)

    /** A place was chosen; [label] is its address, if any. Unchanged when the coordinates are not valid. */
    fun capturePlace(s: AddTriggerState, lat: Double, lng: Double, label: String?): AddTriggerState =
        if (!TriggerAddPlace.validCoordinates(lat, lng)) s
        else s.copy(captured = null, capturedLabel = label?.trim()?.takeIf { it.isNotEmpty() }, major = 0, minor = 0, latitude = lat, longitude = lng)

    /** The radius in metres, kept within [TriggerRadius.RANGE]. */
    fun setRadius(s: AddTriggerState, r: Int): AddTriggerState = s.copy(radius = r.coerceIn(TriggerRadius.MIN, TriggerRadius.MAX))

    /** A beacon was chosen: its UUID is the captured text. */
    fun captureBeacon(s: AddTriggerState, uuid: String, major: Int, minor: Int): AddTriggerState =
        s.copy(captured = uuid, capturedLabel = null, major = major, minor = minor)

    fun linkDevice(s: AddTriggerState, idx: Int, name: String?, scene: Boolean, value: String?, needsPassword: Boolean = false): AddTriggerState =
        s.copy(deviceIdx = idx, deviceName = name.orEmpty(), isSceneOrGroup = scene, value = value, deviceSkipped = false, needsPassword = needsPassword)

    /** True when saving would store a protected device without its password (the password was lost, e.g. by process death): ask for it first. */
    fun passwordMissing(s: AddTriggerState, password: String?): Boolean = s.hasDevice && s.needsPassword && password.isNullOrEmpty()

    /** The user typed [name]. */
    fun rename(s: AddTriggerState, name: String): AddTriggerState = s.copy(name = name, nameEdited = true)

    /** Fills in [suggestion] unless the user typed a name. */
    fun suggestName(s: AddTriggerState, suggestion: String): AddTriggerState = if (s.nameEdited) s else s.copy(name = suggestion)

    fun canAdvance(s: AddTriggerState): Boolean = when (s.step) {
        AddStep.SOURCE -> s.kind != null
        AddStep.CAPTURE ->
            if (s.kind == TriggerKind.GEOFENCE) s.latitude != null && s.longitude != null && TriggerAddPlace.validCoordinates(s.latitude, s.longitude) && s.radius in TriggerRadius.RANGE
            else !s.captured.isNullOrBlank()
        AddStep.ACTION -> s.hasDevice
        AddStep.NAME_REVIEW -> s.name.isNotBlank()
    }

    /** The next step, or [s] unchanged when it cannot advance or is at the last step (the last step is finished by saving). */
    fun next(s: AddTriggerState): AddTriggerState {
        if (!canAdvance(s)) return s
        val to = when (s.step) {
            AddStep.SOURCE -> AddStep.CAPTURE
            AddStep.CAPTURE -> if (s.forRoutine) AddStep.NAME_REVIEW else AddStep.ACTION
            AddStep.ACTION -> AddStep.NAME_REVIEW
            AddStep.NAME_REVIEW -> return s
        }
        return s.copy(step = to)
    }

    /** True when [s] is the last step and can be saved. */
    fun canSave(s: AddTriggerState): Boolean = s.step == AddStep.NAME_REVIEW && canAdvance(s)

    /** The previous step; null at [AddStep.SOURCE], which means leave the flow. */
    fun back(s: AddTriggerState): AddTriggerState? = when (s.step) {
        AddStep.SOURCE -> null
        // the radius sub-step: back goes to the place choice
        AddStep.CAPTURE ->
            if (s.kind == TriggerKind.GEOFENCE && (s.latitude != null || s.longitude != null)) s.copy(latitude = null, longitude = null, capturedLabel = null)
            else s.copy(step = AddStep.SOURCE)
        AddStep.ACTION -> s.copy(step = AddStep.CAPTURE)
        AddStep.NAME_REVIEW -> s.copy(step = if (s.forRoutine) AddStep.CAPTURE else AddStep.ACTION)
    }

    /** "Choose later": from the action step, goes on to the name step with no device, so the trigger is saved disabled. Elsewhere unchanged. */
    fun skipDevice(s: AddTriggerState): AddTriggerState =
        if (s.step != AddStep.ACTION) s
        else s.copy(step = AddStep.NAME_REVIEW, deviceIdx = 0, deviceName = "", isSceneOrGroup = false, value = null, deviceSkipped = true, needsPassword = false)
}
