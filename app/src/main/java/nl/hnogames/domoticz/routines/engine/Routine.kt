package nl.hnogames.domoticz.routines.engine

import com.google.gson.JsonObject
import nl.hnogames.domoticz.routines.StarterEvent
import nl.hnogames.domoticz.routines.StarterKind
import java.util.UUID

/*
 * A routine: WHEN any of its starters, ONLY IF all of its checks pass, DO its actions in order.
 * No passcode is ever part of it (see [RoutineCodes]). `extra` holds the stored fields this version does not know, so a save keeps them.
 * The toString of each class leaves out ids, names and device data, so nothing is logged by accident.
 */
data class Routine(
    val name: String,
    val serverId: String?,
    val serverName: String?,
    /** Any of these starts the routine. */
    val starters: List<RoutineStarter>,
    /** All of these must pass. */
    val checks: List<RoutineCheck>,
    val actions: List<RoutineAction>,
    val enabled: Boolean = true,
    val id: String = UUID.randomUUID().toString(),
    val extra: JsonObject = JsonObject(),
    val serverExtra: JsonObject = JsonObject(),
    val note: String? = null,
    /** Runs on whichever server is active; [serverId] and [serverName] are then null. */
    val activeServer: Boolean = false,
) {
    /** True when a field of schema 2 is used: such a routine is stored as schema 2, and the editor cannot change it yet. */
    val usesSchema2: Boolean
        get() = note != null || activeServer || actions.isEmpty() ||
            actions.any { it.exact || it.allowGuarded || it.unconfirmed || it.id != null } ||
            starters.any { it.name != null || !it.enabled || it.data != null }

    override fun toString() =
        "Routine(enabled=$enabled, starters=${starters.size}, checks=${checks.size}, actions=${actions.size})"

    companion object {
        const val MAX_ACTIONS = 30
    }
}

/** [source] is the id a firing point reports the starter under (beacons: StarterRunId.beacon, voice: SpeechPhraseKey). */
data class RoutineStarter(
    val kind: StarterKind,
    val source: String,
    val event: StarterEvent,
    val extra: JsonObject = JsonObject(),
    val name: String? = null,
    val enabled: Boolean = true,
    /** What is needed to register the starter, such as a place's position. Never holds a passcode. */
    val data: JsonObject? = null,
) {
    override fun toString() = "RoutineStarter($kind, $event)"
}

sealed class RoutineCheck {
    abstract val extra: JsonObject

    /** Minutes of the day, 0..1439. A start after the end runs past midnight. */
    data class TimeWindow(val startMinute: Int, val endMinute: Int, override val extra: JsonObject = JsonObject()) : RoutineCheck() {
        override fun toString() = "TimeWindow"
    }

    /** ISO days: 1 is Monday, 7 is Sunday. */
    data class Weekdays(val days: Set<Int>, override val extra: JsonObject = JsonObject()) : RoutineCheck() {
        override fun toString() = "Weekdays"
    }

    /** From sunset to sunrise, each moved by its offset in minutes (negative is earlier). */
    data class Night(val sunsetOffsetMin: Int = 0, val sunriseOffsetMin: Int = 0, override val extra: JsonObject = JsonObject()) : RoutineCheck() {
        override fun toString() = "Night"
    }

    /** The [field] of a sensor lies within [min]..[max] (at least one is set), and its value is at most [maxAgeSeconds] old. */
    data class SensorRange(
        val idx: Int,
        val name: String,
        val field: String,
        val min: Double?,
        val max: Double?,
        val maxAgeSeconds: Int = DEFAULT_MAX_AGE_SECONDS,
        override val extra: JsonObject = JsonObject(),
    ) : RoutineCheck() {
        override fun toString() = "SensorRange"

        companion object {
            const val DEFAULT_MAX_AGE_SECONDS = 2 * 60 * 60
        }
    }
}

enum class RoutineCommand {
    ON,
    OFF,
    TOGGLE,

    /** value: 0..100 percent. */
    LEVEL,

    /** value: the temperature. */
    SETPOINT,

    /** value: the level of the selector (0, 10, 20, ...). */
    SELECTOR_LEVEL,

    /** color: the colour; value: the brightness, if any. */
    COLOR,

    /** On or off as the starter says. */
    FOLLOW_TRIGGER,
}

data class RoutineAction(
    val idx: Int,
    val name: String,
    val isSceneOrGroup: Boolean,
    val command: RoutineCommand,
    val value: Double? = null,
    val color: String? = null,
    /** The selector level by name, for [RoutineCommand.SELECTOR_LEVEL] and [RoutineCommand.FOLLOW_TRIGGER]. */
    val levelName: String? = null,
    val extra: JsonObject = JsonObject(),
    /** Send exactly what the old trigger this came from sent. */
    val exact: Boolean = false,
    /** Names this action within its routine; a passcode is stored under it. */
    val id: String? = null,
    /** The user allowed this action on a lock, security panel or protected device. */
    val allowGuarded: Boolean = false,
    /**
     * Came from an import, and what it does has not been confirmed on this device: [exact] and [allowGuarded] then let
     * nothing through the guard of locks, and the routine is only switched on after a confirmation.
     */
    val unconfirmed: Boolean = false,
) {
    override fun toString() = "RoutineAction($command)"
}
