package nl.hnogames.domoticz.ui.triggers

import nl.hnogames.domoticz.triggers.TriggerCommandPlan
import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticzapi.DomoticzValues

/** What a trigger does, as data. The screen picks the words. Follows [TriggerCommandPlan]. */
sealed class TriggerActionSummary {
    /** Scan kinds without a level: flips the device. [inverted]: for this device type the sent action is the opposite one (blinds, inverted door locks). */
    data class Toggle(val inverted: Boolean) : TriggerActionSummary()

    /** Scan kinds with a level: switches between level [level] and off. */
    data class SetLevel(val level: String) : TriggerActionSummary()

    /** Push buttons send their own action whatever the trigger does. */
    data class Push(val on: Boolean) : TriggerActionSummary()

    /** A scene can only be switched on: what a scan does to it. */
    object Activate : TriggerActionSummary()

    /** Directional kinds: [arrive] on enter or connect, [leave] on exit or disconnect. */
    data class Directional(val arrive: Step, val leave: Step) : TriggerActionSummary()

    enum class Op {
        ON, OFF,

        /** Selects [Step.level]. */
        SET_LEVEL,

        /** Sets level 0, and only while the device still shows the level this trigger set. */
        CLEAR_LEVEL,

        /** Off for a group; a scene is left as it is. Used when it is not known to be a scene. */
        GROUP_OFF,

        /** Nothing is sent. */
        NOTHING,
    }

    data class Step(val op: Op, val level: String? = null)

    companion object {
        /**
         * [switchTypeVal] is the device's switch type value (null when not known: then nothing is inverted and no push rule applies).
         * [isSceneOrGroup] and [isScene] (a scene, as opposed to a group) say what is linked.
         */
        fun of(
            kind: TriggerKind,
            switchTypeVal: Int?,
            isSceneOrGroup: Boolean,
            isScene: Boolean,
            value: String?,
        ): TriggerActionSummary {
            val directional = kind == TriggerKind.GEOFENCE || kind == TriggerKind.WIFI ||
                kind == TriggerKind.BLUETOOTH || kind == TriggerKind.BEACON
            if (isSceneOrGroup) {
                if (!directional) return if (isScene) Activate else Toggle(false)
                return Directional(Step(Op.ON), Step(if (isScene) Op.NOTHING else Op.GROUP_OFF))
            }
            when (switchTypeVal) {
                DomoticzValues.Device.Type.Value.PUSH_ON_BUTTON -> return Push(true)
                DomoticzValues.Device.Type.Value.PUSH_OFF_BUTTON -> return Push(false)
            }
            val inverted = switchTypeVal != null && TriggerCommandPlan.isInverted(kind, switchTypeVal)
            val level = value?.takeIf { it.isNotEmpty() }
            if (!directional) return if (level != null) SetLevel(level) else Toggle(inverted)
            if (inverted) return Directional(Step(Op.OFF), Step(Op.ON))
            return if (level != null) Directional(Step(Op.SET_LEVEL, level), Step(Op.CLEAR_LEVEL))
            else Directional(Step(Op.ON), Step(Op.OFF))
        }
    }
}
