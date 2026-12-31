package nl.hnogames.domoticz.ui.sensors

import androidx.annotation.StringRes
import androidx.work.WorkInfo
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.permissions.Feature
import nl.hnogames.domoticz.sensors.ChosenServer
import nl.hnogames.domoticz.sensors.DeviceProblem
import nl.hnogames.domoticz.sensors.PhoneSensor
import nl.hnogames.domoticz.sensors.SensorBlock
import nl.hnogames.domoticz.sensors.SensorNeeds
import nl.hnogames.domoticz.sensors.needs
import nl.hnogames.domoticz.sensors.health
import nl.hnogames.domoticz.sensors.source.HealthProblem
import nl.hnogames.domoticz.sensors.SensorBackoff
import nl.hnogames.domoticz.sensors.SensorCategory
import nl.hnogames.domoticz.sensors.SensorIdentity
import nl.hnogames.domoticz.sensors.SensorOptions
import nl.hnogames.domoticz.sensors.SensorPolicy
import nl.hnogames.domoticz.sensors.SensorResult
import nl.hnogames.domoticz.sensors.Moment
import nl.hnogames.domoticz.sensors.SendPlan
import nl.hnogames.domoticz.sensors.StoredDevice
import nl.hnogames.domoticz.sensors.source.WatchStatus
import nl.hnogames.domoticz.sensors.SensorState
import nl.hnogames.domoticz.sensors.SensorValue
import nl.hnogames.domoticz.sensors.Sent
import nl.hnogames.domoticz.sensors.ServerRecord
import nl.hnogames.domoticzapi.Containers.ServerInfo
import nl.hnogames.domoticzapi.Utils.ServerMatch
import java.text.Normalizer
import java.util.Locale

/** What needs the user's attention. In the order of urgency: only the first one shows. */
enum class SensorsBanner {
    NO_SERVER, SIGN_IN, NO_RIGHTS, NO_SWITCH_RIGHTS, EXISTING_PHONE, HARDWARE_UNKNOWN, SERVER_GONE, LOCAL_NETWORK, NO_CONNECTION, REFUSED, FAILED, REDIRECTED,
    /** Premium ended and a chosen sensor needs it. Above the ones below, as sending less explains more than they do. */
    PAUSED,
    /** The location warning was not agreed to for this server. */
    CONFIRM_LOCATION,
    OVERDUE,
    /** Sending waits after a refusal, and nothing above says why. */
    HELD,
}

/** The run asked for now, as WorkManager has it. */
enum class SensorsBusy { NO, RUNNING, WAITING }

enum class MasterStatus { OFF, SENDING, WAITING, SENT, ON }

enum class SensorStatus { NONE, SENT, MISSING, DIFFERENT, FORBIDDEN, PAUSED, UNREADABLE, UNSEEN, WAITING_WIFI, NO_POSITION, NO_HOME, NO_ADDRESS,
    UNAVAILABLE, CONFIRM, NEEDS_PERMISSION, NEEDS_PRECISE, NEEDS_BACKGROUND, LOCATION_OFF, NOT_SECURE, NOT_HOME, NO_HOME_WIFI, VPN,
    NOT_LISTENING, NO_WATCH, WATCH_APP, WATCH_UNREACHABLE, PHONE_APP, NO_WRIST, WATCH_AWAY,
    HEALTH_CONFIRM, HEALTH_APP, HEALTH_PERMISSION, HEALTH_BACKGROUND, HEALTH_FAILED, HEALTH_NO_DATA, HEALTH_REFUSED, HEALTH_SETTLING,
}

enum class SensorsSetting { SERVER, PHONE_NAME, WATCH, INTERVAL, FASTER, SEND_NOW, BATTERY, RUNS, REMOVE }

sealed class SensorsRow {
    /**
     * [devicesStay] says that turning off left devices in Domoticz, [freeOnly] that premium ended and only the free
     * sensors are sent, [premiumOnly] that it ended and no free sensor is chosen.
     */
    data class Master(
        val on: Boolean, val status: MasterStatus, val sentAt: Long, val devicesStay: Boolean,
        val freeOnly: Boolean = false,
        val premiumOnly: Boolean = false,
    ) : SensorsRow()

    /** [signIn] says that a two-factor code is waited for, so that only signing in helps. */
    data class Banner(
        val banner: SensorsBanner,
        val server: String,
        val found: List<String>,
        val signIn: Boolean = false,
        /** Until when nothing is sent by itself; 0 when sending is not paused. */
        val pausedUntil: Long = 0,
    ) : SensorsRow()

    /** Updates had stopped for this many hours. */
    data class Stopped(val hours: Int) : SensorsRow()

    data class Setting(val setting: SensorsSetting, val value: String, val enabled: Boolean, val interval: Int = 0,
        /** For a setting which is a switch. */
        val checked: Boolean = false) :
        SensorsRow()

    /**
     * The head of a group of sensors; [group] is null for those which are on. [on] of [of] sensors are on.
     * Not [collapsible] while searching.
     */
    data class Header(
        val group: SensorCategory?,
        val on: Int,
        val of: Int,
        val open: Boolean,
        val collapsible: Boolean,
        /** Which of the two buttons for the whole group are shown. */
        val turnOn: Boolean = false,
        val turnOff: Boolean = false,
    ) : SensorsRow() {
        /** What the open groups are remembered by. */
        val id: String get() = group?.name ?: GROUP_ON
    }

    /** The search found no sensor. */
    object NoMatch : SensorsRow()

    class Sensor(
        val sensor: PhoneSensor,
        val on: Boolean,
        /** What would be sent now; null when the phone does not tell, or was not asked yet. */
        val value: SensorValue?,
        val status: SensorStatus,
        val sentAt: Long,
        /** False until the phone was asked; the line of the value is kept free for the answer. */
        val asked: Boolean = true,
    ) : SensorsRow()

    /** The stored data cannot be read. */
    object Unreadable : SensorsRow()

    /** What stays the same when the page is built again, so that a row keeps its view and its focus. */
    val key: String
        get() = when (this) {
            is Master -> "master"
            is Banner -> "banner"
            is Stopped -> "stopped"
            is Setting -> "setting:$setting"
            is Header -> "header:$id"
            is Sensor -> "sensor:$sensor"
            NoMatch -> "no_match"
            Unreadable -> "unreadable"
        }

    companion object {
        const val GROUP_ON = "on"
    }
}

/** The page as a list of rows. */
object SensorsModel {
    /** Whether the page looks for watches: only when a watch value can be sent at all. */
    fun looksForWatches(state: SensorState?, premium: Boolean, supported: (PhoneSensor) -> Boolean): Boolean =
        premium && state != null && state.on &&
            PhoneSensor.values().any { it.watch && supported(it) && state.chosen(it) }

    /** An entry without any address is the blank one of a new install: nothing can be set up on it. */
    fun isConfigured(server: ServerInfo): Boolean =
        !server.remoteServerUrl.isNullOrBlank() || !server.localServerUrl.isNullOrBlank()

    /** The chosen server among [servers]; null when none is chosen or it is gone. */
    fun target(chosen: ChosenServer?, servers: List<ServerInfo>): ServerInfo? =
        chosen?.let { ServerMatch.find(servers, it.id, it.name) }

    /** Which of [servers] turning on takes without asking; null when the user has to choose. */
    fun serverToUse(chosen: ChosenServer?, servers: List<ServerInfo>): ServerInfo? {
        val usable = servers.filter(::isConfigured)
        return target(chosen, servers)?.takeIf { it in usable } ?: usable.singleOrNull()
    }

    /**
     * Whether taking [picked] while sending needs the setup question first: not for the current server, nor for one
     * which already has our hardware. [picked] may come from another load of the servers than [servers]; [record] is
     * asked with one of [servers].
     */
    fun asksSetup(
        state: SensorState, picked: ServerInfo, servers: List<ServerInfo>, record: (ServerInfo) -> ServerRecord?,
    ): Boolean {
        if (!state.on) return false
        val server = ServerMatch.find(servers, picked.serverUniqueId, picked.serverName) ?: return true
        if (server === target(state.server, servers)) return false
        return record(server)?.hardwareName == null
    }

    /**
     * What a run asked for now is doing. Queued work only waits for a connection when there is none; else it starts
     * at once.
     */
    fun busy(work: List<WorkInfo.State>, online: Boolean): SensorsBusy = when {
        WorkInfo.State.RUNNING in work -> SensorsBusy.RUNNING
        work.all { it.isFinished } -> SensorsBusy.NO
        online -> SensorsBusy.RUNNING
        else -> SensorsBusy.WAITING
    }

    /**
     * [server] is the chosen one's name, or empty; [record] what is stored about it. [read] is only asked for the
     * sensors which get a row, and gives null when the phone was not asked yet. [open] holds the ids of the open
     * groups; while there is a [query] every group with a match is open.
     */
    fun rows(
        state: SensorState?,
        record: ServerRecord?,
        server: String,
        serverGone: Boolean,
        serverCount: Int,
        paused: Boolean,
        busy: SensorsBusy,
        defaultPhoneName: String,
        read: (PhoneSensor) -> Seen?,
        codeAwaited: Boolean = false,
        open: Set<String> = setOf(SensorsRow.GROUP_ON),
        query: String = "",
        name: (PhoneSensor) -> String = { it.id },
        supported: (PhoneSensor) -> Boolean = { true },
        now: Long = System.currentTimeMillis(),
        up: Long = 0,
        boot: Int = 0,
        onWifi: Boolean = true,
        /** What keeps a chosen sensor from being sent, see [SensorGate]. */
        blocked: (PhoneSensor) -> SensorBlock? = { null },
        /** Whether the location warning was agreed to for the chosen server. */
        consented: Boolean = true,
        needs: (PhoneSensor) -> SensorNeeds = { it.needs },
        /** False for a sensor whose permission this phone cannot give. */
        available: (PhoneSensor) -> Boolean = { true },
        /** Whether the battery use of the app is unrestricted. */
        unrestricted: Boolean = false,
        /** Which watch is used, when that can be chosen; null when there is nothing to choose. */
        watch: String? = null,
    ): List<SensorsRow> {
        if (state == null) return listOf(SensorsRow.Unreadable)
        val known = record ?: ServerRecord()
        val rows = ArrayList<SensorsRow>()

        // a run which had nothing new to send also counts
        val sentAt = maxOf(state.lastOkAt, known.devices.values.maxOfOrNull { it.sent?.at ?: 0L } ?: 0L)
        val status = when {
            !state.on -> MasterStatus.OFF
            busy == SensorsBusy.RUNNING -> MasterStatus.SENDING
            busy == SensorsBusy.WAITING -> MasterStatus.WAITING
            sentAt > 0 -> MasterStatus.SENT
            else -> MasterStatus.ON
        }
        val wanted = fold(query.trim())
        val searching = wanted.isNotEmpty()
        if (!searching) {
            val freeChosen = PhoneSensor.values().any { !it.premium && supported(it) && state.chosen(it) }
            rows += SensorsRow.Master(
                state.on, status, sentAt, !state.on && known.devices.values.any { it.ref != null },
                freeOnly = state.on && premiumPaused(state, paused) && freeChosen,
                premiumOnly = state.on && premiumPaused(state, paused) && !freeChosen,
            )
        }

        val late = busy == SensorsBusy.NO && SensorPolicy.overdue(state, paused, Moment(now, up, boot))
        val until = if (!state.on) 0 else maxOf(
            SensorBackoff.until(known.authFailures, known.failedAt, now),
            SensorBackoff.untilAfterFailed(known.failedRuns, known.failedRunAt, now),
        )
        val shown = if (serverCount == 0) {
            SensorsBanner.NO_SERVER
        } else {
            val unconfirmed = !consented && PhoneSensor.values().any {
                needs(it).location && supported(it) && SensorPolicy.sends(it, state.chosen(it), paused)
            }
            banner(state, known, serverGone, paused, late, until > 0, unconfirmed)
        }
        shown?.let {
            rows += SensorsRow.Banner(
                it, server, known.found.map { phone -> phone.name }, it == SensorsBanner.SIGN_IN && codeAwaited,
                if (it == SensorsBanner.NO_SERVER) 0 else until,
            )
        }

        // not next to the banner which says that they are stopped now, or which names another reason
        if (!searching && state.on && !unrestricted && state.stopped > 0 && shown !in HIDES_STOPPED) {
            rows += SensorsRow.Stopped((state.stopped / 3_600_000L).toInt().coerceAtLeast(1))
        }

        if (!searching) {
            rows += SensorsRow.Setting(SensorsSetting.SERVER, server, serverGone || serverCount > 1)
            rows += SensorsRow.Setting(
                SensorsSetting.PHONE_NAME,
                // the name the devices get, which is the one of the hardware once there is one
                known.hardwareName?.let(SensorIdentity::phoneNameOf) ?: state.phoneName ?: defaultPhoneName,
                known.hardwareName == null,
            )
            if (watch != null) rows += SensorsRow.Setting(SensorsSetting.WATCH, watch, true)
            rows += SensorsRow.Setting(SensorsSetting.INTERVAL, "", true, state.intervalMinutes)
            rows += SensorsRow.Setting(SensorsSetting.FASTER, "", true, checked = state.faster)
            rows += SensorsRow.Setting(SensorsSetting.SEND_NOW, "", state.on && !serverGone)
            rows += SensorsRow.Setting(SensorsSetting.BATTERY, "", true, checked = unrestricted)
            rows += SensorsRow.Setting(SensorsSetting.RUNS, "", true)
        }

        fun row(sensor: PhoneSensor): SensorsRow.Sensor {
            val seen = read(sensor)
            val chosen = state.chosen(sensor)
            val device = known.devices[sensor]
            val block = if (chosen) blocked(sensor)?.let(::statusOf) else null
            val sensorStatus = when {
                !available(sensor) -> SensorStatus.UNAVAILABLE
                chosen && !SensorPolicy.sends(sensor, chosen, paused) -> SensorStatus.PAUSED
                block != null -> block
                state.on && chosen && device?.problem == DeviceProblem.MISSING -> SensorStatus.MISSING
                state.on && chosen && device?.problem == DeviceProblem.DIFFERENT -> SensorStatus.DIFFERENT
                state.on && chosen && device?.problem == DeviceProblem.FORBIDDEN -> SensorStatus.FORBIDDEN
                // made and never listed: only turning the sensor off and on asks again
                state.on && chosen && device?.ref == null && device?.createdIdx != null -> SensorStatus.UNSEEN
                // one which is off may lack its permission only
                seen != null && seen.value == null && !sensor.location && !sensor.kept && !sensor.watch && sensor.health == null && (chosen || needs(sensor).feature == null) ->
                    SensorStatus.UNREADABLE
                chosen && waitsForWifi(
                    state, sensor, device, seen?.value, onWifi, now,
                    sensor.partner?.let { known.devices[it] }, sensor.partner?.let { read(it)?.value },
                ) -> SensorStatus.WAITING_WIFI
                state.on && chosen && sensor in state.notListening -> SensorStatus.NOT_LISTENING
                state.on && chosen && sensor.needsHome && state.noHome -> SensorStatus.NO_HOME
                state.on && chosen && sensor in state.noPosition -> SensorStatus.NO_POSITION
                state.on && chosen && sensor == PhoneSensor.ADDRESS && state.noAddress -> SensorStatus.NO_ADDRESS
                state.on && chosen && watchStatus(state, sensor) != null -> watchStatus(state, sensor)!!
                state.on && chosen && healthStatus(state, sensor) != null -> healthStatus(state, sensor)!!
                state.on && chosen && device?.sent != null -> SensorStatus.SENT
                else -> SensorStatus.NONE
            }
            val value = shown(sensor, seen?.value, device?.sent)
            // the line of a position which no run has asked for yet stays empty
            val asked = seen != null && (value != null || (!sensor.location && !sensor.watch))
            return SensorsRow.Sensor(sensor, chosen, value, sensorStatus, device?.sent?.at ?: 0L, asked)
        }

        var found = false
        fun group(category: SensorCategory?, sensors: List<PhoneSensor>, on: Int, of: Int) {
            val shown = if (searching) sensors.filter { wanted in fold(name(it)) } else sensors
            // a group with everything on stays, so that it can be turned off as a whole
            if (shown.isEmpty() && (searching || on == 0)) return
            found = true
            val expanded = searching || (category?.name ?: SensorsRow.GROUP_ON) in open
            // for the whole group, not for what a search leaves of it
            val buttons = expanded && !searching
            rows += SensorsRow.Header(
                category, on, of, expanded, !searching,
                turnOn = buttons && category != null && on < of, turnOff = buttons && on > 0,
            )
            if (expanded) shown.forEach { rows += row(it) }
        }

        val all = PhoneSensor.values().filter(supported)
        val (chosen, others) = all.partition { state.chosen(it) }
        group(null, chosen, chosen.size, chosen.size)
        for (category in SensorCategory.values()) {
            val of = all.count { it.group == category }
            val rest = others.filter { it.group == category }
            group(category, rest, of - rest.size, of)
        }
        if (searching && !found) rows += SensorsRow.NoMatch
        // also for hardware of ours which was left without devices, so that it can still be removed
        val removable = known.devices.values.any { it.ref != null } || (known.hardwareIdx != null && known.code == null)
        if (!searching && !serverGone && removable) {
            rows += SensorsRow.Setting(SensorsSetting.REMOVE, "", true)
        }
        return rows
    }

    /** The health sensors which a page may read, see [ReadingCache.openHealth]. */
    fun openHealth(state: SensorState?, server: ServerInfo?, servers: List<ServerInfo>): Set<PhoneSensor> {
        if (state == null || !state.on || server == null) return emptySet()
        return PhoneSensor.values().filter { sensor ->
            val kind = sensor.health
            kind != null && state.chosen(sensor) && state.healthConsented(kind.group, server, servers)
        }.toSet()
    }

    /** Why the last read of Health Connect gave [sensor] nothing. */
    fun healthStatus(state: SensorState, sensor: PhoneSensor): SensorStatus? =
        when (sensor.health?.let(state::healthProblem)) {
            HealthProblem.FAILED -> SensorStatus.HEALTH_FAILED
            HealthProblem.NO_DATA -> SensorStatus.HEALTH_NO_DATA
            HealthProblem.REFUSED -> SensorStatus.HEALTH_REFUSED
            HealthProblem.SETTLING -> SensorStatus.HEALTH_SETTLING
            null -> null
        }

    /** Why the watch gave [sensor] nothing. Whether it is connected is told by the phone, so that one is not held. */
    fun watchStatus(state: SensorState, sensor: PhoneSensor): SensorStatus? =
        state.watch?.takeIf { sensor.watch && sensor != PhoneSensor.WATCH_CONNECTED }?.let {
            when (it) {
                WatchStatus.NO_WATCH -> SensorStatus.NO_WATCH
                WatchStatus.NO_APP -> SensorStatus.WATCH_APP
                WatchStatus.NO_REPLY -> SensorStatus.WATCH_UNREACHABLE
                WatchStatus.PHONE_OLD -> SensorStatus.PHONE_APP
                WatchStatus.CHOSEN_AWAY -> SensorStatus.WATCH_AWAY
                WatchStatus.NO_WRIST -> SensorStatus.NO_WRIST.takeIf { _ -> sensor == PhoneSensor.WATCH_ON_WRIST }
            }
        }

    /** The sensors which turning [group] on or off changes; null is the group of those which are on. */
    fun groupChange(
        group: SensorCategory?, on: Boolean, chosen: (PhoneSensor) -> Boolean, supported: (PhoneSensor) -> Boolean,
    ): List<PhoneSensor> = PhoneSensor.values().filter {
        supported(it) && (group == null || it.group == group) && chosen(it) != on
    }

    /**
     * Whether something which keeps the sensor back is worth a fix now: it is on, needs something, and is not resting
     * with premium.
     */
    fun fixable(
        sensor: PhoneSensor, chosen: Boolean, paused: Boolean, needs: SensorNeeds = sensor.needs,
    ): Boolean = SensorPolicy.sends(sensor, chosen, paused) && (needs.location || needs.feature != null || needs.health != null)

    /** How a row tells a block; null for one which is nothing to tell, as the next run tries again. */
    fun statusOf(block: SensorBlock): SensorStatus? = when (block) {
        SensorBlock.CONSENT -> SensorStatus.CONFIRM
        SensorBlock.PERMISSION -> SensorStatus.NEEDS_PERMISSION
        SensorBlock.PRECISE -> SensorStatus.NEEDS_PRECISE
        SensorBlock.BACKGROUND -> SensorStatus.NEEDS_BACKGROUND
        SensorBlock.LOCATION_OFF -> SensorStatus.LOCATION_OFF
        SensorBlock.NOT_SECURE -> SensorStatus.NOT_SECURE
        SensorBlock.NOT_HOME -> SensorStatus.NOT_HOME
        SensorBlock.NO_HOME_WIFI -> SensorStatus.NO_HOME_WIFI
        SensorBlock.VPN -> SensorStatus.VPN
        SensorBlock.ADDRESS_UNKNOWN -> null
        SensorBlock.HEALTH_APP -> SensorStatus.HEALTH_APP
        SensorBlock.HEALTH_CONSENT -> SensorStatus.HEALTH_CONFIRM
        SensorBlock.HEALTH_PERMISSION -> SensorStatus.HEALTH_PERMISSION
        SensorBlock.HEALTH_BACKGROUND -> SensorStatus.HEALTH_BACKGROUND
    }

    /** What a sensor's own page tells about something which keeps it back, and its button when there is one. */
    data class BlockedCard(@StringRes val text: Int, @StringRes val action: Int? = null)

    /** Null for a block which is nothing to tell. [available] is false when the phone cannot give the permission. */
    fun blockedCard(block: SensorBlock, available: Boolean): BlockedCard? = when {
        statusOf(block) == null -> null
        !available -> BlockedCard(R.string.sensors_status_unavailable)
        else -> when (block) {
            SensorBlock.CONSENT -> BlockedCard(R.string.sensors_status_confirm, R.string.sensors_review)
            SensorBlock.HEALTH_APP -> BlockedCard(R.string.sensors_health_app, R.string.sensors_health_get)
            SensorBlock.HEALTH_CONSENT -> BlockedCard(R.string.sensors_health_confirm, R.string.sensors_review)
            SensorBlock.HEALTH_PERMISSION -> BlockedCard(R.string.sensors_health_permission, R.string.perm_fix)
            SensorBlock.HEALTH_BACKGROUND -> BlockedCard(R.string.sensors_health_background, R.string.perm_fix)
            SensorBlock.PERMISSION -> BlockedCard(R.string.sensors_status_permission, R.string.perm_fix)
            SensorBlock.PRECISE -> BlockedCard(R.string.sensors_status_precise, R.string.perm_fix)
            SensorBlock.BACKGROUND -> BlockedCard(R.string.sensors_status_background, R.string.perm_fix)
            SensorBlock.LOCATION_OFF ->
                BlockedCard(R.string.sensors_status_location_off, R.string.perm_sys_open_settings)
            SensorBlock.NOT_HOME -> BlockedCard(R.string.sensors_status_not_home)
            SensorBlock.NO_HOME_WIFI -> BlockedCard(R.string.sensors_status_no_home_wifi)
            SensorBlock.VPN -> BlockedCard(R.string.sensors_status_vpn)
            else -> BlockedCard(R.string.sensors_detail_not_secure)
        }
    }

    /** Those of [sensors] which can go on as they are, and those for which something is to be asked first. */
    fun withoutQuestions(
        sensors: List<PhoneSensor>, consented: Boolean, needs: (PhoneSensor) -> SensorNeeds = { it.needs },
        health: (SensorNeeds) -> HealthAsk? = { null },
        usable: (Feature) -> Boolean,
    ): Pair<List<PhoneSensor>, List<PhoneSensor>> =
        sensors.partition { askStep(needs(it), consented, health(needs(it)), usable) == AskStep.NONE }

    /** A group is changed as a whole or not at all. */
    fun mayChangeAll(sensors: List<PhoneSensor>, premium: Boolean, on: Boolean): Boolean =
        sensors.all { SensorPolicy.mayChange(it, premium, on) }

    private val MARKS = Regex("\\p{M}+")

    /** For a search which does not mind case or accents. */
    private fun fold(text: String): String =
        MARKS.replace(Normalizer.normalize(text, Normalizer.Form.NFD), "").lowercase(Locale.ROOT)

    /**
     * The value a page shows. The pages never ask for a position, so without one of a run in this process it is the one
     * which was last sent.
     */
    fun shown(sensor: PhoneSensor, seen: SensorValue?, sent: Sent?): SensorValue? =
        seen?.takeUnless { it.unsure && sent != null } ?: sent?.takeIf { sensor.location }?.let { SensorValue(it.nvalue, it.svalue) }

    /**
     * Whether "Only on Wi-Fi" keeps back a value which would be sent now, or the device which it would go to, as none
     * is made while the value may not go. [partnerDevice] and [partnerValue] are of the
     * [partner][PhoneSensor.partner], which can make a value due.
     */
    fun waitsForWifi(
        state: SensorState, sensor: PhoneSensor, device: StoredDevice?, value: SensorValue?, onWifi: Boolean, now: Long,
        partnerDevice: StoredDevice? = null, partnerValue: SensorValue? = null,
    ): Boolean {
        if (onWifi || !state.on || !sensor.mayWaitForWifi || !state.wifiOnly(sensor)) return false
        if (device?.ref == null) return true
        val next = value ?: return false
        if (SendPlan.due(sensor, device.sent, next, now, state.options(sensor).factor) != null) return true
        val partner = sensor.partner?.takeIf { state.chosen(it) && partnerDevice?.ref != null } ?: return false
        return SendPlan.dueWithPartner(device.sent, next, partnerDevice?.sent) {
            partnerValue?.let {
                SendPlan.due(partner, partnerDevice?.sent, it, now, state.options(partner).factor)
            }
        } != null
    }

    /** What a page stores for a chosen [factor], null when nothing changes. Wi-Fi stays as the switch shows it. */
    fun factorChange(state: SensorState, sensor: PhoneSensor, factor: Int): SensorOptions? =
        state.options(sensor).takeIf { it.factor != factor }
            ?.copy(factor = factor, wifiOnly = state.wifiOnly(sensor))

    /** The same for the "Only on Wi-Fi" switch, which also shows what the partner holds. */
    fun wifiChange(state: SensorState, sensor: PhoneSensor, on: Boolean): SensorOptions? =
        if (state.wifiOnly(sensor) == on) null else state.options(sensor).copy(wifiOnly = on)

    private fun banner(
        state: SensorState, record: ServerRecord, serverGone: Boolean, paused: Boolean, late: Boolean, held: Boolean,
        unconfirmed: Boolean,
    ): SensorsBanner? {
        val last = state.lastResult
        val active = if (!state.on) {
            null
        } else {
            SensorsBanner.values().firstOrNull {
                when (it) {
                    SensorsBanner.NO_SERVER -> false
                    SensorsBanner.SIGN_IN -> last == SensorResult.SIGN_IN
                    SensorsBanner.NO_RIGHTS -> record.creationRefused || last == SensorResult.NO_RIGHTS
                    SensorsBanner.NO_SWITCH_RIGHTS -> last == SensorResult.NO_SWITCH_RIGHTS
                    // gone once answered
                    SensorsBanner.EXISTING_PHONE -> record.found.isNotEmpty()
                    SensorsBanner.HARDWARE_UNKNOWN ->
                        last == SensorResult.HARDWARE_UNKNOWN && record.hardwareIdx != null
                    SensorsBanner.SERVER_GONE -> serverGone
                    SensorsBanner.LOCAL_NETWORK -> last == SensorResult.LOCAL_NETWORK
                    SensorsBanner.NO_CONNECTION -> last == SensorResult.NO_CONNECTION
                    SensorsBanner.REFUSED -> last == SensorResult.REFUSED
                    SensorsBanner.FAILED -> last == SensorResult.FAILED
                    SensorsBanner.REDIRECTED -> last == SensorResult.REDIRECTED
                    SensorsBanner.CONFIRM_LOCATION -> unconfirmed
                    SensorsBanner.OVERDUE -> late
                    SensorsBanner.HELD -> held
                    SensorsBanner.PAUSED -> premiumPaused(state, paused)
                }
            }
        }
        return active ?: if (premiumPaused(state, paused)) SensorsBanner.PAUSED else null
    }

    private val HIDES_STOPPED =
        setOf(SensorsBanner.OVERDUE, SensorsBanner.NO_CONNECTION, SensorsBanner.SIGN_IN)

    private fun premiumPaused(state: SensorState, paused: Boolean): Boolean =
        paused && PhoneSensor.values().any { it.premium && state.chosen(it) }
}
