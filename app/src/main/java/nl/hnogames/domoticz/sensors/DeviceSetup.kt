package nl.hnogames.domoticz.sensors

import nl.hnogames.domoticz.sensors.source.SensorReader
import nl.hnogames.domoticzapi.Containers.HardwareInfo
import java.util.Random

/**
 * Makes what a server does not have yet. It looks before it creates, and stores each name before the request and each
 * idx right after it, so that a lost reply or a process which dies never leads to a second one.
 */
internal class DeviceSetup(
    private val run: RunContext,
    private val random: Random,
    private val clock: () -> Long,
    private val limits: RunLimits,
    private val reader: SensorReader,
    /** What the sensor would send now. */
    private val value: (PhoneSensor) -> SensorValue?,
    /** Whether the user's choice keeps the sensor's value back now. */
    private val held: (PhoneSensor) -> Boolean = { false },
) {
    /** Ends creating, and nothing else: the devices which there already are still get their values. */
    private class Refused(val result: SensorResult) : Exception()

    /** The devices made or found again here, each as the server just listed it. */
    val made = HashMap<PhoneSensor, DeviceRef>()

    /** Whether devices were left for a run which follows. */
    var more = false
        private set
    private var created = 0
    /** Whether a device was made which the server does not show. */
    private var unseen = false
    private var serverErrors = 0
    private var errorsInRow = 0

    /**
     * Creates the devices of the chosen sensors which have none. [verified] are the stored devices which proved to be
     * ours just now. Null when nothing is left to say, else what the user has to know.
     */
    fun setUp(verified: List<DeviceRef>, defaultPhoneName: String): SensorResult? {
        val missing = run.active().filter { run.record().devices[it]?.ref == null }
        if (missing.isEmpty()) return null
        val record = run.record()
        if (record.creationRefused) return SensorResult.NO_RIGHTS
        val due = missing.filterNot { sensor ->
            record.devices[sensor]?.let { SensorBackoff.waiting(it.refusals, it.refusedAt, clock()) } == true
        }
        // what was told when it was refused stays
        val refused = if (run.state().lastResult == SensorResult.FAILED) SensorResult.FAILED else SensorResult.REFUSED
        if (due.isEmpty()) return refused
        // before anything is asked: a sensor which stays without a value would cost the lists in every run. One which
        // was asked for already is looked for whatever it says.
        reader.prepare(due.filterNot(held))
        val pending = due.filter { record.devices[it]?.createdIdx != null || (!held(it) && readable(it)) }
        if (pending.isEmpty()) return refused.takeIf { due.size < missing.size }
        // nothing can be made while the hardware is rejected
        if (record.hardwareIdx == null &&
            SensorBackoff.waiting(record.hardwareRefusals, record.hardwareRefusedAt, clock())
        ) return refused
        return try {
            create(record, pending, verified, defaultPhoneName)
                ?: SensorResult.FAILED.takeIf { unseen || serverErrors > 0 }
                ?: refused.takeIf { due.size < missing.size }
        } catch (e: Refused) {
            e.result
        }
    }

    private fun create(
        record: ServerRecord, pending: List<PhoneSensor>, verified: List<DeviceRef>, defaultPhoneName: String,
    ): SensorResult? {
        val code = record.code ?: run.store.installCode(random) ?: throw StopRun()
        var phone = record.hardwareName?.let(SensorIdentity::phoneNameOf)
            ?: run.state().phoneName ?: defaultPhoneName
        run.mayAsk()
        run.asked = true
        val hardware = run.api.hardware()

        val hardwareIdx: Int
        val stored = record.hardwareIdx
        if (stored != null) {
            if (!confirmed(hardware.firstOrNull { it.idx == stored }, code, verified)) return SensorResult.HARDWARE_UNKNOWN
            hardwareIdx = stored
        } else {
            val virtual = hardware.filter { it.type == VIRTUAL_HARDWARE }
            val own = SensorIdentity.ownHardware(virtual, code)
            if (own != null) {
                // its devices carry this name, also when the app was told another one since
                phone = SensorIdentity.phoneNameOf(own.name) ?: phone
                run.save { it.copy(hardwareName = own.name, hardwareIdx = own.idx) }
                hardwareIdx = own.idx
            } else {
                if (record.hardwareName == null && !record.addAsNew) {
                    val others = SensorIdentity.foreignHardware(virtual, code)
                    if (others.isNotEmpty()) {
                        run.save { it.copy(found = others.map { other -> FoundPhone(other.idx, other.name) }) }
                        return SensorResult.EXISTING_PHONE
                    }
                }
                hardwareIdx = addHardware(SensorIdentity.hardwareName(phone, code))
            }
        }
        if (run.state().phoneName == null) run.store.setPhoneName(phone)
        createDevices(pending, hardwareIdx, phone)
        return null
    }

    /** Domoticz does not check where it creates a device, so a stored hardware idx has to prove that it is ours. */
    private fun confirmed(hardware: HardwareInfo?, code: String, verified: List<DeviceRef>): Boolean {
        if (hardware == null || hardware.type != VIRTUAL_HARDWARE) return false
        val found = SensorIdentity.codeOf(hardware.name)
        // renamed by the user: then a device of ours has to be in it
        return found == code || (found == null && verified.any { it.hardwareIdx == hardware.idx })
    }

    private fun addHardware(name: String): Int {
        run.save { it.copy(hardwareName = name, found = emptyList()) }
        run.mayAsk()
        val idx = creating(undo = { it.copy(hardwareName = null) }, rejected = ::waitLongerForHardware) {
            run.api.addHardware(name)
        }
        run.save { it.copy(hardwareIdx = idx, hardwareRefusals = 0, hardwareRefusedAt = 0) }
        return idx
    }

    private fun createDevices(pending: List<PhoneSensor>, hardwareIdx: Int, phone: String) {
        var listed: List<ListedDevice>? = null
        for (sensor in pending) {
            if (!run.sends(sensor)) continue
            val all = listed ?: run.api.allDevices().also { listed = it }
            try {
                val before = run.record().devices[sensor]
                val former = SensorIdentity.formerNames(phone, sensor)
                // one which was not made yet gets today's name
                val name = before?.name?.takeUnless { it in former } ?: SensorIdentity.deviceName(phone, sensor)
                // one made by an earlier version keeps its name, and is not made a second time
                val names = (listOfNotNull(before?.name, name) + former).distinct()
                fun among(devices: List<ListedDevice>) =
                    names.firstNotNullOfOrNull { SensorIdentity.existingDevice(devices, hardwareIdx, it, sensor) }
                val asked = before?.createdIdx
                var found = among(all) ?: asked?.let { among(read(it)) }
                if (found == null) {
                    if (asked != null) {
                        // another one would be a second, and each retry would add one more
                        waitLonger(sensor)
                        unseen = true
                        continue
                    }
                    // no device for what this phone cannot tell or may not send now; a later run may be able to
                    if (held(sensor) || !readable(sensor)) continue
                    if (created >= limits.creations) {
                        more = true
                        continue
                    }
                    if (run.outOfTime()) return
                    created++
                    run.save {
                        val asking = StoredDevice(
                            name, refusals = before?.refusals ?: 0, refusedAt = before?.refusedAt ?: 0,
                            hide = true, hideAt = clock(),
                        )
                        it.with(sensor, asking)
                    }
                    if (!run.sends(sensor)) continue
                    // a device which was not made leaves nothing to hide: one found by this name later is another's
                    val notMade = { record: ServerRecord -> record.changed(sensor) { it.copy(hide = false) } }
                    val idx = creating(undo = notMade, rejected = { waitLonger(sensor) }) {
                        run.api.createDevice(hardwareIdx, name, sensor.type)
                    }
                    errorsInRow = 0
                    run.save { record -> record.changed(sensor) { it.copy(createdIdx = idx) } }
                    // the next run finds it by its name
                    if (!run.sends(sensor)) continue
                    found = read(idx).firstOrNull { it.hardwareIdx == hardwareIdx }
                    if (found == null) {
                        waitLonger(sensor)
                        throw Refused(SensorResult.FAILED)
                    }
                }
                val ref = DeviceRef(found.idx, found.hardwareIdx, found.type, found.subType)
                // one found by its name is hidden only when this app's request for it got no answer
                run.save { record ->
                    val was = record.devices[sensor]
                    record.with(
                        sensor, StoredDevice(found.name, ref, hide = was?.hide == true, hideAt = was?.hideAt ?: 0),
                    )
                }
                made[sensor] = ref
                hide(sensor, ref, found)
            } catch (e: DeviceException) {
                if (e.failure != DeviceFailure.SERVER_ERROR) throw e
                // skipped, and it waits longer every time; a server which fails for one after the other ends creating
                waitLonger(sensor)
                serverErrors++
                if (++errorsInRow >= SensorBackoff.SERVER_ERRORS) throw Refused(SensorResult.FAILED)
            }
        }
    }

    private fun read(idx: Int) = run.api.devices(listOf(idx)).filter { !it.isScene && it.idx == idx }

    private fun readable(sensor: PhoneSensor) = value(sensor) != null

    /**
     * Makes a device which this app made "not used", once, with a fitting icon for a switch. [ref] has to be proven to
     * be ours, and [listed] is that device as the server showed it. A request which fails is tried again for about a
     * day. It is dropped sooner when the server shows that nothing is left to do, or that the user chose otherwise.
     */
    fun hide(sensor: PhoneSensor, ref: DeviceRef, listed: ListedDevice?) {
        val device = run.record().devices[sensor] ?: return
        if (!device.hide || !run.sends(sensor)) return
        val icon = sensor.icon
        val image = listed?.customImage
        val chosenByUser = image != null && image != (icon ?: 0) && (image != 0 || device.iconSet)
        if (clock() - device.hideAt !in 0..HIDE_WAIT || listed?.used == false || chosenByUser) return forget(sensor)
        // the icon first: the request which sets it leaves the device used
        if (icon != null && !device.iconSet) {
            if (!settled { run.api.setIcon(ref.idx, device.name, icon) }) return
            run.save { record -> record.changed(sensor) { it.copy(iconSet = true) } }
        }
        if (!run.sends(sensor)) return
        if (settled { run.api.setUnused(ref.idx) }) forget(sensor)
    }

    private fun forget(sensor: PhoneSensor) =
        run.save { record -> record.changed(sensor) { it.copy(hide = false, iconSet = false) } }

    /** False when it is worth asking again. */
    private fun settled(request: () -> Unit): Boolean = try {
        request()
        true
    } catch (e: DeviceException) {
        when (e.failure) {
            DeviceFailure.FORBIDDEN -> mayNotHide()
            DeviceFailure.REJECTED -> true
            DeviceFailure.SERVER_ERROR, DeviceFailure.FAILED -> false
            else -> throw e
        }
    }

    /**
     * A 403 can start a login, so it ends the run, and none of the devices is asked again. As for a refused value, an
     * account which never got anything through waits longer.
     */
    private fun mayNotHide(): Nothing {
        val accepted = run.record().accepted
        val now = clock()
        run.save { record ->
            val kept = record.copy(devices = record.devices.mapValues { it.value.copy(hide = false, iconSet = false) })
            if (accepted) kept else kept.copy(authFailures = kept.authFailures + 1, failedAt = now)
        }
        throw StopRun(if (accepted) SensorResult.OK else SensorResult.NO_SWITCH_RIGHTS)
    }

    private fun waitLongerForHardware() {
        val now = clock()
        run.save { it.copy(hardwareRefusals = it.hardwareRefusals + 1, hardwareRefusedAt = now) }
    }

    /** So that a device which is refused every time is not asked for in every run. */
    private fun waitLonger(sensor: PhoneSensor) {
        val now = clock()
        run.save { record ->
            record.changed(sensor) { it.copy(refusals = it.refusals + 1, refusedAt = now) }
        }
    }

    /**
     * A 403 ends creating until the user asks again. [undo] takes back what was stored before the request, [rejected]
     * notes a request which the server turned down.
     */
    private fun creating(
        undo: (ServerRecord) -> ServerRecord = { it }, rejected: () -> Unit = {}, request: () -> Int,
    ): Int = try {
        request()
    } catch (e: DeviceException) {
        when (e.failure) {
            DeviceFailure.FORBIDDEN -> {
                run.save { undo(it).copy(creationRefused = true) }
                throw Refused(SensorResult.NO_RIGHTS)
            }
            DeviceFailure.REJECTED -> {
                run.save(undo)
                rejected()
                throw Refused(SensorResult.REFUSED)
            }
            else -> throw e
        }
    }

    private companion object {
        /** The "Dummy" hardware. */
        const val VIRTUAL_HARDWARE = 15

        /** How long making a device "not used" is tried. */
        const val HIDE_WAIT = 24 * 60 * 60_000L
    }
}
