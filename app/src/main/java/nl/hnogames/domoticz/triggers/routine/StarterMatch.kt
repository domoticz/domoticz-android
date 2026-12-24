package nl.hnogames.domoticz.triggers.routine

import nl.hnogames.domoticz.containers.BluetoothInfo
import nl.hnogames.domoticz.triggers.BluetoothMatch
import nl.hnogames.domoticz.triggers.TriggerEvent
import nl.hnogames.domoticz.triggers.TriggerKind

/** What the phone saw, for [StarterMatch.routinesFor]. */
internal sealed class Observed {
    val triggerKind: TriggerKind
        get() = when (this) {
            is Source -> kind
            is Bluetooth -> TriggerKind.BLUETOOTH
            is Beacon -> TriggerKind.BEACON
            is Speech -> TriggerKind.SPEECH
        }

    /** A tag, a code, a network or a place, known by the id it is stored under. */
    data class Source(val kind: TriggerKind, val source: String) : Observed() {
        override fun toString() = "Source($kind)"
    }

    data class Bluetooth(val address: String?, val name: String?) : Observed() {
        override fun toString() = "Bluetooth"
    }

    /** A beacon is known by the name of its region, its identifiers may differ. */
    data class Beacon(val region: String?) : Observed() {
        override fun toString() = "Beacon"
    }

    /**
     * [phrase] is what was heard, compared as [StarterMatch] is told to. The caller must try the full phrase first and
     * strip a spoken on or off word only when that matches nothing: a phrase may itself end in such a word.
     */
    data class Speech(val phrase: String) : Observed() {
        override fun toString() = "Speech"
    }
}

/** A routine that an event starts, with the key its matching starter is stored under and that starter's name. */
internal data class StarterHit(val routineId: String, val source: String, val name: String) {
    override fun toString() = "StarterHit"
}

/**
 * The matching rules of the firing points, over the starters of routines. Pure. A starter that is switched off counts
 * where an entry that is switched off counted: it can hide another one, but starts nothing.
 */
internal object StarterMatch {
    private fun text(t: RoutineTrigger, key: String): String? =
        t.data?.get(key)?.takeIf { it.isJsonPrimitive }?.asString?.ifEmpty { null }

    private fun address(t: RoutineTrigger): String? =
        BluetoothMatch.storedAddress(text(t, "address")) ?: BluetoothMatch.storedAddress(text(t, "id") ?: t.source)

    /** A Bluetooth starter as the entry it came from. */
    private fun bluetoothEntry(t: RoutineTrigger) = BluetoothInfo().also {
        val address = address(t)
        it.id = address ?: text(t, "id") ?: t.source
        it.name = if (address != null) t.name else text(t, "name") ?: t.name
    }

    private fun region(t: RoutineTrigger): String? = text(t, "region") ?: t.name?.ifEmpty { null }

    private fun phrases(t: RoutineTrigger, normalize: (String?) -> String): Set<String> =
        listOfNotNull(text(t, "phrase"), text(t, "alias"), t.source)
            .map { normalize(it) }.filter { it.isNotEmpty() }.toSet()

    /**
     * The name of the first of [others] that has a phrase or alias which [edited] has and [before] did not: a phrase
     * belongs to one routine, also when a stored starter gets another name.
     */
    fun newPhraseTaken(
        before: Routine?, edited: Routine, others: List<Routine>, normalize: (String?) -> String,
    ): String? {
        fun speech(r: Routine?) = r?.triggers.orEmpty().filter { it.kind == TriggerKind.SPEECH }
        val added = speech(edited).flatMap { t ->
            val had = speech(before).filter { it.source == t.source }.flatMap { phrases(it, normalize) }
            phrases(t, normalize) - had.toSet()
        }.toSet()
        if (added.isEmpty()) return null
        return others.firstOrNull { other ->
            other.id != edited.id && speech(other).any { t -> phrases(t, normalize).any { it in added } }
        }?.name
    }

    /** Whether a starter that is on of [routine] and one of [others] answer to the same phrase or alias. */
    fun sharesPhrase(routine: Routine, others: List<Routine>, normalize: (String?) -> String): Boolean {
        fun heard(r: Routine) = r.triggers.filter { it.kind == TriggerKind.SPEECH && it.enabled }
            .flatMap { phrases(it, normalize) }
        val mine = heard(routine).toSet()
        return mine.isNotEmpty() && others.any { other -> heard(other).any { it in mine } }
    }

    /** Whether one event of the phone can be meant by both. */
    fun collides(a: RoutineTrigger, b: RoutineTrigger, normalize: (String?) -> String): Boolean {
        if (a.kind != b.kind) return false
        return when (a.kind) {
            TriggerKind.BLUETOOTH -> {
                val one = address(a)
                val other = address(b)
                when {
                    one != null && other != null -> one.equals(other, ignoreCase = true)
                    one != null -> named(bluetoothEntry(b), one, a.name)
                    other != null -> named(bluetoothEntry(a), other, b.name)
                    else -> {
                        val x = bluetoothEntry(a)
                        val y = bluetoothEntry(b)
                        named(x, y.id, y.name) || named(y, x.id, x.name)
                    }
                }
            }
            TriggerKind.BEACON -> a.source == b.source || region(a) != null && region(a) == region(b)
            TriggerKind.SPEECH -> phrases(a, normalize).any { it in phrases(b, normalize) }
            else -> a.source == b.source
        }
    }

    private fun named(entry: BluetoothInfo, address: String?, name: String?) =
        BluetoothMatch.matches(entry.id, entry.name, address, name)

    /** The routines that [observed] starts with [event], in their order. */
    fun routinesFor(
        routines: List<Routine>, observed: Observed, event: TriggerEvent, normalize: (String?) -> String,
    ): List<String> = hits(routines, observed, event, normalize).map { it.routineId }

    /** [routinesFor] with the starter of each that matched, one per routine. */
    fun hits(
        routines: List<Routine>, observed: Observed, event: TriggerEvent, normalize: (String?) -> String,
    ): List<StarterHit> {
        fun starting(matches: (RoutineTrigger) -> Boolean) = routines.filter { it.enabled }.mapNotNull { routine ->
            routine.triggers.firstOrNull { it.enabled && it.event == event && matches(it) }
                ?.let { StarterHit(routine.id, it.source, it.name.orEmpty()) }
        }

        return when (observed) {
            is Observed.Source -> if (observed.source.isEmpty()) emptyList()
                else starting { it.kind == observed.kind && it.source == observed.source }
            is Observed.Beacon -> starting { it.kind == TriggerKind.BEACON && region(it) != null && region(it) == observed.region }
            is Observed.Bluetooth -> {
                // the address beats the name, also when the starter with the address is switched off
                val all = routines.flatMap { it.triggers }.filter { it.kind == TriggerKind.BLUETOOTH }
                val entries = all.map { bluetoothEntry(it) }
                // an empty name is no name: it must not match a starter stored without one
                val hit = BluetoothMatch.find(
                    entries, observed.address?.ifEmpty { null }, observed.name?.ifEmpty { null },
                ) ?: return emptyList()
                val winner = all[entries.indexOfFirst { it === hit }]
                starting { it.kind == TriggerKind.BLUETOOTH && sameDevice(it, winner) }
            }
            is Observed.Speech -> {
                val heard = normalize(observed.phrase)
                // a phrase runs one routine: the first that is on
                starting { it.kind == TriggerKind.SPEECH && heard.isNotEmpty() && heard in phrases(it, normalize) }.take(1)
            }
        }
    }

    /** Whether a routine has the source as a starter, on or off. */
    fun holds(routines: List<Routine>, kind: TriggerKind, source: String): Boolean =
        routines.any { r -> r.triggers.any { it.kind == kind && it.source == source } }

    /** A routine holds the scanned [code], but none runs for it: it or its starter is switched off. */
    fun qrKnownButOff(routines: List<Routine>, code: String): Boolean {
        val holding = routines.filter { r -> r.triggers.any { it.kind == TriggerKind.QR && it.source == code } }
        return holding.isNotEmpty() && holding.none { r ->
            r.enabled && r.triggers.any { it.enabled && it.kind == TriggerKind.QR && it.source == code }
        }
    }

    private fun sameDevice(a: RoutineTrigger, b: RoutineTrigger): Boolean {
        val one = address(a)
        return if (one != null) one.equals(address(b), ignoreCase = true) else address(b) == null && a.source == b.source
    }
}
