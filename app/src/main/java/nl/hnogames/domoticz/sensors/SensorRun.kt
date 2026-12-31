package nl.hnogames.domoticz.sensors

import nl.hnogames.domoticz.sensors.source.HomeSource
import nl.hnogames.domoticz.sensors.source.SensorReader
import nl.hnogames.domoticzapi.Containers.ServerInfo
import nl.hnogames.domoticzapi.Utils.ServerMatch
import java.util.Random

/** Ends a run. [result] is what to tell the user, or null when there is nothing to tell. */
internal class StopRun(val result: SensorResult? = null) : Exception()

/**
 * What a run works with. The master switch, the chosen server and each sensor's choice are read again before every
 * request, so that turning something off counts at once.
 */
internal class RunContext(
    val store: SensorStore,
    val api: VirtualDevices,
    private val chosen: ChosenServer,
    val target: ServerInfo,
    val servers: List<ServerInfo>,
    private val paused: () -> Boolean,
    private val stopped: () -> Boolean,
    val outOfTime: () -> Boolean,
) {
    /** Throws when nothing may be asked any more. */
    fun state(): SensorState {
        val state = store.state()
        if (stopped() || state == null || !state.on || state.server?.id != chosen.id ||
            state.server?.name != chosen.name
        ) throw StopRun()
        return state
    }

    fun active(): List<PhoneSensor> {
        val state = state()
        val paused = paused()
        return PhoneSensor.values().filter { SensorPolicy.sends(it, state.chosen(it), paused) }
    }

    fun sends(sensor: PhoneSensor): Boolean = sensor in active()

    fun mayAsk() {
        if (active().isEmpty()) throw StopRun()
    }

    fun record(): ServerRecord = store.record(target, servers) ?: throw StopRun()

    /** Whether this run asked the server anything. */
    var asked = false

    /** Nothing more is asked when what was done cannot be kept. */
    fun save(change: (ServerRecord) -> ServerRecord) {
        if (!store.update(target, servers, change)) throw StopRun()
    }
}

/**
 * One run: check the stored devices, make the missing ones, send what is due. A value only ever goes to a device which
 * proved to be ours in this run.
 */
class SensorRun(
    private val store: SensorStore,
    private val servers: List<ServerInfo>,
    private val connect: (ServerInfo) -> VirtualDevices,
    reader: SensorReader,
    private val defaultPhoneName: String,
    private val paused: () -> Boolean,
    private val clock: () -> Long = System::currentTimeMillis,
    private val random: Random = Random(),
    private val stopped: () -> Boolean = { false },
    private val limits: RunLimits = RunLimits(),
    /** Milliseconds which only run forward. */
    private val elapsed: () -> Long = { System.nanoTime() / 1_000_000 },
    /** Asks for another run at once. */
    private val followUp: () -> Unit = {},
    private val onWifi: () -> Boolean = { true },
    /** Asks for one more run after some minutes, as the connection was lost. */
    private val retryLater: () -> Unit = {},
    private val needs: (PhoneSensor) -> SensorNeeds = { it.needs },
    /** What the phone allows now, for a sensor with these needs. */
    private val phoneFacts: (SensorNeeds) -> PhoneFacts = { PhoneFacts() },
    /** Blocks while a name is looked up. Nothing goes over http when not told otherwise. */
    private val address: (String?) -> AddressVerdict = { SafeAddress.check(it, home = { HomeVerdict.NOT_SET }) },
    /** Home as this run's server has it; the second argument asks that server. */
    private val home: ((ServerInfo, () -> Position?) -> HomeSource)? = null,
) {
    private var reader = reader

    /** How the run ended, for the journal: a [SensorResult] name or a constant of [RunEnd]. */
    var outcome: String = RunEnd.ERROR
        private set

    /** The values which were to be sent, and those which the server took. */
    var due = 0
        private set
    var sent = 0
        private set

    /** Whether the gate let any sensor through in this run. */
    private var passed = false

    /** How a run which has nothing to tell ended, when that is not for lack of anything new. */
    private var heldBack = false
    private var interrupted = false

    /** Whether the gate kept a chosen sensor back. */
    private var gateBlocked = false

    /** Whether the gate kept some back while others could go. */
    var partHeld = false
        private set

    /** For each location sensor which this run read, whether it got a position. */
    private val positions = HashMap<PhoneSensor, Boolean>()

    /** Whether Domoticz has no location set, when this run asked; false too when the answer is not known. */
    private var noHome: Boolean? = null

    /** The sensors whose value may go out now. */
    private var open: Set<PhoneSensor> = emptySet()

    /** [last] is what the server has, when it has something. */
    private fun value(sensor: PhoneSensor, last: Sent? = null): SensorValue? {
        val value = reader.read(sensor, last?.addressAt, last?.svalue)?.let { SensorEncoder.encode(sensor, it) }
        if (sensor.location) positions[sensor] = value != null || reader.located()
        if (sensor.needsHome && reader.located()) {
            val answer = reader.homeAnswer()
            noHome = answer != null && answer.home == null
        }
        return value
    }

    /**
     * [force] tries also during a pause, and sends numbers which did not move. A switch or a text is still only sent on a
     * change.
     */
    fun run(force: Boolean = false) {
        val state = store.state() ?: return
        if (!state.on || state.server == null) {
            outcome = RunEnd.NO_SENSORS
            return
        }
        val chosen = state.server
        val target = ServerMatch.find(servers, chosen.id, chosen.name)
        if (target == null) {
            outcome = SensorResult.SERVER_GONE.name
            store.setResult(SensorResult.SERVER_GONE, clock())
            return
        }
        val record = store.record(target, servers) ?: return
        // told without a request, and no longer so for a run which gets this far
        if (state.lastResult == SensorResult.SERVER_GONE || state.lastResult == SensorResult.LOCAL_NETWORK) {
            store.clearResult()
        }
        val without = paused()
        if (PhoneSensor.values().none { SensorPolicy.sends(it, state.chosen(it), without) }) {
            // nothing to send is not a run which is missing
            outcome = RunEnd.NO_SENSORS
            store.heard(clock())
            return
        }
        if (!force && (SensorBackoff.waiting(record.authFailures, record.failedAt, clock()) ||
                SensorBackoff.waitingAfterFailed(record.failedRuns, record.failedRunAt, clock()))
        ) {
            outcome = RunEnd.WAITING
            return
        }
        val start = elapsed()
        val context = RunContext(store, connect(target), chosen, target, servers, paused, stopped) {
            elapsed() - start >= limits.millis
        }
        home?.let { source ->
            reader = reader.withHome(source(target) { askHome(context) })
        }
        val result = try {
            work(context, force)
        } catch (e: StopRun) {
            interrupted = e.result == null
            e.result
        } catch (e: DeviceException) {
            failed(context, e.failure)
        }
        partHeld = gateBlocked && passed
        outcome = result?.name ?: when {
            interrupted -> RunEnd.INTERRUPTED
            heldBack -> RunEnd.HELD_BACK
            else -> RunEnd.NOTHING_NEW
        }
        if (positions.isNotEmpty()) store.positions(positions)
        reader.addressOutcome()?.let { store.addressLookup(it) }
        val now = store.state() ?: return
        // of a run which another server took over, nothing is said
        if (!now.on || now.server?.id != chosen.id || now.server.name != chosen.name) return
        noHome?.let { store.noHome(it) }
        reader.watchState()?.let { store.watch(it.status) }
        if (result != null) {
            store.setResult(result, clock())
            if (result == SensorResult.NO_CONNECTION) retryLater()
            if (result == SensorResult.OK || result == SensorResult.DEVICES_MISSING) {
                store.update(target, servers) { it.copy(failedRuns = 0, failedRunAt = 0) }
            }
        }
    }

    /**
     * Null only when the server says that no location is set. When it refuses or does not know the second question, that
     * is thrown on: [nl.hnogames.domoticz.sensors.source.RunHome] then takes home as not known.
     */
    private fun askHome(context: RunContext): Position? {
        context.mayAsk()
        context.api.home()?.let { return it }
        context.mayAsk()
        return context.api.forecastHome()
    }

    private fun work(context: RunContext, force: Boolean): SensorResult? {
        context.mayAsk()
        if (context.api.signInAwaited()) return SensorResult.SIGN_IN
        // a wait for a code which is over; a refused sign-in is counted and stays until a request gets through
        if (context.state().lastResult == SensorResult.SIGN_IN && context.record().authFailures == 0) {
            store.clearResult()
        }
        val listed = HashMap<PhoneSensor, ListedDevice>()
        val verified = verify(context, listed)
        val setupVerdicts = Verdicts()
        val setup = DeviceSetup(context, random, clock, limits, reader, { value(it) }) {
            held(context, context.state(), it, setupVerdicts)
        }
        verified.forEach { (sensor, ref) -> setup.hide(sensor, ref, listed[sensor]) }
        val told = setup.setUp(verified.values.toList(), defaultPhoneName)
        val stuck = send(context, verified + setup.made, listed, force)
        // when the gate keeps every chosen sensor back, nothing was sent, and the run does not count as one which went
        val blocked = allBlocked(context)
        heldBack = blocked
        // without a request nothing is known which was not known before: what was told stays, and so do the counts
        if (!context.asked && told == null) {
            // a run which the gate held back is not one which is missing either
            store.heard(clock())
            return null
        }
        context.save { it.copy(authFailures = 0, failedAt = 0) }
        if (setup.more) followUp()
        if (told != null) return told
        if (stuck != null) return stuck
        if (blocked) {
            store.heard(clock())
            return null
        }
        val gone = context.record().devices.filterKeys { context.sends(it) }.values
            .any { it.problem == DeviceProblem.MISSING || it.problem == DeviceProblem.DIFFERENT }
        // nothing went as the address changed on the way: not said to be sent
        if (!gone && interrupted && sent == 0) return null
        return if (gone) SensorResult.DEVICES_MISSING else SensorResult.OK
    }

    /** Asks the gate again only when it let nothing through, as that can take a look-up. */
    private fun allBlocked(context: RunContext): Boolean {
        if (passed) return false
        val active = context.active()
        val verdicts = Verdicts()
        return active.isNotEmpty() && active.all { passage(context, context.state(), it, verdicts).block != null }
    }

    /**
     * Reads the stored devices back and notes which are no longer ours. Also those of sensors which are off: they can
     * show that renamed hardware is ours. [shown] gets what the server shows for each of our devices.
     */
    private fun verify(context: RunContext, shown: MutableMap<PhoneSensor, ListedDevice>): Map<PhoneSensor, DeviceRef> {
        val record = context.record()
        val stored = record.devices.filterValues { it.ref != null }
        if (stored.isEmpty()) return emptyMap()
        val code = record.code ?: store.state()?.installCode ?: throw StopRun()
        context.mayAsk()
        context.asked = true
        val listed = context.api.devices(stored.values.map { it.ref!!.idx })
        val own = HashMap<PhoneSensor, DeviceRef>()
        val problems = stored.mapValues { (sensor, device) ->
            when (SensorIdentity.check(device.ref!!, device.name, code, listed)) {
                Ownership.OWN -> {
                    own[sensor] = device.ref
                    shown[sensor] = listed.first { !it.isScene && it.idx == device.ref.idx }
                    // a refusal stays until an update gets through
                    device.problem.takeIf { it == DeviceProblem.FORBIDDEN }
                }
                Ownership.MISSING -> DeviceProblem.MISSING
                Ownership.DIFFERENT -> DeviceProblem.DIFFERENT
            }
        }
        // while the hardware carries the code, a device which the user renamed is followed: a later rename of the
        // hardware then still leaves it known
        val names = own.mapValues { (_, ref) ->
            listed.first { !it.isScene && it.idx == ref.idx }
                .takeIf { SensorIdentity.codeOf(it.hardwareName) == code }?.name
        }
        context.save { current ->
            problems.entries.fold(current) { next, (sensor, problem) ->
                next.changed(sensor) { it.copy(problem = problem, name = names[sensor] ?: it.name) }
            }
        }
        return own
    }

    /** A value which is due. */
    private class Pending(
        val sensor: PhoneSensor, val ref: DeviceRef, val value: SensorValue, val due: SendPlan.Due, val device: StoredDevice,
    )

    /** Whether the user's choice keeps the value back on this connection. It stays due. */
    private fun waitsForWifi(state: SensorState, sensor: PhoneSensor) =
        sensor.mayWaitForWifi && state.wifiOnly(sensor) && !onWifi()

    /** What the gate says, and the address which it looked at: the only one the value may then go to. */
    private class Passage(val block: SensorBlock?, val origin: String? = null)

    /** What was found for an origin, kept for one phase of a run only. */
    private class Verdicts : HashMap<String?, AddressVerdict>()

    private fun passage(
        context: RunContext, state: SensorState, sensor: PhoneSensor, known: Verdicts? = null,
    ): Passage {
        val need = needs(sensor)
        if (!need.private && need.feature == null) {
            passed = true
            return Passage(null)
        }
        val consent = (!need.location || SensorGate.consented(state.consent, context.target, context.servers)) &&
            (need.health == null || state.healthConsented(need.health.group, context.target, context.servers))
        val facts = GateFacts(consent, phoneFacts(need), AddressVerdict.SAFE)
        val block = SensorGate.block(need, facts)
        if (block != null || !need.private) {
            if (block == null) passed = true else gateBlocked = true
            return Passage(block)
        }
        // only when all else allows it, as this asks for the address and looks it up
        val origin = context.api.origin()
        val verdict = known?.getOrPut(origin) { address(origin) } ?: address(origin)
        val refused = SensorGate.block(need, facts.copy(address = verdict))
        if (refused == null) passed = true else gateBlocked = true
        return Passage(refused, origin)
    }

    /** Whether the value is kept back now, and is then neither read nor made a device for. */
    private fun held(context: RunContext, state: SensorState, sensor: PhoneSensor, known: Verdicts) =
        waitsForWifi(state, sensor) || passage(context, state, sensor, known).block != null

    /**
     * The same line at another spot: nothing to send, and the spot is kept so that it is not looked up again there.
     */
    private fun noteUnchangedAddress(context: RunContext, sensor: PhoneSensor, sent: Sent?, value: SensorValue) {
        if (sensor != PhoneSensor.ADDRESS || sent == null || value.addressAt == null ||
            value.svalue != sent.svalue || value.nvalue != sent.nvalue
        ) return
        context.save { record ->
            record.changed(sensor) { device ->
                device.copy(sent = device.sent?.let { Sent(it.nvalue, it.svalue, it.at, value.addressAt) })
            }
        }
    }

    /** What is due now, each sensor read once. */
    private fun pending(
        context: RunContext, verified: Map<PhoneSensor, DeviceRef>, shown: Map<PhoneSensor, ListedDevice>,
        force: Boolean,
    ): List<Pending> {
        val devices = context.record().devices
        val now = clock()
        val state = context.state()
        val verdicts = Verdicts()
        open = verified.keys.filter { context.sends(it) && !held(context, state, it, verdicts) }.toSet()
        reader.prepare(open)
        val due = PhoneSensor.values().mapNotNull { sensor ->
            val ref = verified[sensor] ?: return@mapNotNull null
            if (sensor !in open || !context.sends(sensor)) return@mapNotNull null
            val device = devices[sensor] ?: return@mapNotNull null
            val waits = if (device.problem == DeviceProblem.FORBIDDEN) {
                SensorBackoff.waiting(device.refusals, device.refusedAt, now)
            } else {
                SensorBackoff.waitingAfterError(device.refusals, device.refusedAt, now)
            }
            if (waits) return@mapNotNull null
            val value = value(sensor, device.sent)?.let { SendPlan.settled(it, device.sent) } ?: return@mapNotNull null
            noteUnchangedAddress(context, sensor, device.sent, value)
            // a switch which was tapped on the server is set back to what the phone says
            val on = shown[sensor]?.on?.takeIf { sensor.type.shape == DeviceShape.SWITCH }
            // not for the car, as what the phone says of it can be hours old, nor for the watch
            val wrong = !sensor.neverRepeated && on != null && on != (value.nvalue == 1)
            val due = SendPlan.Due.CHANGED.takeIf { wrong }
                ?: dueByValue(state, devices, sensor, value, now)
                ?: SendPlan.forced(sensor, force)
                ?: return@mapNotNull null
            Pending(sensor, ref, value, due, device)
        }
        if (due.isNotEmpty() || !context.record().silent) return due
        // one device probes in every run while nothing gets through
        val probe = probe(context, verified)
        if (probe == null) settle(context)
        return listOfNotNull(probe)
    }

    /** [SendPlan.due], and [SendPlan.dueWithPartner] while the partner may go out too. */
    private fun dueByValue(
        state: SensorState, devices: Map<PhoneSensor, StoredDevice>, sensor: PhoneSensor, value: SensorValue, now: Long,
    ): SendPlan.Due? {
        val sent = devices[sensor]?.sent
        SendPlan.due(sensor, sent, value, now, state.options(sensor).factor)?.let { return it }
        val partner = sensor.partner?.takeIf { it in open } ?: return null
        val other = devices[partner] ?: return null
        return SendPlan.dueWithPartner(sent, value, other.sent) {
            value(partner, other.sent)?.let { SendPlan.due(partner, other.sent, it, now, state.options(partner).factor) }
        }
    }

    /**
     * A device to try the server with, the one which was left alone the longest. Only a number of the phone: a
     * switch or a text which did not change is never sent again, nor a value of the car or the watch. With [besides], only one which was never refused and is not among them.
     */
    private fun probe(
        context: RunContext, verified: Map<PhoneSensor, DeviceRef>, besides: Set<PhoneSensor>? = null,
    ): Pending? {
        val devices = context.record().devices
        return open.filter { sensor ->
            val device = devices[sensor]
            sensor.threshold != null && !sensor.neverRepeated && context.sends(sensor) && device != null &&
                device.problem != DeviceProblem.FORBIDDEN &&
                (besides == null || (sensor !in besides && device.refusals == 0))
        }
            .sortedWith(compareBy({ devices[it]?.refusedAt ?: 0L }, { devices[it]?.sent?.at ?: 0L }))
            .firstNotNullOfOrNull { sensor ->
                val device = devices[sensor] ?: return@firstNotNullOfOrNull null
                val ref = verified[sensor] ?: return@firstNotNullOfOrNull null
                value(sensor, device.sent)?.let {
                    Pending(sensor, ref, SendPlan.settled(it, device.sent), SendPlan.Due.HEARTBEAT, device)
                }
            }
    }

    /**
     * Without a number to try the server with, it counts as silent only while a value which it did not take still
     * differs from what it has. Else a value which went back would leave it silent for good.
     */
    private fun settle(context: RunContext) {
        if (open.isEmpty()) return
        val state = context.state()
        val now = clock()
        val waiting = context.record().devices.any { (sensor, device) ->
            sensor in open && device.refusals > 0 && device.problem != DeviceProblem.FORBIDDEN &&
                value(sensor, device.sent)?.let {
                    dueByValue(state, context.record().devices, sensor, SendPlan.settled(it, device.sent), now)
                } == SendPlan.Due.CHANGED
        }
        if (!waiting) context.save { it.heardAgain() }
    }

    /** Nothing is silent any more, and no device waits for a server error. */
    private fun ServerRecord.heardAgain() = copy(
        silent = false,
        devices = devices.mapValues { (_, device) ->
            if (device.problem == DeviceProblem.FORBIDDEN) device else device.copy(refusals = 0, refusedAt = 0)
        },
    )

    /** What has to be told about the values which did not get through, else null. */
    private fun send(
        context: RunContext, verified: Map<PhoneSensor, DeviceRef>, shown: Map<PhoneSensor, ListedDevice>,
        force: Boolean,
    ): SensorResult? {
        // the ones never refused first: after a pause another device gets its turn
        val order = limits.order(pending(context, verified, shown, force), { it.due }, { it.device.sent?.at ?: 0L }, clock())
            .sortedWith(
                compareBy<Pending> { it.device.problem == DeviceProblem.FORBIDDEN }.thenBy { it.device.refusals },
            )
        var left = if (force) order.size else limits.updates
        due = order.size
        var errorsInRow = 0
        // the devices which the server answered with an error in this run
        val failed = HashSet<PhoneSensor>()
        var probed = false
        var accepted = false
        var redirected = false
        val taken = HashSet<PhoneSensor>()
        val queue = ArrayDeque(order)
        try {
            while (true) {
                // errors and nothing taken can be the server or those devices: one which was never refused tells which,
                // also before the error which would end the run
                val last = errorsInRow == SensorBackoff.SERVER_ERRORS - 1
                if ((queue.isEmpty() || last) && !probed && failed.isNotEmpty() && !accepted) {
                    probed = true
                    probe(context, verified, failed + queue.map { it.sensor })?.let {
                        queue.addFirst(it)
                        left++
                        due++
                    }
                }
                val next = queue.removeFirstOrNull() ?: break
                val sensor = next.sensor
                val ref = next.ref
                val value = next.value
                if (left == 0 || context.outOfTime()) {
                    // the run ends between the two numbers of one measurement: the other one goes at once
                    if ((queue + next).any { it.sensor.partner in taken }) followUp()
                    break
                }
                if (!context.sends(sensor)) continue
                val state = context.state()
                if (waitsForWifi(state, sensor)) continue
                val passage = passage(context, state, sensor)
                // the look-up takes a while, in which the sensor can be turned off
                if (passage.block != null || !context.sends(sensor)) continue
                left--
                val now = clock()
                try {
                    context.api.update(ref.idx, value, passage.origin)
                } catch (e: DeviceException) {
                    when (e.failure) {
                        // checked again in the next run
                        DeviceFailure.REJECTED -> {
                            errorsInRow = 0
                            context.save { record -> record.changed(sensor) { it.copy(sent = null) } }
                            continue
                        }
                        // the account may not see or operate this one device. It ends the run, as each 403 can start a
                        // login, and this device waits longer every time.
                        DeviceFailure.FORBIDDEN -> {
                            val nothingAccepted = !context.record().accepted
                            context.save { record ->
                                record.changed(sensor) {
                                    it.copy(
                                        sent = null, problem = DeviceProblem.FORBIDDEN,
                                        refusals = it.refusals + 1, refusedAt = now,
                                    )
                                }
                            }
                            if (!nothingAccepted) throw StopRun(SensorResult.OK)
                            // an account which may not operate anything: each device would cost a login of its own
                            context.save { it.copy(authFailures = it.authFailures + 1, failedAt = now) }
                            throw StopRun(SensorResult.NO_SWITCH_RIGHTS)
                        }
                        // this device is skipped and waits longer every time; a server which fails for one after the
                        // other ends the run
                        DeviceFailure.SERVER_ERROR -> {
                            context.save { record ->
                                record.changed(sensor) { it.copy(refusals = it.refusals + 1, refusedAt = now) }
                            }
                            failed += sensor
                            if (++errorsInRow >= SensorBackoff.SERVER_ERRORS) {
                                // also when the server took values before it began to fail
                                context.save { it.copy(silent = true) }
                                throw StopRun(SensorResult.NO_CONNECTION)
                            }
                            continue
                        }
                        // stays due, and the others still go
                        DeviceFailure.ADDRESS_CHANGED -> {
                            interrupted = true
                            continue
                        }
                        // the same, and told: this value may not follow to where the server points
                        DeviceFailure.REDIRECTED -> {
                            redirected = true
                            continue
                        }
                        else -> throw e
                    }
                }
                errorsInRow = 0
                accepted = true
                taken += sensor
                sent++
                // a device which the server answered with an error gets through again: the others need not wait either
                val recovered = next.device.refusals > 0 && context.record().silent
                context.save { record ->
                    val all = if (recovered) record.heardAgain() else record
                    all.changed(sensor) {
                        it.copy(sent = Sent(value.nvalue, value.svalue, now, value.addressAt), problem = null, refusals = 0, refusedAt = 0)
                    }.copy(accepted = true, authFailures = 0, failedAt = 0, failedRuns = 0, failedRunAt = 0, silent = false)
                }
                if (recovered) followUp()
            }
        } finally {
            // nothing got through: the server is silent, and these devices wait an hour at most
            if (failed.isNotEmpty() && !accepted) {
                store.update(context.target, context.servers) { record ->
                    failed.fold(record.copy(silent = true)) { next, sensor ->
                        next.changed(sensor) { it.copy(refusals = minOf(it.refusals, SensorBackoff.SILENT_FAILURES)) }
                    }
                }
            }
        }
        return when {
            failed.isNotEmpty() && !accepted -> SensorResult.NO_CONNECTION
            redirected -> SensorResult.REDIRECTED
            // nothing was tried or nothing was taken since a server error: that is still what there is to tell
            !accepted && context.record().silent -> SensorResult.NO_CONNECTION
            else -> null
        }
    }

    /**
     * A failure which ends the whole run. A refused sign-in and a 403 pause what follows. A login which the server
     * refuses is not told on its own: the request is sent again and that gets the 401 or 403. Anything else, such as a
     * reply which cannot be read, is tried again in the next run; when that keeps happening, as with a sign-in page of a
     * proxy in front of the server, the runs are spaced out.
     */
    private fun failed(context: RunContext, failure: DeviceFailure): SensorResult? {
        val result = when (failure) {
            DeviceFailure.NO_CONNECTION, DeviceFailure.SERVER_ERROR -> return SensorResult.NO_CONNECTION
            DeviceFailure.REJECTED -> return SensorResult.REFUSED
            DeviceFailure.FAILED -> {
                try {
                    context.save { it.copy(failedRuns = it.failedRuns + 1, failedRunAt = clock()) }
                } catch (e: StopRun) {
                    interrupted = true
                    return null
                }
                return SensorResult.FAILED
            }
            DeviceFailure.ADDRESS_CHANGED -> {
                interrupted = true
                return null
            }
            DeviceFailure.REDIRECTED -> return SensorResult.REDIRECTED
            DeviceFailure.SIGN_IN -> SensorResult.SIGN_IN
            DeviceFailure.FORBIDDEN -> SensorResult.NO_RIGHTS
        }
        return try {
            context.save { it.copy(authFailures = it.authFailures + 1, failedAt = clock()) }
            result
        } catch (e: StopRun) {
            interrupted = true
            null
        }
    }
}
