package nl.hnogames.domoticz.ui.triggers

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.Handler
import android.os.Looper
import androidx.core.location.LocationManagerCompat
import nl.hnogames.domoticz.containers.BeaconInfo
import nl.hnogames.domoticz.permissions.Feature
import nl.hnogames.domoticz.permissions.PermissionGate
import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.ui.BeaconInput
import org.altbeacon.beacon.Identifier

/**
 * The pure parts of adding a beacon trigger: reading a beacon from an advertisement, the list of beacons seen by a scan, the check
 * of a typed beacon (with [BeaconInput]), the "already added" check, the suggested name and the entry to store.
 *
 * Everything a scan returns comes from other devices and is untrusted: an advertisement is only read when it has the exact shape
 * of an iBeacon or AltBeacon, the list is bounded, and the UUID that is shown goes through [TriggerDisplayText]. The stored UUID is the raw one.
 * A beacon is the UUID with its major and minor: two beacons with one UUID are two entries.
 */
object TriggerAddBeacon {
    /** A beacon as it was read: [uuid] is lower case with dashes, [major] and [minor] are 0..65535. */
    data class Seen(val uuid: String, val major: Int, val minor: Int)

    private const val APPLE = 0x004C
    private const val HEX = "0123456789abcdef"

    /**
     * The beacon in the manufacturer data of an advertisement ([manufacturer]: company id to the bytes after it), or null.
     * iBeacon is company 0x004C with 02 15, 16 bytes UUID, 2 bytes major, 2 bytes minor and the power byte (23 bytes). AltBeacon is
     * BE AC, the same three ids and the power byte and a reserved byte (24 bytes), from any company.
     */
    fun parse(manufacturer: Map<Int, ByteArray>): Seen? {
        for ((company, data) in manufacturer) {
            val ibeacon = company == APPLE && data.size == 23 && data[0] == 0x02.toByte() && data[1] == 0x15.toByte()
            val altbeacon = data.size == 24 && data[0] == 0xBE.toByte() && data[1] == 0xAC.toByte()
            if (ibeacon || altbeacon) return Seen(uuidOf(data, 2), unsigned16(data, 18), unsigned16(data, 20))
        }
        return null
    }

    private fun unsigned16(b: ByteArray, at: Int): Int = ((b[at].toInt() and 0xFF) shl 8) or (b[at + 1].toInt() and 0xFF)

    private fun uuidOf(b: ByteArray, at: Int): String {
        val hex = StringBuilder(32)
        for (i in at until at + 16) {
            val v = b[i].toInt() and 0xFF
            hex.append(HEX[v shr 4]).append(HEX[v and 0x0F])
        }
        return hex.substring(0, 8) + "-" + hex.substring(8, 12) + "-" + hex.substring(12, 16) + "-" + hex.substring(16, 20) + "-" + hex.substring(20)
    }

    /**
     * The beacons a scan has seen, at most [max] (a nearby device can send any number of different beacons). One entry per
     * UUID, major and minor; a beacon seen again keeps its strongest signal. When full, a new beacon replaces the weakest one only if it is stronger.
     */
    class Collector(private val max: Int = MAX_FOUND) {
        private val rssi = LinkedHashMap<Seen, Int>()

        /** True when the set of beacons changed (a new one was kept). */
        fun add(seen: Seen, signal: Int): Boolean {
            val key = seen.copy(uuid = seen.uuid.lowercase())
            val old = rssi[key]
            if (old != null) {
                if (signal > old) rssi[key] = signal
                return false
            }
            if (rssi.size >= max) {
                val weakest = rssi.entries.minByOrNull { it.value } ?: return false
                if (signal <= weakest.value) return false
                rssi.remove(weakest.key)
            }
            rssi[key] = signal
            return true
        }

        /** Strongest signal first; equal signals in the order they were seen. */
        fun list(): List<Seen> = rssi.entries.sortedByDescending { it.value }.map { it.key }

        fun clear() = rssi.clear()

        val size: Int get() = rssi.size
    }

    const val MAX_FOUND = 30

    /** A scan stops by itself after this long. */
    const val SCAN_MS = 30_000L

    /** What the step can do now, in the order the phone has to be made ready (the same as for Bluetooth). */
    fun readiness(hasScanner: Boolean, permissionGranted: Boolean, enabled: Boolean): TriggerAddBluetooth.Readiness =
        TriggerAddBluetooth.readiness(hasScanner, permissionGranted, enabled)

    /** A scan may only run while the beacon capture step is in front (resumed): anywhere else it must be stopped. */
    fun scanMayRun(s: AddTriggerState, resumed: Boolean): Boolean = resumed && s.kind == TriggerKind.BEACON && s.step == AddStep.CAPTURE

    /**
     * Whether the monitor of the app can use [uuid]: the runtime builds a region from it with the beacon library, which refuses text that is
     * not a UUID, a hex or a decimal number. A beacon that it refuses would stop the monitoring of the beacons after it.
     */
    fun runtimeUsable(uuid: String): Boolean = try {
        Identifier.parse(uuid)
        true
    } catch (e: RuntimeException) {
        false
    }

    /** What a typed beacon gave: a field that is null is invalid. [uuid] is trimmed. */
    class Manual(val uuid: String?, val major: Int?, val minor: Int?) {
        val valid: Boolean get() = uuid != null && major != null && minor != null
    }

    /** The check of the typed fields, with the rules of [BeaconInput] (major and minor may be empty: 0) and the one of [runtimeUsable]. */
    fun manual(uuid: CharSequence?, major: CharSequence?, minor: CharSequence?): Manual {
        val id = uuid?.toString()?.trim().orEmpty()
        return Manual(
            id.takeIf { BeaconInput.isUuidValid(it) && runtimeUsable(it) },
            BeaconInput.parseNumber(major),
            BeaconInput.parseNumber(minor),
        )
    }

    /** UUIDs are compared ignoring case and dashes (the library does the same). */
    fun sameUuid(a: String?, b: String?): Boolean = a != null && b != null && flat(a) == flat(b)

    private fun flat(uuid: String) = uuid.trim().replace("-", "").lowercase()

    /** The text of one beacon in a list: UUID (made safe to show) and major/minor. */
    fun label(uuid: String?, major: Int, minor: Int): String = TriggerDetail.beacon(TriggerDisplayText.of(uuid), major, minor)

    /** The stored row that already has this beacon (same UUID, major and minor), or null. */
    fun existing(rows: List<TriggerRow>, uuid: String?, major: Int, minor: Int): TriggerRow? =
        rows.lastOrNull { sameUuid(it.draft.key.id, uuid) && it.draft.detail == label(it.draft.key.id, major, minor) }

    /**
     * The name offered on the last step: the start of the UUID, major/minor and the linked device, made different from [taken]
     * (the region of a beacon is its name, see [TriggerValidation.isDuplicateBeaconName]). Empty when no beacon is captured.
     */
    fun suggestion(s: AddTriggerState, taken: List<String?>): String {
        val id = s.captured?.trim().orEmpty()
        if (id.isEmpty()) return ""
        val head = TriggerDisplayText.of(id.substringBefore('-'), TriggerNameSuggestion.MAX_PART)
        return uniqueName(TriggerNameSuggestion.suggest(TriggerKind.BEACON, "$head ${s.major}/${s.minor}", null, s.deviceName), taken)
    }

    /** [base], or [base] with " 2", " 3", ... when another beacon has it already. Blank stays blank. */
    fun uniqueName(base: String, taken: List<String?>): String {
        if (!TriggerValidation.isDuplicateBeaconName(taken, base)) return base
        var n = 2
        while (TriggerValidation.isDuplicateBeaconName(taken, "$base $n")) n++
        return "$base $n"
    }

    /**
     * The entry for [s]: the UUID is the id. It is enabled only when [turnOn] is set and a device is linked. [password] is the
     * device password from the link chain (null or blank: none).
     */
    fun entry(s: AddTriggerState, serverId: String?, serverName: String?, password: String?, turnOn: Boolean): BeaconInfo =
        BeaconInfo().apply {
            id = s.captured
            major = s.major
            minor = s.minor
            name = s.name.trim()
            switchIdx = if (s.hasDevice) s.deviceIdx else 0
            switchName = if (s.hasDevice) s.deviceName else null
            value = if (s.hasDevice) s.value else null
            isSceneOrGroup = s.hasDevice && s.isSceneOrGroup
            switchPassword = if (s.hasDevice) password.orEmpty() else ""
            isEnabled = turnOn && s.enabledOnSave
            this.serverId = serverId
            this.serverName = serverName
        }
}

/** Reads the state a beacon scan needs. Nothing is started. */
object TriggerBeaconReader {
    class Snapshot(val readiness: TriggerAddBluetooth.Readiness, val locationServicesOn: Boolean)

    fun read(context: Context): Snapshot {
        val app = context.applicationContext
        val adapter = (app.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter
        val hasLe = app.packageManager.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE)
        val granted = PermissionGate.hasForeground(app, Feature.BEACON)
        val enabled = try {
            adapter?.isEnabled == true
        } catch (e: SecurityException) {
            false
        }
        val location = app.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        val servicesOn = location == null || LocationManagerCompat.isLocationEnabled(location)
        return Snapshot(TriggerAddBeacon.readiness(adapter != null && hasLe, granted, enabled), servicesOn)
    }
}

/**
 * One foreground Bluetooth LE scan for the beacon step. It starts only from [start] (a user tap), reports each beacon read from an
 * advertisement through [onSeen] (on the main thread), stops by itself after [TriggerAddBeacon.SCAN_MS], and always through [stop],
 * which the screen calls when the step is left, the screen pauses or stops, and before saving. [onStopped] runs after every stop.
 * It is separate from the monitor of the app (the beacon library), which it never touches.
 */
class TriggerBeaconScanner(
    context: Context,
    private val onSeen: (TriggerAddBeacon.Seen, Int) -> Unit,
    private val onStopped: () -> Unit,
) {
    private val app = context.applicationContext
    private val handler = Handler(Looper.getMainLooper())
    private var callback: ScanCallback? = null
    private var scanner: BluetoothLeScanner? = null
    private val timeout = Runnable { stop() }

    val running: Boolean get() = callback != null

    /** False when the scan could not be started (no permission, Bluetooth off, no scanner). */
    // guarded by PermissionGate
    @SuppressLint("MissingPermission")
    fun start(): Boolean {
        if (callback != null) return true
        if (!PermissionGate.hasForeground(app, Feature.BEACON)) return false
        return try {
            val adapter: BluetoothAdapter = (app.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter ?: return false
            val le = adapter.bluetoothLeScanner ?: return false
            val cb = object : ScanCallback() {
                override fun onScanResult(callbackType: Int, result: ScanResult) {
                    if (callback !== this) return
                    handle(result)
                }

                override fun onBatchScanResults(results: MutableList<ScanResult>) {
                    if (callback !== this) return
                    results.forEach { handle(it) }
                }

                override fun onScanFailed(errorCode: Int) {
                    if (callback === this) stop()
                }
            }
            le.startScan(null, ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), cb)
            scanner = le
            callback = cb
            handler.postDelayed(timeout, TriggerAddBeacon.SCAN_MS)
            true
        } catch (e: SecurityException) {
            false
        } catch (e: IllegalStateException) {
            false
        }
    }

    private fun handle(result: ScanResult) {
        val data = result.scanRecord?.manufacturerSpecificData ?: return
        val map = HashMap<Int, ByteArray>()
        for (i in 0 until data.size()) data.valueAt(i)?.let { map[data.keyAt(i)] = it }
        TriggerAddBeacon.parse(map)?.let { onSeen(it, result.rssi) }
    }

    /** Stops the scan and its timer. Safe to call when nothing runs (then [onStopped] is not called). */
    @SuppressLint("MissingPermission")
    fun stop() {
        handler.removeCallbacks(timeout)
        val cb = callback ?: return
        callback = null
        try {
            scanner?.stopScan(cb)
        } catch (e: Exception) {
            // Bluetooth went off or the permission was revoked: the system has ended the scan then
        }
        scanner = null
        onStopped()
    }
}
