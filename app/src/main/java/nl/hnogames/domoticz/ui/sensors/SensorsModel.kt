package nl.hnogames.domoticz.ui.sensors

import androidx.work.WorkInfo
import nl.hnogames.domoticz.sensors.DeviceProblem
import nl.hnogames.domoticz.sensors.PhoneSensor
import nl.hnogames.domoticz.sensors.SensorPolicy
import nl.hnogames.domoticz.sensors.SensorResult
import nl.hnogames.domoticz.sensors.SensorState
import nl.hnogames.domoticz.sensors.SensorValue
import nl.hnogames.domoticz.sensors.ServerRecord
import nl.hnogames.domoticzapi.Containers.ServerInfo

/** What needs the user's attention. In the order of urgency: only the first one shows. */
enum class SensorsBanner {
    NO_SERVER, SIGN_IN, NO_RIGHTS, NO_SWITCH_RIGHTS, EXISTING_PHONE, HARDWARE_UNKNOWN, SERVER_GONE, LOCAL_NETWORK, NO_CONNECTION, REFUSED, FAILED,
    PAUSED,
}

/** The run asked for now, as WorkManager has it. */
enum class SensorsBusy { NO, RUNNING, WAITING }

enum class MasterStatus { OFF, SENDING, WAITING, SENT, ON }

enum class SensorStatus { NONE, SENT, MISSING, DIFFERENT, FORBIDDEN, PAUSED, UNREADABLE }

enum class SensorsSetting { SERVER, PHONE_NAME, INTERVAL, SEND_NOW }

enum class SensorGroup(val sensors: List<PhoneSensor>) {
    BASIC(PhoneSensor.values().filter { !it.premium }),
    BATTERY(listOf(PhoneSensor.CHARGER, PhoneSensor.BATTERY_TEMPERATURE, PhoneSensor.BATTERY_HEALTH)),
    PHONE(
        listOf(
            PhoneSensor.FREE_STORAGE, PhoneSensor.RINGER, PhoneSensor.DO_NOT_DISTURB, PhoneSensor.POWER_SAVING,
            PhoneSensor.NEXT_ALARM,
        ),
    ),
}

sealed class SensorsRow {
    /** [devicesStay] says that turning off left devices in Domoticz. */
    data class Master(val on: Boolean, val status: MasterStatus, val sentAt: Long, val devicesStay: Boolean) :
        SensorsRow()

    /** [signIn] says that a two-factor code is waited for, so that only signing in helps. */
    data class Banner(
        val banner: SensorsBanner,
        val server: String,
        val found: List<String>,
        val signIn: Boolean = false,
    ) : SensorsRow()

    data class Setting(val setting: SensorsSetting, val value: String, val enabled: Boolean, val interval: Int = 0) :
        SensorsRow()

    data class Header(val group: SensorGroup) : SensorsRow()

    class Sensor(
        val sensor: PhoneSensor,
        val on: Boolean,
        /** What would be sent now; null when the phone does not tell. */
        val value: SensorValue?,
        val status: SensorStatus,
        val sentAt: Long,
    ) : SensorsRow()

    /** The stored data cannot be read. */
    object Unreadable : SensorsRow()

    /** What stays the same when the page is built again, so that a row keeps its view and its focus. */
    val key: String
        get() = when (this) {
            is Master -> "master"
            is Banner -> "banner"
            is Setting -> "setting:$setting"
            is Header -> "header:$group"
            is Sensor -> "sensor:$sensor"
            Unreadable -> "unreadable"
        }
}

/** The page as a list of rows. */
object SensorsModel {
    /** An entry without any address is the blank one of a new install: nothing can be set up on it. */
    fun isConfigured(server: ServerInfo): Boolean =
        !server.remoteServerUrl.isNullOrBlank() || !server.localServerUrl.isNullOrBlank()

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

    /** [server] is the chosen one's name, or empty; [record] what is stored about it. */
    fun rows(
        state: SensorState?,
        record: ServerRecord?,
        server: String,
        serverGone: Boolean,
        serverCount: Int,
        paused: Boolean,
        busy: SensorsBusy,
        defaultPhoneName: String,
        read: (PhoneSensor) -> SensorValue?,
        codeAwaited: Boolean = false,
    ): List<SensorsRow> {
        if (state == null) return listOf(SensorsRow.Unreadable)
        val known = record ?: ServerRecord()
        val rows = ArrayList<SensorsRow>()

        val sentAt = known.devices.values.maxOfOrNull { it.sent?.at ?: 0L } ?: 0L
        val status = when {
            !state.on -> MasterStatus.OFF
            busy == SensorsBusy.RUNNING -> MasterStatus.SENDING
            busy == SensorsBusy.WAITING -> MasterStatus.WAITING
            sentAt > 0 -> MasterStatus.SENT
            else -> MasterStatus.ON
        }
        rows += SensorsRow.Master(state.on, status, sentAt, !state.on && known.devices.values.any { it.ref != null })

        val shown = if (serverCount == 0) SensorsBanner.NO_SERVER else banner(state, known, serverGone, paused)
        shown?.let {
            rows += SensorsRow.Banner(
                it, server, known.found.map { phone -> phone.name }, it == SensorsBanner.SIGN_IN && codeAwaited,
            )
        }

        rows += SensorsRow.Setting(SensorsSetting.SERVER, server, serverGone || serverCount > 1)
        rows += SensorsRow.Setting(
            SensorsSetting.PHONE_NAME, state.phoneName ?: defaultPhoneName, known.hardwareName == null,
        )
        rows += SensorsRow.Setting(SensorsSetting.INTERVAL, "", true, state.intervalMinutes)
        rows += SensorsRow.Setting(SensorsSetting.SEND_NOW, "", state.on && !serverGone)

        for (group in SensorGroup.values()) {
            rows += SensorsRow.Header(group)
            for (sensor in group.sensors) {
                val value = read(sensor)
                val chosen = state.chosen(sensor)
                val device = known.devices[sensor]
                val sensorStatus = when {
                    chosen && !SensorPolicy.sends(sensor, chosen, paused) -> SensorStatus.PAUSED
                    state.on && chosen && device?.problem == DeviceProblem.MISSING -> SensorStatus.MISSING
                    state.on && chosen && device?.problem == DeviceProblem.DIFFERENT -> SensorStatus.DIFFERENT
                    state.on && chosen && device?.problem == DeviceProblem.FORBIDDEN -> SensorStatus.FORBIDDEN
                    value == null -> SensorStatus.UNREADABLE
                    state.on && chosen && device?.sent != null -> SensorStatus.SENT
                    else -> SensorStatus.NONE
                }
                rows += SensorsRow.Sensor(sensor, chosen, value, sensorStatus, device?.sent?.at ?: 0L)
            }
        }
        return rows
    }

    private fun banner(state: SensorState, record: ServerRecord, serverGone: Boolean, paused: Boolean): SensorsBanner? {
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
                    SensorsBanner.PAUSED -> false
                }
            }
        }
        val premiumPaused = paused && PhoneSensor.values().any { it.premium && state.chosen(it) }
        return active ?: if (premiumPaused) SensorsBanner.PAUSED else null
    }
}
