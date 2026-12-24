package nl.hnogames.domoticz.ui.triggers

import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.triggers.TriggerSwitchRules

/** Pure: master switches to turn on one after another, as only one permission can be asked for at a time. */
class TurnOnQueue(names: Collection<String>? = null) {
    private val waiting = LinkedHashSet(names.orEmpty().mapNotNull { n -> TriggerKind.values().firstOrNull { it.name == n } })

    fun names(): List<String> = waiting.map { it.name }

    fun add(kinds: Collection<TriggerKind>) {
        waiting.addAll(kinds)
    }

    fun remove(kind: TriggerKind) {
        waiting.remove(kind)
    }

    /** Turns on what waits for as long as [idle]: [turnOn] ends that by asking for a permission. */
    fun run(idle: () -> Boolean, turnOn: (TriggerKind) -> Unit) {
        while (waiting.isNotEmpty() && idle()) {
            val kind = waiting.first()
            waiting.remove(kind)
            turnOn(kind)
        }
    }
}

/**
 * Pure: the master switch that waits for the permission that is being asked for. Only that one: a later grant, such as by
 * the "Fix" button of a banner, must not turn on a switch the user was not asking about then.
 */
class PendingMaster {
    private var kind: TriggerKind? = null

    /** The switch of [kind] was flipped on and asks. */
    fun flipped(kind: TriggerKind) {
        this.kind = kind
    }

    /** A permission is asked for by something that is no master switch. */
    fun askedWithoutSwitch() {
        kind = null
    }

    fun switchedOff(kind: TriggerKind) {
        if (this.kind == kind) this.kind = null
    }

    /** Whether the switch of [kind] waited for this answer. */
    fun answered(kind: TriggerKind): Boolean = (this.kind == kind).also { if (it) this.kind = null }

    fun names(): List<String> = listOfNotNull(kind?.name)

    /** Several names, of an older version, do not tell which one was asked about last. */
    fun restore(names: Collection<String>?) {
        kind = TriggerMasterRules.pendingFromNames(names).singleOrNull()
    }
}

/** Pure rule for what a permission result does to the master switch of a kind. */
object TriggerMasterRules {
    enum class AfterPermission {
        /** Turn the master switch on. */
        APPLY,

        /** The user asked for the switch, but the premium check now fails (it lapsed meanwhile). */
        PREMIUM_REQUIRED,

        /** Leave the switch as it is. */
        NOTHING,
    }

    /**
     * [pending]: the user flipped the master switch of this kind and it waited for the permission (a Fix button or banner
     * does not count). [verdict] is [TriggerSwitchRules.verdict] evaluated again now, with the permission as granted.
     */
    fun afterPermission(pending: Boolean, granted: Boolean, alreadyOn: Boolean, verdict: TriggerSwitchRules.Verdict): AfterPermission = when {
        !pending || !granted || alreadyOn -> AfterPermission.NOTHING
        verdict == TriggerSwitchRules.Verdict.ALLOW -> AfterPermission.APPLY
        verdict == TriggerSwitchRules.Verdict.PREMIUM_REQUIRED -> AfterPermission.PREMIUM_REQUIRED
        else -> AfterPermission.NOTHING
    }

    /** The pending kinds read back from saved [names]; unknown names (an older or newer build) and null are dropped. */
    fun pendingFromNames(names: Collection<String>?): Set<TriggerKind> =
        names.orEmpty().mapNotNull { n -> TriggerKind.values().firstOrNull { it.name == n } }.toSet()
}
