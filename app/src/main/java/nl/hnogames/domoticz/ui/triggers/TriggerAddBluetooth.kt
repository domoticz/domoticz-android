package nl.hnogames.domoticz.ui.triggers

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.content.Context
import nl.hnogames.domoticz.containers.BluetoothInfo
import nl.hnogames.domoticz.permissions.Feature
import nl.hnogames.domoticz.permissions.PermissionGate
import nl.hnogames.domoticz.triggers.BluetoothMatch
import nl.hnogames.domoticz.triggers.TriggerKind

/**
 * The pure parts of adding a Bluetooth trigger: what the "Choose a device" step offers (the paired devices only, nothing is
 * scanned), the "already added" check, the suggested name and the entry to store. A new entry has the device address as its
 * id (see [BluetoothMatch]); device names come from other devices and are cleaned before they are shown.
 */
object TriggerAddBluetooth {
    /** What the step can do now, in the order the phone has to be made ready. */
    enum class Readiness { NO_HARDWARE, PERMISSION_NEEDED, OFF, READY }

    /** A paired device as the system reports it. */
    class Raw(val name: String?, val address: String?)

    /** A paired device that can be chosen: [address] is upper case and valid, [name] is cleaned (null when it has none). */
    data class Device(val address: String, val name: String?)

    private const val MAX_NAME = 64

    /** Format (zero width, direction), line and paragraph separators and private use characters: never part of a readable name. */
    private val DROPPED = setOf(CharCategory.FORMAT, CharCategory.LINE_SEPARATOR, CharCategory.PARAGRAPH_SEPARATOR, CharCategory.PRIVATE_USE)

    fun readiness(hasAdapter: Boolean, permissionGranted: Boolean, enabled: Boolean): Readiness = when {
        !hasAdapter -> Readiness.NO_HARDWARE
        !permissionGranted -> Readiness.PERMISSION_NEEDED
        !enabled -> Readiness.OFF
        else -> Readiness.READY
    }

    /**
     * Text from another device, safe to show: direction marks (see [TriggerQr]) and control or format characters are dropped,
     * whitespace is collapsed and a very long text is cut. Null when nothing readable is left.
     */
    fun displayText(raw: String?, max: Int = MAX_NAME): String? {
        if (raw == null) return null
        val kept = raw.filterNot { TriggerQr.isBidiFormat(it) || it.isISOControl() || it.category in DROPPED }
        val text = kept.replace(Regex("\\s+"), " ").trim()
        if (text.isEmpty()) return null
        return if (text.length <= max) text else text.substring(0, max - 1).trimEnd() + "…"
    }

    /** The address to store for [raw] (trimmed, upper case), or null when it is not a Bluetooth address. */
    fun normalizeAddress(raw: String?): String? = raw?.trim()?.takeIf { BluetoothMatch.isAddress(it) }?.uppercase()

    /**
     * The choosable devices: entries without a valid address are dropped, one entry per address, named devices first
     * (sorted ignoring case), then the unnamed ones by address.
     */
    fun devices(raw: Collection<Raw>): List<Device> =
        raw.mapNotNull { r -> normalizeAddress(r.address)?.let { Device(it, displayText(r.name)) } }
            .distinctBy { it.address }
            .sortedWith(compareBy<Device> { it.name == null }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.name ?: it.address })

    /** The text of one row of the list: name and address, or the address alone. */
    fun label(d: Device): String = if (d.name == null) d.address else d.name + " · " + d.address

    /**
     * The stored row that already has this device: the one bound to its address, or an old entry that has its name (the
     * rule the runtime uses). Null when none.
     */
    fun existing(rows: List<TriggerRow>, device: Device): TriggerRow? =
        rows.lastOrNull { BluetoothMatch.matches(it.draft.key.id, it.draft.name, device.address, device.name) }

    /** The name offered on the last step: the device name (or its address) and the linked device. Empty when neither is known. */
    fun suggestion(s: AddTriggerState): String =
        TriggerNameSuggestion.suggest(TriggerKind.BLUETOOTH, s.capturedLabel, s.captured, s.deviceName)

    /**
     * The entry for [s]: the address is the id, [AddTriggerState.name] the name. It is enabled only when [turnOn] is set and a
     * device is linked. [password] is the device password from the link chain (null or blank: none).
     */
    fun entry(s: AddTriggerState, serverId: String?, serverName: String?, password: String?, turnOn: Boolean): BluetoothInfo =
        BluetoothInfo().apply {
            id = s.captured
            name = s.name.trim()
            switchIdx = if (s.hasDevice) s.deviceIdx else 0
            switchName = if (s.hasDevice) s.deviceName else null
            value = if (s.hasDevice) s.value else null
            isSceneOrGroup = s.hasDevice && s.isSceneOrGroup
            switchPassword = if (s.hasDevice) password.orEmpty() else ""
            isEnabled = turnOn && s.hasDevice
            this.serverId = serverId
            this.serverName = serverName
        }
}

/** Reads the system's Bluetooth state and its paired devices once per call. No scan is started. */
object TriggerBluetoothReader {
    class Snapshot(val hasAdapter: Boolean, val permissionGranted: Boolean, val enabled: Boolean, val bonded: List<TriggerAddBluetooth.Raw>)

    // guarded by PermissionGate
    @SuppressLint("MissingPermission")
    fun read(context: Context): Snapshot {
        val app = context.applicationContext
        val adapter = (app.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter
            ?: return Snapshot(false, false, false, emptyList())
        val granted = PermissionGate.hasForeground(app, Feature.BLUETOOTH_TRIGGER)
        if (!granted) return Snapshot(true, false, false, emptyList())
        return try {
            val on = adapter.isEnabled
            val bonded = if (on) adapter.bondedDevices.orEmpty().map { TriggerAddBluetooth.Raw(it.name, it.address) } else emptyList()
            Snapshot(true, true, on, bonded)
        } catch (e: SecurityException) {
            // revoked while reading
            Snapshot(true, false, false, emptyList())
        }
    }
}
