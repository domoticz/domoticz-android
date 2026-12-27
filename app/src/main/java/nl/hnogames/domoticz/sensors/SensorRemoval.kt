package nl.hnogames.domoticz.sensors

import nl.hnogames.domoticzapi.Containers.HardwareInfo
import nl.hnogames.domoticzapi.Containers.ServerInfo

/** A device which may be deleted, with the name it has on the server now. */
class Removable(val sensor: PhoneSensor, val idx: Int, val name: String)

/**
 * What the user is asked about. [unsure] devices are there and are not certainly ours; those in [gone] are no longer
 * on the server, and are only forgotten. [entry] says that the phone's own entry, its hardware, is to be removed too.
 */
class RemovalPlan(
    val devices: List<Removable>, val unsure: Int, val gone: List<Removable> = emptyList(), val entry: Boolean = false,
)

/** DOUBTFUL: the server's answer cannot be relied on. */
enum class RemovalEnd { DONE, NO_RIGHTS, SIGN_IN, NO_CONNECTION, FAILED, DOUBTFUL }

/** [entry] says that the hardware was deleted, [entryKept] that it stays as something else is in it. */
class RemovalResult(
    val removed: Int, val kept: Int, val end: RemovalEnd, val entry: Boolean = false, val entryKept: Boolean = false,
)

/**
 * Deletes devices of this install, only when the user asks. A device is deleted when the server shows right before that
 * it is the stored one, in virtual hardware with this install's own code. Hardware of another phone, also one which was
 * continued with, is never touched. The first failure ends it.
 *
 * The caller turns the sensors off first and keeps runs away.
 */
class SensorRemoval(
    private val store: SensorStore,
    private val api: VirtualDevices,
    private val target: ServerInfo,
    private val servers: List<ServerInfo>,
) {
    /** What would be deleted, for [only] or for every sensor. Null when the server's answer is doubtful. */
    fun plan(only: PhoneSensor?): RemovalPlan? {
        if (api.signInAwaited()) throw DeviceException(DeviceFailure.SIGN_IN)
        val record = record()
        val stored = record.devices.filter { (sensor, device) -> (only == null || sensor == only) && device.ref != null }
        if (stored.isEmpty() && (only != null || record.hardwareIdx == null)) return RemovalPlan(emptyList(), 0)
        val hardware = api.hardware()
        if (hardware.isEmpty()) return null
        if (stored.isEmpty()) return RemovalPlan(emptyList(), 0, entry = stranded(record, hardware))
        val listed = api.completeDevices(stored.values.map { it.ref!!.idx })
        var unsure = 0
        val gone = ArrayList<Removable>()
        val devices = PhoneSensor.values().mapNotNull { sensor ->
            val ref = stored[sensor]?.ref ?: return@mapNotNull null
            val found = find(listed, ref.idx)
            if (found == null) {
                gone += Removable(sensor, ref.idx, stored.getValue(sensor).name)
                return@mapNotNull null
            }
            if (!proven(sensor, record, hardware, listed)) {
                unsure++
                return@mapNotNull null
            }
            Removable(sensor, ref.idx, found.name)
        }
        if (gone.isNotEmpty()) mayTellGone()
        return RemovalPlan(devices, unsure, gone, entry = only == null && goes(hardware, devices))
    }

    /** Whether the phone's own entry will be empty once [devices] are deleted: else it is not said to be removed. */
    private fun goes(hardware: List<HardwareInfo>, devices: List<Removable>): Boolean {
        val own = hardware.filter(::isOwn).map { it.idx }
        if (own.isEmpty()) return false
        val all = api.completeDevices()
        return all.isNotEmpty() && all.none { device ->
            !device.isScene && device.hardwareIdx in own && devices.none { it.idx == device.idx }
        }
    }

    /**
     * Whether the hardware of this server is left over without any device of ours: it is gone already and only has to be
     * forgotten, or it is ours and empty. Hardware which was continued with is not this install's.
     */
    private fun stranded(record: ServerRecord, hardware: List<HardwareInfo>): Boolean {
        if (record.code != null) return false
        val recorded = hardware.firstOrNull { it.idx == record.hardwareIdx } ?: return true
        if (!isOwn(recorded)) return false
        val all = api.completeDevices()
        return all.isNotEmpty() && all.none { !it.isScene && it.hardwareIdx == recorded.idx }
    }

    /** An account which is no administrator can be given part of the list only, so a missing device proves nothing. */
    private fun mayTellGone() {
        if (!api.admin()) throw DeviceException(DeviceFailure.FORBIDDEN)
    }

    /**
     * Deletes the devices of [plan], each after reading it again. Without [only] also the hardware, once it is empty.
     */
    fun remove(plan: RemovalPlan, only: PhoneSensor?): RemovalResult {
        var removed = 0
        var kept = plan.unsure
        var entry = false
        var entryKept = false
        fun result(end: RemovalEnd) = RemovalResult(removed, kept, end, entry, entryKept)
        try {
            for ((item, asked) in plan.devices.map { it to true } + plan.gone.map { it to false }) {
                val hardware = api.hardware()
                if (hardware.isEmpty()) return result(RemovalEnd.DOUBTFUL)
                val record = record()
                val ref = record.devices[item.sensor]?.ref
                if (ref == null || ref.idx != item.idx) {
                    kept++
                    continue
                }
                val listed = api.completeDevices(listOf(ref.idx))
                if (find(listed, ref.idx) != null) {
                    // one which came back was not asked about
                    if (!asked || !proven(item.sensor, record, hardware, listed)) {
                        kept++
                        continue
                    }
                    try {
                        api.deleteDevice(ref.idx)
                    } catch (e: DeviceException) {
                        // the reply can be lost after the device is gone
                        if (mayReadAgain(e) && isGone(ref.idx)) {
                            forget(item.sensor)
                            removed++
                        }
                        throw e
                    }
                } else {
                    mayTellGone()
                }
                forget(item.sensor)
                if (asked) removed++
            }
            if (only == null) removeHardware(deleted = { entry = true }, stays = { entryKept = true })
        } catch (e: DeviceException) {
            return result(
                when (e.failure) {
                    DeviceFailure.FORBIDDEN -> RemovalEnd.NO_RIGHTS
                    DeviceFailure.SIGN_IN -> RemovalEnd.SIGN_IN
                    DeviceFailure.NO_CONNECTION, DeviceFailure.SERVER_ERROR -> RemovalEnd.NO_CONNECTION
                    else -> RemovalEnd.FAILED
                },
            )
        }
        return result(RemovalEnd.DONE)
    }

    private fun record(): ServerRecord = store.record(target, servers) ?: throw DeviceException(DeviceFailure.FAILED)

    private fun installCode(): String? = store.state()?.installCode

    private fun isOwn(hardware: HardwareInfo): Boolean {
        val code = installCode() ?: return false
        return hardware.type == VIRTUAL_HARDWARE && SensorIdentity.codeOf(hardware.name) == code
    }

    private fun find(listed: List<ListedDevice>, idx: Int) = listed.firstOrNull { !it.isScene && it.idx == idx }

    private fun proven(
        sensor: PhoneSensor, record: ServerRecord, hardware: List<HardwareInfo>, listed: List<ListedDevice>,
    ): Boolean {
        val code = installCode() ?: return false
        val device = record.devices[sensor] ?: return false
        val ref = device.ref ?: return false
        // the number of another sensor's device: the server gave it out again
        val shared = record.devices.any { (other, it) ->
            other != sensor && (it.ref?.idx == ref.idx || it.createdIdx == ref.idx)
        }
        if (shared || SensorIdentity.check(ref, device.name, code, listed) != Ownership.OWN) return false
        return listed.filter { !it.isScene && it.idx == ref.idx }.all { found ->
            SensorIdentity.codeOf(found.hardwareName) == code &&
                hardware.any { it.idx == found.hardwareIdx && isOwn(it) }
        }
    }

    private fun mayReadAgain(e: DeviceException) =
        e.failure != DeviceFailure.FORBIDDEN && e.failure != DeviceFailure.SIGN_IN

    private fun isGone(idx: Int): Boolean = try {
        find(api.completeDevices(listOf(idx)), idx) == null && api.hardware().isNotEmpty()
    } catch (e: DeviceException) {
        false
    }

    private fun forget(sensor: PhoneSensor) = save { it.copy(devices = it.devices - sensor) }

    private fun save(change: (ServerRecord) -> ServerRecord) {
        if (!store.update(target, servers, change)) throw DeviceException(DeviceFailure.FAILED)
    }

    /**
     * getdevices never lists a Temp+Rain device, not even with every option, so one which the user put into our hardware
     * cannot be seen here and is deleted along with it.
     */
    private fun removeHardware(deleted: () -> Unit, stays: () -> Unit) {
        val listed = api.hardware()
        if (listed.isEmpty()) return
        // one which is no longer there, as after a lost reply, is only forgotten
        val recorded = record().hardwareIdx
        if (recorded != null && listed.none { it.idx == recorded }) {
            save { it.copy(hardwareName = null, hardwareIdx = null, code = null) }
        }
        val own = listed.filter(::isOwn)
        if (own.isEmpty()) return
        val all = api.completeDevices()
        // a list without anything proves nothing: the hardware stays
        if (all.isEmpty()) return
        for (hardware in own) {
            if (all.any { !it.isScene && it.hardwareIdx == hardware.idx }) {
                stays()
                continue
            }
            api.deleteHardware(hardware.idx)
            deleted()
            save {
                if (it.hardwareIdx != hardware.idx) it
                else it.copy(hardwareName = null, hardwareIdx = null, code = null)
            }
        }
    }

    private companion object {
        /** Domoticz's "Dummy" hardware, which holds virtual devices. */
        const val VIRTUAL_HARDWARE = 15
    }
}
