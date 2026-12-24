package nl.hnogames.domoticz.triggers.routine

import nl.hnogames.domoticz.containers.BeaconInfo
import nl.hnogames.domoticz.containers.BluetoothInfo
import nl.hnogames.domoticz.containers.LocationInfo
import nl.hnogames.domoticz.containers.NFCInfo
import nl.hnogames.domoticz.containers.QRCodeInfo
import nl.hnogames.domoticz.containers.SpeechInfo
import nl.hnogames.domoticz.containers.WifiInfo
import nl.hnogames.domoticz.triggers.BluetoothMatch
import nl.hnogames.domoticz.triggers.TriggerEvent
import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.triggers.TriggerMatch
import nl.hnogames.domoticz.triggers.WifiFacts
import nl.hnogames.domoticz.triggers.WifiPlan
import nl.hnogames.domoticz.triggers.WifiPrimary
import nl.hnogames.domoticz.triggers.WifiTransition
import nl.hnogames.domoticz.ui.triggers.TriggerAddQr

/** The stored trigger lists and routines, read when asked. A list is null when it was never saved. */
interface StartSources {
    fun nfc(): List<NFCInfo>?
    fun qr(): List<QRCodeInfo>?
    fun wifi(): List<WifiInfo>?
    fun bluetooth(): List<BluetoothInfo>?
    fun beacons(): List<BeaconInfo>?
    fun places(): List<LocationInfo>?
    fun speech(): List<SpeechInfo>?
    fun routines(): List<Routine>

    /** False when [routines] leaves something out because it cannot be read. */
    fun routinesReadable(): Boolean = true
}

/** [sources] without the lists that are shown and counted, for when routines took their place. */
class RoutinesOnly(private val sources: StartSources) : StartSources by sources {
    override fun qr(): List<QRCodeInfo>? = null
    override fun speech(): List<SpeechInfo>? = null
}

/**
 * What a wifi change means. [current] is the stored entry of the joined network, [previous] the remembered copy of the
 * entry that was switched on last: it counts as it was then, whether that entry was changed or deleted since.
 */
data class WifiStart(val current: WifiInfo?, val previous: WifiInfo?, val plan: WifiPlan) {
    /** Whether the remembered copy changes, to [newLast]. */
    val storesLast: Boolean get() = plan.forgetPrevious || plan.primary != WifiPrimary.NONE
    val newLast: WifiInfo? get() = if (plan.primary == WifiPrimary.CURRENT_ON) current else null
}

/** What the phone can be started by. */
class StartIndex(
    private val sources: StartSources,
    /** Whether routines have voice phrases of their own, beside those of the list. */
    private val ownPhrases: Boolean = false,
    /** How phrases are compared. */
    private val normalize: (String?) -> String = { it.orEmpty() },
) {
    /** The entry to act on; null for none, or when the one that counts is switched off. */
    fun nfc(tagId: String): NFCInfo? = sources.nfc()?.let { TriggerMatch.nfc(it, tagId) }

    /** The entry that counts for a scanned code, switched on or not. */
    fun qr(code: String?): QRCodeInfo? {
        val codes = sources.qr() ?: return null
        return codes.getOrNull(TriggerAddQr.find(codes.map { it.id }, code))
    }

    fun qrCount(): Int =
        if (!ownPhrases) sources.qr()?.size ?: 0
        else sources.routines().flatMap { it.triggers }.filter { it.kind == TriggerKind.QR }.distinctBy { it.source }.size

    /** Null when no network was ever saved. */
    fun wifi(ssid: String, remembered: WifiInfo?): WifiStart? {
        val networks = sources.wifi() ?: return null
        val facts = networks.map { WifiFacts(it.ssid, it.isEnabled) }
        val hit = WifiTransition.match(facts, ssid)
        val current = networks.getOrNull(facts.indexOfFirst { it === hit })
        return WifiStart(current, remembered, WifiTransition.plan(hit, remembered?.let { WifiFacts(it.ssid, it.isEnabled) }))
    }

    /** The entry to act on; null for none, or when the one that counts is switched off. */
    fun bluetooth(address: String?, name: String?): BluetoothInfo? =
        sources.bluetooth()?.let { BluetoothMatch.find(it, address, name) }?.takeIf { it.isEnabled }

    /** The entry of the region [name], switched on or not: a beacon that is still monitored fires either way. */
    fun beacon(name: String?): BeaconInfo? = sources.beacons()?.let { TriggerMatch.beacon(it, name) }

    /**
     * The beacons to monitor, each region once, the last of equal ones: the system keeps the last registration of a
     * name. The region is known by its name, its identifiers may differ.
     */
    fun beaconRegistrations(): List<BeaconInfo> = sources.beacons().orEmpty()
        .filter { it.isEnabled }
        .asReversed()
        .distinctBy { listOf(it.name, it.id, it.major, it.minor) }
        .asReversed()

    /** The place to act on; null for none, or when the one that counts is switched off. */
    fun place(id: Int): LocationInfo? = sources.places()?.let { TriggerMatch.place(it, id) }?.takeIf { it.enabled }

    /**
     * The places to register, one per id: of several the last usable one, which is what the system would keep. [build]
     * gives null for a place that cannot be registered. Null when no place was ever saved.
     */
    fun <T : Any> placeRegistrations(build: (LocationInfo) -> T?): List<T>? {
        val places = sources.places() ?: return null
        val byId = LinkedHashMap<Int, T>()
        for (place in places) if (place.enabled) build(place)?.let { byId[place.id] = it }
        return byId.values.toList()
    }

    /** What can be said, switched on or not: every phrase and alias. Null when there never was one. */
    fun phrases(): List<SpeechInfo>? = withRoutinePhrases(aliases = true)

    /** As [phrases], one entry for each phrase, for a list the user reads. */
    fun shownPhrases(): List<SpeechInfo>? = withRoutinePhrases(aliases = false)

    private fun withRoutinePhrases(aliases: Boolean): List<SpeechInfo>? {
        val listed = sources.speech()
        if (!ownPhrases) return listed
        val own = RoutinePhrases.unlisted(listed.orEmpty(), sources.routines(), aliases, normalize)
        return if (own.isEmpty()) listed else listed.orEmpty() + own
    }

    /** How many voice phrases are stored, switched on or not. */
    fun phraseCount(): Int = shownPhrases()?.size ?: 0

    /** Whether phrases of routines are missing because the routines cannot be read. */
    fun routinesUnreadable(): Boolean = ownPhrases && !sources.routinesReadable()

    /** [phraseCount] for whether voice can be opened: with unreadable routines it has that to say. */
    fun readyCount(): Int = if (routinesUnreadable()) maxOf(1, phraseCount()) else phraseCount()

    /** The starters of [kind] that routines have switched on, one per source. Nothing registers or fires from these yet. */
    fun starters(kind: TriggerKind): List<RoutineTrigger> = sources.routines()
        .filter { it.enabled }
        .flatMap { it.triggers }
        .filter { it.enabled && it.kind == kind }
        .distinctBy { it.source }

    companion object {
        /** The routines this event starts. */
        fun routinesFor(routines: List<Routine>, kind: TriggerKind, source: String, event: TriggerEvent): List<String> =
            routines.filter { routine ->
                routine.enabled &&
                    routine.triggers.any { it.enabled && it.kind == kind && it.source == source && it.event == event }
            }.map { it.id }

        /** Whether an entry's own switch action runs: no routine took it over and it has a device. */
        @JvmStatic
        fun ownRuns(ownMayFire: Boolean, switchIdx: Int): Boolean = ownMayFire && switchIdx > 0
    }
}
