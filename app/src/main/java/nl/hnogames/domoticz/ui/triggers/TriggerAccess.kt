package nl.hnogames.domoticz.ui.triggers

import nl.hnogames.domoticz.containers.BeaconInfo
import nl.hnogames.domoticz.containers.BluetoothInfo
import nl.hnogames.domoticz.containers.LocationInfo
import nl.hnogames.domoticz.containers.NFCInfo
import nl.hnogames.domoticz.containers.QRCodeInfo
import nl.hnogames.domoticz.containers.SpeechInfo
import nl.hnogames.domoticz.containers.WifiInfo
import nl.hnogames.domoticz.speech.SpeechClaimKey
import nl.hnogames.domoticz.speech.SpeechMatcher
import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.triggers.TriggerRunId
import java.util.Locale

/**
 * Maps one kind of stored entry to a [TriggerDraft].
 * [id] is the identifying text of an entry (null allowed); [detail] the read-only line under its name.
 * The key of an entry is its id plus which occurrence of that id it is in the list, because old saves may hold duplicate ids.
 */
class TriggerAccess<T : Any> internal constructor(
    val kind: TriggerKind,
    private val id: (T) -> String?,
    private val detail: (T) -> String,
    private val read: (T, TriggerDraft) -> TriggerDraft,
    /** Applied to an id to build its key; speech compares normalized phrases. */
    val normalizeKey: (String?) -> String? = { it },
    /** The id the last run of an entry is stored under; the key id unless the kind needs more (beacons: UUID, major, minor). */
    private val runIdOf: ((T) -> String?)? = null,
) {
    fun runId(dto: T): String? = runIdOf?.invoke(dto) ?: normalizeKey(id(dto))

    fun key(dto: T, occurrence: Int = 0): TriggerKey = TriggerKey(normalizeKey(id(dto)), occurrence)

    /** The keys of [list], in order; the second entry with the same id has occurrence 1, and so on. */
    fun keys(list: List<T>): List<TriggerKey> {
        val seen = HashMap<String?, Int>()
        return list.map { dto ->
            val k = normalizeKey(id(dto))
            val n = seen[k] ?: 0
            seen[k] = n + 1
            TriggerKey(k, n)
        }
    }

    fun toDraft(dto: T, occurrence: Int = 0): TriggerDraft {
        val base = TriggerDraft(key(dto, occurrence), detail = detail(dto), runId = runId(dto))
        return read(dto, base)
    }

    fun drafts(list: List<T>): List<TriggerDraft> {
        val keys = keys(list)
        return list.mapIndexed { i, dto -> toDraft(dto, keys[i].occurrence) }
    }

    /** The index of the entry with [key] in [list], or -1. */
    fun indexOf(list: List<T>, key: TriggerKey): Int = keys(list).indexOf(key)

    companion object {
        private fun device(d: TriggerDraft, name: String?, idx: Int, pw: String?, value: String?, scene: Boolean, enabled: Boolean, sid: String?, sname: String?) =
            d.copy(
                name = name.orEmpty(), deviceIdx = idx, deviceName = "", password = pw.orEmpty(), value = value, isSceneOrGroup = scene,
                enabled = enabled, serverId = sid, serverName = sname,
            )

        val nfc = TriggerAccess<NFCInfo>(
            TriggerKind.NFC, { it.id }, { it.id.orEmpty() },
            { o, d -> device(d, o.name, o.switchIdx, o.switchPassword, o.value, o.isSceneOrGroup, o.isEnabled, o.serverId, o.serverName).copy(deviceName = o.switchName.orEmpty()) },
        )

        val qr = TriggerAccess<QRCodeInfo>(
            TriggerKind.QR, { it.id }, { it.id.orEmpty() },
            { o, d -> device(d, o.name, o.switchIdx, o.switchPassword, o.value, o.isSceneOrGroup, o.isEnabled, o.serverId, o.serverName).copy(deviceName = o.switchName.orEmpty()) },
        )

        val wifi = TriggerAccess<WifiInfo>(
            TriggerKind.WIFI, { it.ssid }, { TriggerDisplayText.of(it.ssid) },
            { o, d -> device(d, o.name, o.switchIdx, o.switchPassword, o.value, o.isSceneOrGroup, o.isEnabled, o.serverId, o.serverName).copy(deviceName = o.switchName.orEmpty()) },
        )

        val bluetooth = TriggerAccess<BluetoothInfo>(
            TriggerKind.BLUETOOTH, { it.id }, { TriggerAddBluetooth.displayText(it.id).orEmpty() },
            { o, d -> device(d, o.name, o.switchIdx, o.switchPassword, o.value, o.isSceneOrGroup, o.isEnabled, o.serverId, o.serverName).copy(deviceName = o.switchName.orEmpty()) },
        )

        val beacon = TriggerAccess<BeaconInfo>(
            TriggerKind.BEACON, { it.id }, { TriggerAddBeacon.label(it.id, it.major, it.minor) },
            { o, d -> device(d, o.name, o.switchIdx, o.switchPassword, o.value, o.isSceneOrGroup, o.isEnabled, o.serverId, o.serverName).copy(deviceName = o.switchName.orEmpty()) },
            runIdOf = { TriggerRunId.beacon(it.id, it.major, it.minor) },
        )

        val geofence = TriggerAccess<LocationInfo>(
            TriggerKind.GEOFENCE, { it.id.toString() }, { TriggerDetail.geofence(it.radius, addressText(it)) },
            { o, d ->
                device(d, o.name, o.switchIdx, o.switchPassword, o.value, o.isSceneOrGroup, o.enabled, o.serverId, o.serverName)
                    .copy(deviceName = o.switchName.orEmpty(), radius = o.radius, latLng = o.location)
            },
        )

        /**
         * Speech: the key is the normalized phrase, compared the way the matcher does. The run id is what routines and
         * claims know the phrase by ([SpeechClaimKey]); [claimed] gives the ids they use.
         */
        fun speech(
            normalize: (String?) -> String = SpeechMatcher("", "", Locale.getDefault())::normalize,
            claimed: () -> Set<String> = { emptySet() },
        ) = TriggerAccess<SpeechInfo>(
            TriggerKind.SPEECH, { it.id }, { TriggerDisplayText.of(it.id) },
            { o, d -> device(d, o.name, o.switchIdx, o.switchPassword, o.value, o.isSceneOrGroup, o.isEnabled, o.serverId, o.serverName).copy(deviceName = o.switchName.orEmpty()) },
            normalizeKey = { if (it == null) null else normalize(it) },
            runIdOf = { SpeechClaimKey.of(it.id, normalize, claimed) },
        )

        private fun addressText(o: LocationInfo): String? = try {
            o.address?.getAddressLine(0)
        } catch (e: Exception) {
            null
        }
    }
}

/** The read-only detail line of each kind; plain text, so it is testable without Android. */
object TriggerDetail {
    fun beacon(uuid: String?, major: Int, minor: Int) = "${uuid.orEmpty()} · $major/$minor"

    fun geofence(radius: Int, address: String?) = if (address.isNullOrBlank()) "$radius m" else "$radius m · ${address.trim()}"
}
