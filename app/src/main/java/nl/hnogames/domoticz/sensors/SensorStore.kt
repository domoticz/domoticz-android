package nl.hnogames.domoticz.sensors

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import nl.hnogames.domoticz.sensors.source.AddressLookup
import nl.hnogames.domoticz.sensors.source.LastRunAddress
import nl.hnogames.domoticz.sensors.source.LastRunHome
import nl.hnogames.domoticz.sensors.source.LastRunLocation
import nl.hnogames.domoticz.sensors.source.LastRunWatch
import nl.hnogames.domoticz.sensors.source.HealthProblem
import nl.hnogames.domoticz.sensors.source.WatchMemory
import nl.hnogames.domoticz.sensors.source.WatchStatus
import nl.hnogames.domoticzapi.Containers.ServerInfo
import nl.hnogames.domoticzapi.Utils.ServerMatch
import org.json.JSONArray
import org.json.JSONObject
import java.util.Random

/** The slice of SharedPreferences the store needs; lets tests run without Android. */
interface SensorPrefs {
    fun get(key: String): String?

    /** Writes [value] and commits it. False when that failed. */
    fun put(key: String, value: String): Boolean
}

/** The server the sensors go to, by what [ServerMatch] finds it with. */
class ChosenServer(val id: String, val name: String)

/** How the last run ended. */
enum class SensorResult {
    OK, SIGN_IN, NO_RIGHTS, NO_CONNECTION, EXISTING_PHONE, DEVICES_MISSING, SERVER_GONE, REFUSED, LOCAL_NETWORK,
    FAILED, HARDWARE_UNKNOWN, NO_SWITCH_RIGHTS, REDIRECTED,
}

/** Why a stored device gets no values. */
enum class DeviceProblem { MISSING, DIFFERENT, FORBIDDEN }

/** Hardware of another install, offered to the user. */
data class FoundPhone(val idx: Int, val name: String) {
    override fun toString() = "FoundPhone"
}

/**
 * A device asked for on a server. [name] is stored before the request; [ref] is null until the device was read back.
 */
data class StoredDevice(
    val name: String,
    val ref: DeviceRef? = null,
    val sent: Sent? = null,
    val problem: DeviceProblem? = null,
    /** How often in a row the account was refused this device, and when last. */
    val refusals: Int = 0,
    val refusedAt: Long = 0,
    /** Made by this app and not yet known to be "not used" on the server, which every new device is to be. */
    val hide: Boolean = false,
    /** When [hide] was noted: it is only tried for about a day. */
    val hideAt: Long = 0,
    /** The icon got through while [hide] is pending: it is not asked again. */
    val iconSet: Boolean = false,
    /**
     * The idx which the server gave when this app had the device made, kept until it was read back: a device which the
     * account does not get to see is not made a second time.
     */
    val createdIdx: Int? = null,
) {
    override fun toString() = "StoredDevice"
}

/** What is known about one server. */
data class ServerRecord(
    /** Stored before the hardware is asked for; [hardwareIdx] is null until the reply. */
    val hardwareName: String? = null,
    val hardwareIdx: Int? = null,
    val devices: Map<PhoneSensor, StoredDevice> = emptyMap(),
    val authFailures: Int = 0,
    val failedAt: Long = 0,
    /** The account may not add devices: not tried again until the user asks. */
    val creationRefused: Boolean = false,
    /** The code of the hardware here when it is not this install's: the user chose to continue with it. */
    val code: String? = null,
    /** Hardware of other installs, waiting for the user's answer. */
    val found: List<FoundPhone> = emptyList(),
    val addAsNew: Boolean = false,
    /** The server took a value from this account, so a refusal is about one device. */
    val accepted: Boolean = false,
    /** How often in a row the server rejected adding the hardware, and when last. */
    val hardwareRefusals: Int = 0,
    val hardwareRefusedAt: Long = 0,
    /** How many runs one after the other failed for no known reason, and when last. */
    val failedRuns: Int = 0,
    val failedRunAt: Long = 0,
    /** A server error, and nothing got through since: the server is not said to be well until something does. */
    val silent: Boolean = false,
) {
    fun with(sensor: PhoneSensor, device: StoredDevice) = copy(devices = devices + (sensor to device))

    /** Changes the device of [sensor], if there still is one. */
    fun changed(sensor: PhoneSensor, change: (StoredDevice) -> StoredDevice): ServerRecord =
        devices[sensor]?.let { with(sensor, change(it)) } ?: this

    override fun toString() = "ServerRecord"
}

/** A time: the clock, which can be set, and the time since the phone started with the number of that start. */
data class Moment(val wall: Long, val up: Long = 0, val boot: Int = 0)

/** The user's yes to the location warning, for one server. [version] is the one of the warning's text. */
data class Consent(
    val version: Int, val serverId: String, val serverName: String, val time: Long,
    /** The server's hosts as they were when the warning was agreed to. */
    val hosts: Set<String> = emptySet(),
) {
    override fun toString() = "Consent"
}

/** What Play services told, and when it happened. */
class PhoneEvent(val value: Long, val at: Long) {
    override fun toString() = "PhoneEvent"
}

/** How one sensor is sent. [factor] is how many times the usual change a number needs before it is sent. */
data class SensorOptions(val factor: Int = 1, val wifiOnly: Boolean = false) {
    companion object {
        val FACTORS = listOf(1, 2, 5)
    }
}

class SensorState(
    val on: Boolean,
    val intervalMinutes: Int,
    private val choices: Map<PhoneSensor, Boolean>,
    val server: ChosenServer?,
    val installCode: String?,
    val phoneName: String?,
    val lastResult: SensorResult?,
    val lastResultAt: Long,
    private val options: Map<PhoneSensor, SensorOptions> = emptyMap(),
    /** When a run last ended well. */
    val lastOkAt: Long = 0,
    /** When the app coming to the screen last asked for a run. */
    val foregroundAt: Long = 0,
    /** Also every few minutes while charging. */
    val faster: Boolean = false,
    /** When a run last happened, however it ended, or a later change which starts the waiting over. */
    val heard: Moment = Moment(lastOkAt),
    /** Kept when a server's record is started over. */
    val consent: Consent? = null,
    /** The location sensors for which the last run which asked got no position. */
    val noPosition: Set<PhoneSensor> = emptySet(),
    /** The last run which asked found no location set in Domoticz. */
    val noHome: Boolean = false,
    /** The phone has no address look-up, or it failed run upon run. */
    val noAddress: Boolean = false,
    /** Why the last run which asked got nothing from the watch; null when it did. */
    val watch: WatchStatus? = null,
    /** The event sensors for which Play services last refused to listen. */
    val notListening: Set<PhoneSensor> = emptySet(),
    /** How long updates had stopped, in milliseconds, as the user still has to see it; else 0. */
    val stopped: Long = 0,
    private val healthConsents: Map<HealthGroup, HealthConsent> = emptyMap(),
    private val healthProblems: Map<HealthKind, HealthProblem> = emptyMap(),
) {
    /** Why the last run which read [kind] from Health Connect got no value; null when it did. */
    fun healthProblem(kind: HealthKind): HealthProblem? = healthProblems[kind]

    fun healthConsent(group: HealthGroup): HealthConsent? = healthConsents[group]

    fun healthConsented(group: HealthGroup, target: ServerInfo, servers: List<ServerInfo>): Boolean =
        healthConsents[group]?.countsFor(target, servers) == true

    fun options(sensor: PhoneSensor): SensorOptions = options[sensor] ?: SensorOptions()

    fun chosen(sensor: PhoneSensor): Boolean = choices[sensor] ?: sensor.defaultOn

    /** "Only on Wi-Fi" of one number of a measurement counts for the other while both are chosen. */
    fun wifiOnly(sensor: PhoneSensor): Boolean =
        options(sensor).wifiOnly || sensor.partner?.let { chosen(it) && options(it).wifiOnly } == true
}

/**
 * The choices and what was made on each server, as one document in its own preferences file ([FILE]), so that an
 * export or import of the settings never copies device numbers.
 *
 * A document which cannot be read is left as it is: every read gives null and every write fails, so that it never
 * counts as "nothing made yet". What this version does not know stays in the document.
 */
class SensorStore(
    private val prefs: SensorPrefs,
    private val health: (PhoneSensor) -> HealthKind? = { it.health },
    private val moment: () -> Moment = { Moment(System.currentTimeMillis()) },
) {

    /** Null when the stored data cannot be read. */
    fun state(): SensorState? = synchronized(LOCK) { load()?.let { state(it) } }

    fun setOn(on: Boolean): Boolean = write {
        it.put(ON, on)
        if (!on) forgetValues(it, PhoneSensor.values().asList())
        if (!on) forgetEvents(it, PhoneSensor.values().asList())
        if (!on) forgetWatch(it)
        if (!on) it.remove(HEALTH_PROBLEM)
        // a time from before the feature was off would look like runs which were missed
        if (!on) it.remove(OK_AT)
        if (on) hear(it) else it.remove(HEARD)
        if (!on) it.remove(GAP)
    }

    fun setInterval(minutes: Int): Boolean = write {
        // a shorter interval does not make the runs before it late
        if (it.optInt(INTERVAL, INTERVALS.first()) != minutes) hear(it)
        it.put(INTERVAL, minutes)
    }

    fun setFaster(faster: Boolean): Boolean = write { it.put(FASTER, faster) }

    fun setChoice(sensor: PhoneSensor, chosen: Boolean): Boolean = setChoices(listOf(sensor), chosen)

    /** One write for all of [sensors]. */
    fun setChoices(sensors: List<PhoneSensor>, chosen: Boolean): Boolean = write {
        val choices = it.optJSONObject(CHOICES) ?: JSONObject()
        sensors.forEach { sensor -> choices.put(sensor.id, chosen) }
        it.put(CHOICES, choices)
        if (!chosen) forgetValues(it, sensors)
        if (!chosen) forgetHealthConsents(it, sensors)
        // what a read said is of no use once its sensor is off
        if (!chosen) forgetHealthProblems(it, sensors)
        if (!chosen) forgetEvents(it, sensors)
        if (!chosen && sensors.any { sensor -> sensor.watch }) forgetWatch(it)
    }

    /** The newest event of [sensor], or null. */
    fun event(sensor: PhoneSensor): Long? = synchronized(LOCK) {
        load()?.optJSONObject(EVENTS)?.optJSONObject(sensor.id)
            ?.takeIf { it.has(EVENT_VALUE) && !beforeRestart(sensor, it) }?.getLong(EVENT_VALUE)
    }

    /**
     * The activity from before the phone was off says nothing about now. Told by the number of the start and not by
     * the clock, which can be set at any time.
     */
    private fun beforeRestart(sensor: PhoneSensor, event: JSONObject): Boolean =
        sensor == PhoneSensor.ACTIVITY && event.has(BOOT) && event.getInt(BOOT) != moment().boot

    private fun notListening(document: JSONObject): Set<PhoneSensor> {
        val ids = document.optJSONArray(NOT_LISTENING) ?: return emptySet()
        val stored = (0 until ids.length()).map { ids.optString(it) }.toSet()
        return PhoneSensor.values().filter { it.id in stored }.toSet()
    }

    /** Whether Play services refused to listen for [sensors]. Writes only when that changed. */
    fun setNotListening(sensors: List<PhoneSensor>, failed: Boolean) {
        val before = state()?.notListening ?: return
        val after = if (failed) before + sensors else before - sensors.toSet()
        if (after == before) return
        write { document ->
            if (after.isEmpty()) document.remove(NOT_LISTENING)
            else document.put(NOT_LISTENING, JSONArray(after.map { it.id }))
        }
    }

    /**
     * Keeps an event of a sensor which is on when it is newer than the kept one and than when the sensor was last
     * turned off. True when a value moved far enough from the last one which was worth a run to be worth one too.
     */
    fun noteEvents(events: Map<PhoneSensor, PhoneEvent>): Boolean {
        var changed = false
        val stored = write { document ->
            val state = state(document)
            val now = moment().wall
            val all = document.optJSONObject(EVENTS) ?: JSONObject()
            events.filterKeys { state.on && state.chosen(it) }.forEach { (sensor, event) ->
                val own = all.optJSONObject(sensor.id) ?: JSONObject()
                // neither its time nor what was asked for holds back the first event after a restart
                if (beforeRestart(sensor, own)) listOf(EVENT_VALUE, AT, ASKED).forEach { own.remove(it) }
                // a time after now is from a clock which was set back since, and holds nothing back
                val cleared = own.optLong(CLEARED).takeIf { it <= now } ?: 0L
                val kept = own.optLong(AT).takeIf { it <= now } ?: 0L
                if (event.at <= cleared || event.at < kept) return@forEach
                if (!own.has(ASKED) || worthARun(sensor, own.getLong(ASKED), event.value, state.options(sensor).factor)) {
                    changed = true
                    own.put(ASKED, event.value)
                }
                all.put(sensor.id, own.put(EVENT_VALUE, event.value).put(AT, event.at).put(BOOT, moment().boot))
            }
            if (all.length() > 0) document.put(EVENTS, all)
        }
        return stored && changed
    }

    /** As [SendPlan] decides for a number: a small move waits for the next periodic run. */
    private fun worthARun(sensor: PhoneSensor, asked: Long, value: Long, factor: Int): Boolean {
        val threshold = sensor.threshold ?: return asked != value
        return SendPlan.moved(
            asked.toBigDecimal(), value.toBigDecimal(), threshold * factor, sensor.relative * factor,
        )
    }

    /** Removes the events of [sensors]. Writes only when there is one. */
    fun dropEvents(sensors: List<PhoneSensor>) {
        if (sensors.none { event(it) != null }) return
        write { document ->
            val all = document.optJSONObject(EVENTS) ?: return@write
            sensors.forEach {
                all.optJSONObject(it.id)?.run {
                    remove(EVENT_VALUE)
                    remove(AT)
                    remove(ASKED)
                }
            }
        }
    }

    /** An event from before a sensor was turned off must not be sent when it is on again. */
    private fun forgetEvents(document: JSONObject, sensors: List<PhoneSensor>) {
        val forgotten = sensors.filter { it.kept }
        if (forgotten.isEmpty()) return
        val all = document.optJSONObject(EVENTS) ?: JSONObject()
        val now = moment().wall
        forgotten.forEach { all.put(it.id, JSONObject().put(CLEARED, now)) }
        document.put(EVENTS, all)
    }

    /** Once no watch sensor is on, what the watch told is not kept either. */
    private fun forgetWatch(document: JSONObject) {
        val state = state(document)
        if (state.on && PhoneSensor.values().any { it.watch && state.chosen(it) }) return
        document.remove(WATCH)
        LastRunWatch.clear()
    }

    /**
     * Turning a location sensor off also forgets the position which each server last took from it, so that none stays
     * on the phone. The same goes for the health value of a health sensor.
     */
    private fun forgetValues(document: JSONObject, sensors: List<PhoneSensor>) {
        val located = sensors.filter { it.location }
        val private = sensors.filter { it.location || health(it) != null }
        val records = document.optJSONArray(SERVERS)
        for (i in 0 until (records?.length() ?: 0)) {
            val devices = records!!.getJSONObject(i).optJSONObject(DEVICES) ?: continue
            private.forEach { devices.optJSONObject(it.id)?.remove(SENT) }
        }
        noPosition(document, located.associateWith { true })
        // nor in memory, for the pages
        if (PhoneSensor.ADDRESS in located) {
            document.remove(ADDRESS_FAILS)
            LastRunAddress.clear()
        }
        if (located.any { it.needsHome }) LastRunHome.clear()
        val state = state(document)
        if (located.isNotEmpty() && (!state.on || PhoneSensor.values().none { it.location && state.chosen(it) })) {
            LastRunLocation.clear()
        }
    }

    /** For each location sensor which a run read, whether it got a position. */
    fun positions(found: Map<PhoneSensor, Boolean>): Boolean = write { document ->
        // in the same write: a sensor which was turned off during the run is not noted again
        val state = state(document)
        noPosition(document, found.mapValues { (sensor, got) -> got || !(state.on && state.chosen(sensor)) })
    }

    fun noHome(missing: Boolean): Boolean = write { if (missing) it.put(NO_HOME, true) else it.remove(NO_HOME) }

    fun watch(status: WatchStatus?): Boolean = write { if (status == null) it.remove(WATCH) else it.put(WATCH, status.name) }

    /** The watch which the user chose among several, or null. Only its id is kept, and only here. */
    fun watchNode(): String? = synchronized(LOCK) { load()?.optString(WATCH_NODE)?.takeIf { it.isNotEmpty() } }

    fun chooseWatch(node: String): Boolean {
        if (watchNode() == node) return true
        // what was heard is of another watch
        LastRunWatch.clear()
        return write { it.put(WATCH_NODE, node).remove(WATCH) }
    }

    /** For the choice between watches, see [WatchChoice.keeps]. */
    val watchMemory: WatchMemory = object : WatchMemory {
        override fun chosen() = watchNode()

        override fun lastUsed(): String? =
            synchronized(LOCK) { load()?.optString(WATCH_LAST)?.takeIf { it.isNotEmpty() } }

        // in one step, so that a choice which the user made meanwhile stays
        override fun keep(node: String) {
            synchronized(LOCK) { if (watchNode() == null) write { it.put(WATCH_NODE, node) } }
        }

        override fun used(node: String) {
            synchronized(LOCK) { if (lastUsed() != node) write { it.put(WATCH_LAST, node) } }
        }
    }

    fun addressLookup(outcome: AddressLookup): Boolean = write {
        val state = state(it)
        if (outcome == AddressLookup.FOUND || !state.on || !state.chosen(PhoneSensor.ADDRESS)) {
            it.remove(ADDRESS_FAILS)
        } else {
            val fails = if (outcome == AddressLookup.MISSING) NO_ADDRESS_AT else it.optInt(ADDRESS_FAILS) + 1
            it.put(ADDRESS_FAILS, minOf(fails, NO_ADDRESS_AT))
        }
    }

    private fun noPosition(document: JSONObject, found: Map<PhoneSensor, Boolean>) {
        val without = noPosition(document).toMutableSet()
        found.forEach { (sensor, got) -> if (got) without -= sensor else without += sensor }
        if (without.isEmpty()) document.remove(NO_POSITION)
        else document.put(NO_POSITION, JSONArray(without.map { it.id }))
    }

    private fun noPosition(document: JSONObject): Set<PhoneSensor> {
        val ids = document.optJSONArray(NO_POSITION) ?: return emptySet()
        val stored = (0 until ids.length()).map { ids.optString(it) }
        return PhoneSensor.values().filter { it.id in stored }.toSet()
    }

    fun setOptions(sensor: PhoneSensor, options: SensorOptions): Boolean = write {
        val all = it.optJSONObject(OPTIONS) ?: JSONObject()
        val own = all.optJSONObject(sensor.id) ?: JSONObject()
        val changed = own.optBoolean(WIFI_ONLY) != options.wifiOnly
        all.put(sensor.id, own.put(FACTOR, options.factor).put(WIFI_ONLY, options.wifiOnly))
        // one which is off keeps its own choice unless this one changes
        sensor.partner?.takeIf { partner ->
            changed || it.optJSONObject(CHOICES)?.optBoolean(partner.id, partner.defaultOn) ?: partner.defaultOn
        }?.let { partner ->
            val other = all.optJSONObject(partner.id) ?: JSONObject()
            all.put(partner.id, other.put(WIFI_ONLY, options.wifiOnly))
        }
        it.put(OPTIONS, all)
    }

    /** How the last run ended says nothing about another server. */
    fun setServer(id: String, name: String): Boolean = write {
        val before = it.optJSONObject(SERVER)
        if (before?.optString(ID) != id || before.optString(NAME) != name) {
            it.remove(RESULT)
            it.remove(RESULT_AT)
            it.remove(OK_AT)
            it.remove(NO_HOME)
            hear(it)
        }
        it.put(SERVER, JSONObject().put(ID, id).put(NAME, name))
    }

    /** Forgets everything stored here, and nothing else. For data which cannot be read. */
    fun reset(): Boolean = synchronized(LOCK) { prefs.put(KEY, JSONObject().toString()) }

    /** Whether anything was stored. */
    fun hasData(): Boolean = synchronized(LOCK) { runCatching { prefs.get(KEY) != null }.getOrDefault(true) }

    /**
     * Turns sending off and forgets the code, the name and what was made on each server, as after a reinstall. The
     * choices stay.
     */
    fun forgetInstall(): Boolean = write { document ->
        document.put(ON, false)
        listOf(CODE, PHONE, SERVERS, RESULT, RESULT_AT, OK_AT, FOREGROUND_AT, HEARD, CONSENT, HEALTH_CONSENT, HEALTH_PROBLEM, HEALTH_FIRST, NO_HOME, ADDRESS_FAILS, EVENTS, NOT_LISTENING, GAP, WATCH, WATCH_NODE, WATCH_LAST).forEach { document.remove(it) }
    }

    /** Whether this phone ever told a battery current. It is about the phone, so [forgetInstall] keeps it. */
    fun currentSeen(): Boolean = synchronized(LOCK) { load()?.optBoolean(CURRENT_SEEN) == true }

    fun noteCurrent() {
        if (!currentSeen()) write { it.put(CURRENT_SEEN, true) }
    }

    fun setPhoneName(name: String): Boolean = write { it.put(PHONE, name) }

    fun setResult(result: SensorResult, at: Long): Boolean = write {
        it.put(RESULT, result.name).put(RESULT_AT, at)
        if (result == SensorResult.OK || result == SensorResult.DEVICES_MISSING) {
            it.put(OK_AT, at)
            hear(it, at)
        }
    }

    /**
     * Runs [work]. A run which breaks for a reason nobody expected is told as failed: its start alone already counts
     * as heard, so nothing else would show when this goes on. Not when Android stopped the run.
     */
    fun keepingBreak(now: () -> Long, stopped: () -> Boolean, work: () -> Unit) {
        try {
            work()
        } catch (e: Exception) {
            if (!stopped()) setResult(SensorResult.FAILED, now())
            throw e
        }
    }

    /** What was told no longer holds, and there is nothing else to tell. */
    fun clearResult(): Boolean = write {
        it.remove(RESULT)
        it.remove(RESULT_AT)
    }

    /**
     * Keeps a long silence, so that it can still be told once updates go again, also after a restart of the phone.
     * To be called before anything moves [SensorState.heard]. One which was dismissed stays so while it lasts. Before
     * a first good run there are no updates which could stop.
     *
     * A restart takes the time before it out of [SensorPolicy.silence], so this is also called when the app's process
     * starts. When nothing of the app ran during an outage which a restart ended, it cannot be known and is not told.
     */
    fun noteSilence(paused: Boolean): Boolean = write {
        val state = state(it)
        if (state.lastOkAt <= 0) return@write
        var millis = SensorPolicy.silence(state, paused, moment()) ?: return@write
        val before = it.optJSONObject(GAP)?.takeIf { gap -> gap.optLong(SINCE) == state.heard.wall }
        // after a restart less of the same silence can be counted than was seen before it
        millis = maxOf(millis, before?.optLong(MILLIS) ?: 0L)
        val dismissed = before != null && before.optBoolean(DISMISSED)
        it.put(GAP, JSONObject().put(SINCE, state.heard.wall).put(MILLIS, millis).put(DISMISSED, dismissed))
    }

    /** Called when a run starts: from here on only the time until the next one is silent, however this one ends. */
    fun runStarted(paused: Boolean) {
        noteSilence(paused)
        write { hear(it) }
    }

    fun dismissSilence(): Boolean = write { it.optJSONObject(GAP)?.put(DISMISSED, true) }

    /** True only the first time, for what is said once when sensors are turned on. */
    fun takeBatteryHint(): Boolean = synchronized(LOCK) {
        if (load()?.optBoolean(BATTERY_TOLD) != false) return false
        write { it.put(BATTERY_TOLD, true) }
    }

    /** A run found nothing to send. */
    fun heard(at: Long): Boolean = write { hear(it, at) }

    private fun hear(document: JSONObject, at: Long? = null) {
        val now = moment()
        document.put(HEARD, JSONObject().put(WALL, at ?: now.wall).put(UP, now.up).put(BOOT, now.boot))
    }

    /** Data of an earlier version has no note of this: the last good run or sent value stands in for it. */
    private fun heard(document: JSONObject): Moment {
        document.optJSONObject(HEARD)?.let { return Moment(it.optLong(WALL), it.optLong(UP), it.optInt(BOOT)) }
        var last = document.optLong(OK_AT)
        val servers = document.optJSONArray(SERVERS) ?: return Moment(last)
        for (i in 0 until servers.length()) {
            val devices = servers.optJSONObject(i)?.optJSONObject(DEVICES) ?: continue
            devices.keys().forEach { sensor ->
                val sent = devices.optJSONObject(sensor)?.optJSONObject(SENT)
                last = maxOf(last, sent?.optLong(AT) ?: 0L)
            }
        }
        return Moment(last)
    }

    fun setConsent(consent: Consent): Boolean = write {
        val json = JSONObject().put(VERSION, consent.version).put(ID, consent.serverId)
        json.put(HOSTS, JSONArray(consent.hosts.toList()))
        it.put(CONSENT, json.put(NAME, consent.serverName).put(AT, consent.time))
    }

    /** What a run's reads said, per kind which it read; null is a read which gave a value. */
    fun healthProblems(read: Map<HealthKind, HealthProblem?>): Boolean = write {
        val all = it.optJSONObject(HEALTH_PROBLEM) ?: JSONObject()
        read.forEach { (kind, problem) ->
            if (problem == null) all.remove(kind.name) else all.put(kind.name, problem.name)
        }
        it.put(HEALTH_PROBLEM, all)
    }

    /** Where the next run begins to read, as the time of a run was used up before it got there. */
    fun healthFirst(): HealthKind? = synchronized(LOCK) {
        val name = load()?.optString(HEALTH_FIRST)
        HealthKind.values().firstOrNull { it.name == name }
    }

    fun setHealthFirst(kind: HealthKind): Boolean = write { it.put(HEALTH_FIRST, kind.name) }

    private fun healthProblems(document: JSONObject): Map<HealthKind, HealthProblem> {
        val all = document.optJSONObject(HEALTH_PROBLEM) ?: return emptyMap()
        return HealthKind.values().mapNotNull { kind ->
            HealthProblem.values().firstOrNull { it.name == all.optString(kind.name) }?.let { kind to it }
        }.toMap()
    }

    private fun forgetHealthProblems(document: JSONObject, sensors: List<PhoneSensor>) {
        val all = document.optJSONObject(HEALTH_PROBLEM) ?: return
        sensors.mapNotNull(health).forEach { all.remove(it.name) }
    }

    /** Lenient: what is not understood is no consent. */
    private fun consent(document: JSONObject): Consent? = document.optJSONObject(CONSENT)?.let {
        Consent(it.optInt(VERSION), it.optString(ID), it.optString(NAME), it.optLong(AT), hosts(it))
    }

    private fun hosts(consent: JSONObject): Set<String> {
        val hosts = consent.optJSONArray(HOSTS)
        return (0 until (hosts?.length() ?: 0)).mapTo(HashSet()) { i -> hosts!!.optString(i) }
    }

    fun setHealthConsent(group: HealthGroup, consent: HealthConsent): Boolean = write {
        val json = JSONObject().put(VERSION, consent.version).put(ID, consent.serverId)
        json.put(HOSTS, JSONArray(consent.hosts.toList()))
        val all = it.optJSONObject(HEALTH_CONSENT) ?: JSONObject()
        it.put(HEALTH_CONSENT, all.put(group.id, json.put(NAME, consent.serverName).put(AT, consent.time)))
    }

    private fun healthConsents(document: JSONObject): Map<HealthGroup, HealthConsent> {
        val all = document.optJSONObject(HEALTH_CONSENT) ?: return emptyMap()
        return HealthGroup.values().mapNotNull { group ->
            all.optJSONObject(group.id)?.let {
                group to HealthConsent(it.optInt(VERSION), it.optString(ID), it.optString(NAME), it.optLong(AT), hosts(it))
            }
        }.toMap()
    }

    /** A group's consent ends with its last sensor. */
    private fun forgetHealthConsents(document: JSONObject, sensors: List<PhoneSensor>) {
        val all = document.optJSONObject(HEALTH_CONSENT) ?: return
        val off = sensors.mapNotNull { health(it)?.group }.toSet()
        if (off.isEmpty()) return
        val state = state(document)
        val used = PhoneSensor.values().filter { state.chosen(it) }.mapNotNull { health(it)?.group }
        (off - used.toSet()).forEach { all.remove(it.id) }
    }

    fun setForegroundAt(at: Long): Boolean = write { it.put(FOREGROUND_AT, at) }

    /** The code of this install, made on first use. Null when it cannot be read or kept. */
    fun installCode(random: Random): String? = synchronized(LOCK) {
        val document = load() ?: return null
        state(document).installCode?.let { return it }
        val code = SensorIdentity.newCode(random)
        if (save(document.put(CODE, code))) code else null
    }

    /**
     * What is known about [target], one of [servers]: an empty record when nothing is, null when the data cannot be
     * read or [target] is not one of them.
     */
    fun record(target: ServerInfo, servers: List<ServerInfo>): ServerRecord? = synchronized(LOCK) {
        if (target !in servers) return null
        val document = load() ?: return null
        val records = document.optJSONArray(SERVERS) ?: return ServerRecord()
        val at = indexOf(records, target, servers)
        if (at < 0) ServerRecord() else record(records.getJSONObject(at))
    }

    /**
     * What was last sent of [sensor] to the chosen server, or null. Found without the server list, so only under the
     * name the server had then.
     */
    fun lastSent(sensor: PhoneSensor): Sent? = synchronized(LOCK) {
        val document = load() ?: return null
        val chosen = state(document).server ?: return null
        val records = document.optJSONArray(SERVERS) ?: return null
        (0 until records.length()).map { records.getJSONObject(it) }
            .firstOrNull { it.optString(ID) == chosen.id && it.optString(NAME) == chosen.name }
            ?.let { record(it).devices[sensor]?.sent }
    }

    /**
     * Changes the record of [target] in one commit. False when the data cannot be read or written, or [target] is not
     * one of [servers].
     */
    fun update(target: ServerInfo, servers: List<ServerInfo>, change: (ServerRecord) -> ServerRecord): Boolean =
        target in servers && write { document ->
            val records = document.optJSONArray(SERVERS) ?: JSONArray()
            var at = indexOf(records, target, servers)
            if (at < 0) at = records.length()
            val json = records.optJSONObject(at) ?: JSONObject()
            // in the same write: a sensor which was turned off while its value was on the way keeps none
            val state = state(document)
            val changed = change(record(json))
            val next = changed.copy(
                devices = changed.devices.mapValues { (sensor, device) ->
                    val private = sensor.location || health(sensor) != null
                    if (!private || (state.on && state.chosen(sensor))) device else device.copy(sent = null)
                },
            )
            // the server as it is called now, so that the next rename is followed too
            // a null would leave the member out, and the document unreadable
            json.put(ID, target.serverUniqueId).put(NAME, target.serverName.orEmpty())
            records.put(at, fill(json, next))
            document.put(SERVERS, records)
        }

    private fun indexOf(records: JSONArray, target: ServerInfo, servers: List<ServerInfo>): Int {
        val wanted = servers.indexOf(target)
        if (wanted < 0) return -1
        val meant = (0 until records.length()).filter {
            val record = records.getJSONObject(it)
            ServerMatch.indexOf(servers, record.getString(ID), record.getString(NAME)) == wanted
        }
        return meant.firstOrNull {
            val record = records.getJSONObject(it)
            record.getString(ID) == target.serverUniqueId && record.getString(NAME) == target.serverName.orEmpty()
        } ?: meant.firstOrNull() ?: -1
    }

    private fun write(change: (JSONObject) -> Unit): Boolean = synchronized(LOCK) {
        val document = load() ?: return false
        try {
            change(document)
        } catch (e: org.json.JSONException) {
            return false
        }
        save(document)
    }

    private fun save(document: JSONObject): Boolean = prefs.put(KEY, document.toString())

    /** The document, empty when there is none yet, null when any part of it cannot be read. */
    private fun load(): JSONObject? = try {
        val stored = prefs.get(KEY)
        val document = if (stored == null) JSONObject() else JSONObject(stored)
        state(document)
        if (document.has(SERVERS)) {
            val records = document.getJSONArray(SERVERS)
            for (i in 0 until records.length()) {
                val json = records.getJSONObject(i)
                json.getString(ID)
                json.getString(NAME)
                record(json)
            }
        }
        document
    } catch (e: Exception) {
        // a damaged text, or a preference of another type
        null
    }

    private fun state(document: JSONObject): SensorState {
        val choices = if (document.has(CHOICES)) document.getJSONObject(CHOICES) else JSONObject()
        val server = if (document.has(SERVER)) document.getJSONObject(SERVER) else null
        val interval = if (document.has(INTERVAL)) document.getInt(INTERVAL) else INTERVALS.first()
        return SensorState(
            on = document.has(ON) && document.getBoolean(ON),
            intervalMinutes = if (interval in INTERVALS) interval else INTERVALS.first(),
            choices = PhoneSensor.values().filter { choices.has(it.id) }.associateWith { choices.getBoolean(it.id) },
            server = server?.let { ChosenServer(it.getString(ID), it.getString(NAME)) },
            installCode = if (document.has(CODE)) document.getString(CODE) else null,
            phoneName = if (document.has(PHONE)) document.getString(PHONE) else null,
            lastResult = SensorResult.values().firstOrNull { it.name == document.optString(RESULT) },
            lastResultAt = document.optLong(RESULT_AT),
            options = options(document),
            lastOkAt = document.optLong(OK_AT),
            foregroundAt = document.optLong(FOREGROUND_AT),
            faster = document.optBoolean(FASTER),
            heard = heard(document),
            consent = consent(document),
            noPosition = noPosition(document),
            noHome = document.optBoolean(NO_HOME),
            watch = document.optString(WATCH).let { name -> WatchStatus.values().firstOrNull { it.name == name } },
            noAddress = document.optInt(ADDRESS_FAILS) >= NO_ADDRESS_AT,
            notListening = notListening(document),
            stopped = document.optJSONObject(GAP)?.takeIf { !it.optBoolean(DISMISSED) }?.optLong(MILLIS) ?: 0L,
            healthConsents = healthConsents(document),
            healthProblems = healthProblems(document),
        )
    }

    /** Lenient: what is not understood means the default, and never makes the document unreadable. */
    private fun options(document: JSONObject): Map<PhoneSensor, SensorOptions> {
        val all = document.optJSONObject(OPTIONS) ?: return emptyMap()
        return PhoneSensor.values().mapNotNull { sensor ->
            all.optJSONObject(sensor.id)?.let { json ->
                val factor = (json.opt(FACTOR) as? Number)?.toDouble()
                sensor to SensorOptions(
                    factor = SensorOptions.FACTORS.firstOrNull { it.toDouble() == factor } ?: 1,
                    wifiOnly = json.opt(WIFI_ONLY) == true,
                )
            }
        }.toMap()
    }

    private fun record(json: JSONObject): ServerRecord {
        val devices = if (json.has(DEVICES)) json.getJSONObject(DEVICES) else JSONObject()
        return ServerRecord(
            hardwareName = if (json.has(HARDWARE_NAME)) json.getString(HARDWARE_NAME) else null,
            hardwareIdx = if (json.has(HARDWARE)) json.getInt(HARDWARE) else null,
            devices = PhoneSensor.values().filter { devices.has(it.id) }
                .associateWith { device(devices.getJSONObject(it.id)) },
            authFailures = if (json.has(FAILURES)) json.getInt(FAILURES) else 0,
            failedAt = if (json.has(FAILED_AT)) json.getLong(FAILED_AT) else 0,
            creationRefused = json.has(REFUSED) && json.getBoolean(REFUSED),
            code = if (json.has(CODE)) json.getString(CODE) else null,
            found = if (json.has(FOUND)) found(json.getJSONArray(FOUND)) else emptyList(),
            addAsNew = json.has(AS_NEW) && json.getBoolean(AS_NEW),
            accepted = json.has(ACCEPTED) && json.getBoolean(ACCEPTED),
            hardwareRefusals = json.optInt(HARDWARE_REFUSALS),
            hardwareRefusedAt = json.optLong(HARDWARE_REFUSED_AT),
            silent = json.optBoolean(SILENT),
            failedRuns = json.optInt(FAILED_RUNS),
            failedRunAt = json.optLong(FAILED_RUN_AT),
        )
    }

    private fun found(array: JSONArray): List<FoundPhone> = (0 until array.length()).map {
        val json = array.getJSONObject(it)
        FoundPhone(json.getInt(IDX), json.getString(NAME))
    }

    private fun device(json: JSONObject) = StoredDevice(
        name = json.getString(NAME),
        ref = if (json.has(IDX)) {
            DeviceRef(json.getInt(IDX), json.getInt(HARDWARE), json.getString(TYPE), json.getString(SUB_TYPE))
        } else {
            null
        },
        sent = if (json.has(SENT)) {
            json.getJSONObject(SENT).let { val addressAt = it.optString(ADDRESS_AT).ifEmpty { null }
                Sent(it.getInt(NVALUE), it.getString(SVALUE), it.getLong(AT), addressAt) }
        } else {
            null
        },
        problem = DeviceProblem.values().firstOrNull { it.name == json.optString(PROBLEM) },
        refusals = json.optInt(REFUSALS),
        refusedAt = json.optLong(REFUSED_AT),
        hide = json.optBoolean(HIDE),
        hideAt = json.optLong(HIDE_AT),
        iconSet = json.optBoolean(ICON_SET),
        createdIdx = if (json.has(CREATED_IDX)) json.getInt(CREATED_IDX) else null,
    )

    /** Writes [record] into [json], keeping what this version does not know. */
    private fun fill(json: JSONObject, record: ServerRecord): JSONObject {
        val devices = json.optJSONObject(DEVICES) ?: JSONObject()
        for (sensor in PhoneSensor.values()) {
            val device = record.devices[sensor]
            if (device == null) {
                devices.remove(sensor.id)
                continue
            }
            val stored = devices.optJSONObject(sensor.id) ?: JSONObject()
            stored.put(NAME, device.name)
            val ref = device.ref
            if (ref == null) {
                listOf(IDX, HARDWARE, TYPE, SUB_TYPE).forEach { stored.remove(it) }
            } else {
                stored.put(IDX, ref.idx).put(HARDWARE, ref.hardwareIdx).put(TYPE, ref.type).put(SUB_TYPE, ref.subType)
            }
            val sent = device.sent
            if (sent == null) {
                stored.remove(SENT)
            } else {
                stored.put(SENT, JSONObject().put(NVALUE, sent.nvalue).put(SVALUE, sent.svalue).put(AT, sent.at)
                    .put(ADDRESS_AT, sent.addressAt))
            }
            stored.remove(PROBLEM)
            stored.putOpt(PROBLEM, device.problem?.name)
                .put(REFUSALS, device.refusals).put(REFUSED_AT, device.refusedAt)
            if (device.hide) stored.put(HIDE, true).put(HIDE_AT, device.hideAt)
            else stored.apply { remove(HIDE); remove(HIDE_AT) }
            if (device.hide && device.iconSet) stored.put(ICON_SET, true) else stored.remove(ICON_SET)
            stored.remove(CREATED_IDX)
            stored.putOpt(CREATED_IDX, device.createdIdx)
            devices.put(sensor.id, stored)
        }
        // putOpt leaves a null out, so what was there has to go first
        json.remove(HARDWARE_NAME)
        json.remove(HARDWARE)
        json.remove(CODE)
        json.putOpt(CODE, record.code).put(AS_NEW, record.addAsNew).put(
            FOUND, JSONArray(record.found.map { JSONObject().put(IDX, it.idx).put(NAME, it.name) }),
        )
        return json.putOpt(HARDWARE_NAME, record.hardwareName).putOpt(HARDWARE, record.hardwareIdx)
            .put(DEVICES, devices).put(FAILURES, record.authFailures).put(FAILED_AT, record.failedAt)
            .put(REFUSED, record.creationRefused).put(ACCEPTED, record.accepted)
            .put(HARDWARE_REFUSALS, record.hardwareRefusals).put(HARDWARE_REFUSED_AT, record.hardwareRefusedAt)
            .put(FAILED_RUNS, record.failedRuns).put(FAILED_RUN_AT, record.failedRunAt).put(SILENT, record.silent)
    }

    companion object {
        /** Name of the preferences file. */
        const val FILE = "phone_sensors"
        val INTERVALS = listOf(15, 30, 60)

        /** One for all instances: the page and the worker each make their own. */
        private val LOCK = Any()

        /** Whether this process saw that the data is this install's own. */
        private var checked = false

        private const val KEY = "state"
        private const val ON = "on"
        private const val INTERVAL = "interval"
        private const val FASTER = "faster"
        private const val CHOICES = "choices"
        private const val OPTIONS = "options"
        private const val OK_AT = "okAt"
        private const val HEARD = "heard"
        private const val GAP = "gap"
        private const val SINCE = "since"
        private const val MILLIS = "millis"
        private const val DISMISSED = "dismissed"
        private const val BATTERY_TOLD = "batteryTold"
        private const val CONSENT = "consent"
        private const val HEALTH_CONSENT = "healthConsent"
        private const val HEALTH_PROBLEM = "healthProblem"
        private const val HEALTH_FIRST = "healthFirst"
        private const val HOSTS = "hosts"
        private const val SILENT = "silent"
        private const val VERSION = "version"
        private const val WALL = "wall"
        private const val UP = "up"
        private const val BOOT = "boot"
        private const val FOREGROUND_AT = "foregroundAt"
        private const val FACTOR = "factor"
        private const val WIFI_ONLY = "wifiOnly"
        private const val SERVER = "server"
        private const val SERVERS = "servers"
        private const val CODE = "code"
        private const val PHONE = "phone"
        private const val RESULT = "result"
        private const val RESULT_AT = "resultAt"
        private const val ID = "id"
        private const val NAME = "name"
        private const val HARDWARE = "hardware"
        private const val HARDWARE_NAME = "hardwareName"
        private const val DEVICES = "devices"
        // older builds paused for any failure under "failures": those pauses must not outlive the update
        private const val FAILURES = "signInFailures"
        private const val FAILED_AT = "signInFailedAt"
        private const val REFUSED = "refused"
        private const val IDX = "idx"
        private const val TYPE = "type"
        private const val SUB_TYPE = "subType"
        private const val SENT = "sent"
        private const val NO_POSITION = "noPosition"
        private const val NO_HOME = "noHome"
        private const val WATCH = "watch"
        private const val WATCH_NODE = "watchNode"
        private const val WATCH_LAST = "watchLast"
        private const val EVENTS = "events"
        private const val EVENT_VALUE = "value"
        private const val CLEARED = "cleared"
        private const val ASKED = "asked"
        private const val NOT_LISTENING = "notListening"
        private const val ADDRESS_FAILS = "addressFails"

        /** How many runs in a row without an address are told. */
        const val NO_ADDRESS_AT = 3
        private const val ADDRESS_AT = "addressAt"
        private const val NVALUE = "n"
        private const val SVALUE = "s"
        private const val AT = "t"
        private const val PROBLEM = "problem"
        private const val REFUSALS = "refusals"
        private const val REFUSED_AT = "refusedAt"
        private const val HIDE = "hide"
        private const val HIDE_AT = "hideAt"
        private const val ICON_SET = "iconSet"
        private const val CREATED_IDX = "createdIdx"
        private const val FOUND = "found"
        private const val AS_NEW = "asNew"
        private const val ACCEPTED = "accepted"
        private const val HARDWARE_REFUSALS = "hardwareRefusals"
        private const val HARDWARE_REFUSED_AT = "hardwareRefusedAt"
        private const val FAILED_RUNS = "failedRuns"
        private const val FAILED_RUN_AT = "failedRunAt"
        private const val CURRENT_SEEN = "currentSeen"

        fun moment(context: Context) = Moment(
            System.currentTimeMillis(), SystemClock.elapsedRealtime(),
            Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, 0),
        )

        fun of(context: Context): SensorStore {
            val prefs = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            val app = context.applicationContext
            val store = SensorStore(object : SensorPrefs {
                override fun get(key: String): String? = prefs.getString(key, null)
                override fun put(key: String, value: String): Boolean = prefs.edit().putString(key, value).commit()
            }) { moment(app) }
            // before anything reads or writes it
            synchronized(LOCK) { if (!checked) checked = InstallCheck.run(context.applicationContext, store) }
            return store
        }
    }
}
