package nl.hnogames.domoticz.ui.message

import nl.hnogames.domoticz.speech.VoicePolicy
import nl.hnogames.domoticz.ui.device.DeviceJson
import nl.hnogames.domoticzapi.Containers.DevicesInfo
import nl.hnogames.domoticzapi.DomoticzValues

/** What a command does, as far as sending it once more is concerned. */
enum class RetryCommand { SWITCH, LEVEL, SELECTOR, BLIND, BLIND_STOP, PUSH, MODE, SETPOINT, COLOR, FAVORITE }

/** What a device is at one moment: all that a command can change, and what makes it one which may be sent again. */
data class RetryDevice(
    val name: String?,
    val isProtected: Boolean,
    val switchTypeVal: Int,
    val switchType: String?,
    val type: String?,
    val subType: String?,
    val on: Boolean,
    val level: Int,
    val setPoint: Double,
    val color: String?,
    val modeId: Int,
    val status: String?,
    val favorite: Boolean,
    /** [status] was written by the app, see [DevicesInfo.isStatusImitated]. */
    val imitated: Boolean = false,
) {
    override fun toString() = "RetryDevice"

    /**
     * Whether [now], read from the server, is still this device. A status which the app wrote is not compared; level
     * and the rest still tell a change. For a percentage blind "on" comes from that status as well.
     */
    fun isStill(now: RetryDevice): Boolean {
        if (!imitated) return now == this
        val blind = switchTypeVal == DomoticzValues.Device.Type.Value.BLINDPERCENTAGE ||
            switchTypeVal == DomoticzValues.Device.Type.Value.BLINDPERCENTAGESTOP
        return now.copy(status = status, on = if (blind) on else now.on, imitated = true) == this
    }

    companion object {
        fun of(d: DevicesInfo) = RetryDevice(
            d.name, d.isProtected, d.switchTypeVal, d.switchType, d.type, d.subType, d.statusBoolean, d.level,
            d.setPoint, DeviceJson.parse(d.jsonObject).optString("Color"), d.modeId, d.status, d.favoriteBoolean,
            d.isStatusImitated,
        )
    }
}

/** Which failed commands may be offered to be sent again. */
object RetryRules {
    /** These act on each send, whatever the device is. */
    private val ACTS_EACH_TIME = setOf(
        DomoticzValues.Device.Type.Name.DOORBELL, DomoticzValues.Device.Type.Name.PUSH_ON_BUTTON,
        DomoticzValues.Device.Type.Name.PUSH_OFF_BUTTON,
    )

    /**
     * Only a command which certainly did not arrive ([CommandFailure.Kind.NOT_SENT]). Never for a push button, a
     * blind stop, a scene or group, a lock, a security panel or a protected device.
     */
    fun offered(command: RetryCommand, kind: CommandFailure.Kind, device: RetryDevice): Boolean =
        kind == CommandFailure.Kind.NOT_SENT &&
            command != RetryCommand.PUSH && command != RetryCommand.BLIND_STOP &&
            device.switchType !in ACTS_EACH_TIME &&
            device.type != DomoticzValues.Scene.Type.GROUP && device.type != DomoticzValues.Scene.Type.SCENE &&
            VoicePolicy.refusal(
                device.switchTypeVal, device.switchType, device.type, device.subType, device.isProtected,
            ) == null
}

/** Whether an offer to send again still stands. */
enum class RetryStanding {
    OPEN,

    /** The screen or the server was left, or the app locked: nothing is done or said. */
    GONE,

    /** A newer command was given for the device. */
    OVERTAKEN,
}

/**
 * One offer to send a command again. Nothing is sent by itself: only [tap] does, once, and only while the offer stands
 * and the device, read again from the server, is still what it was ([before]).
 */
class Retry(
    private val before: RetryDevice,
    private val standing: () -> RetryStanding,
    /** Reads the device from the server, never from a cache; null when it is not there. */
    private val read: (found: (RetryDevice?) -> Unit, failed: () -> Unit) -> Unit,
    private val send: () -> Unit,
    /** Tells that nothing was sent as the device changed. */
    private val changed: () -> Unit,
    /** The server could still not be asked. */
    private val unread: () -> Unit,
) {
    private var used = false

    fun tap() {
        if (used) return
        used = true
        if (!open()) return
        read({ now ->
            if (open()) if (now != null && before.isStill(now)) send() else changed()
        }, {
            if (open()) unread()
        })
    }

    private fun open(): Boolean = when (standing()) {
        RetryStanding.OPEN -> true
        RetryStanding.OVERTAKEN -> {
            changed()
            false
        }
        RetryStanding.GONE -> false
    }
}

/** Counts the commands given per device, so that an offer knows when a newer one was given. */
class CommandCount {
    private val counts = HashMap<Int, Long>()

    @Synchronized
    fun next(idx: Int): Long = ((counts[idx] ?: 0L) + 1).also { counts[idx] = it }

    @Synchronized
    fun newest(idx: Int, count: Long): Boolean = counts[idx] == count
}
