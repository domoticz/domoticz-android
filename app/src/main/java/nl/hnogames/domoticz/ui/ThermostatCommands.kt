package nl.hnogames.domoticz.ui

import android.app.Activity
import android.content.Context
import android.view.View
import com.google.android.material.snackbar.Snackbar
import nl.hnogames.domoticz.MainActivity
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.helpers.StaticHelper
import nl.hnogames.domoticz.ui.device.color.ColorDeviceSync
import nl.hnogames.domoticz.ui.message.CommandAnswer
import nl.hnogames.domoticz.ui.message.CommandFailure
import nl.hnogames.domoticz.ui.message.CommandFailures
import nl.hnogames.domoticz.ui.message.Resend
import nl.hnogames.domoticz.ui.message.RetryCommand
import nl.hnogames.domoticz.ui.message.TryAgain
import nl.hnogames.domoticz.utils.UsefulBits
import nl.hnogames.domoticzapi.Containers.DevicesInfo
import nl.hnogames.domoticzapi.Containers.UserInfo
import nl.hnogames.domoticzapi.DomoticzValues
import java.text.NumberFormat

/**
 * The thermostat commands of a device page (a setpoint, an evohome zone back on its schedule, a thermostat mode), shared
 * by the pages that show device cards. The page supplies what is its own: [anchor] and [activity] for the messages,
 * [currentUser] for the rights check, [onSent] for a command the server took (the page handles the result and
 * refreshes), [sync] to show the device as it is after a failure and [onNoRights] for a user without rights.
 */
class ThermostatCommands(
    private val context: Context,
    private val anchor: () -> View?,
    private val activity: () -> Activity?,
    private val currentUser: () -> UserInfo?,
    private val onSent: (String) -> Unit,
    private val sync: () -> ColorDeviceSync?,
    private val onNoRights: () -> Unit
) {
    /** A setpoint chosen in the detail sheet; [evohome] is an evohome zone, which takes no password. */
    fun setpoint(device: DevicesInfo, value: Double, evohome: Boolean) {
        if (evohome) sendEvohomeSetpoint(device, value, false) else requestThermostatSetpoint(device, value)
    }

    /** An evohome zone back on its schedule. */
    fun followSchedule(device: DevicesInfo) {
        sendEvohomeSetpoint(device, device.setPoint, true)
    }

    /** A thermostat mode chosen by name; a protected device asks for its password first. */
    fun mode(device: DevicesInfo, mode: Int) {
        val user = currentUser()
        if (user != null && user.rights <= 0) {
            message(R.string.security_no_rights)
            onNoRights()
            return
        }
        if (device.isProtected) {
            withPassword({ password -> sendMode(device, mode, password) })
        } else {
            sendMode(device, mode, null)
        }
    }

    private fun requestThermostatSetpoint(device: DevicesInfo, value: Double) {
        val user = currentUser()
        if (user != null && user.rights <= 0) {
            message(R.string.security_no_rights)
            onNoRights()
            return
        }
        if (device.isProtected) {
            withPassword({ password -> sendThermostatSetpoint(device, value, password) })
        } else {
            sendThermostatSetpoint(device, value, null)
        }
    }

    private fun withPassword(send: (String) -> Unit) {
        val dialog = PasswordDialog(context, StaticHelper.getDomoticz(context))
        dialog.show()
        dialog.onDismissListener(object : PasswordDialog.DismissListener {
            override fun onDismiss(password: String) = send(password)

            override fun onCancel() {
            }
        })
    }

    private fun sendThermostatSetpoint(device: DevicesInfo, value: Double, password: String?) {
        var action = DomoticzValues.Device.Thermostat.Action.PLUS
        if (value < device.setPoint) action = DomoticzValues.Device.Thermostat.Action.MIN
        // a protected device is never offered again, so no passcode is kept
        val resend = TryAgain.sending(context, device, RetryCommand.SETPOINT) {
            sendThermostatSetpoint(device, value, null)
        }
        StaticHelper.getDomoticz(context).setAction(
            device.idx, DomoticzValues.Json.Url.Set.TEMP, action, value, password,
            object : CommandAnswer() {
                override fun taken(result: String) {
                    Haptics.done(anchor(), setTo(value))
                    onSent(result)
                }

                override fun failed(failure: CommandFailure) = commandFailed(device, failure, resend)
            })
    }

    private fun setTo(value: Double) =
        context.getString(R.string.announce_set_to, NumberFormat.getInstance().format(value))

    /** A permanent override, or back on the schedule when [auto]. Evohome takes no password. */
    private fun sendEvohomeSetpoint(device: DevicesInfo, value: Double, auto: Boolean) {
        val params = "&setpoint=" + value + "&mode=" + (if (auto) AUTO else PERMANENT_OVERRIDE)
        val resend = TryAgain.sending(context, device, RetryCommand.SETPOINT) {
            sendEvohomeSetpoint(device, value, auto)
        }
        StaticHelper.getDomoticz(context).setDeviceUsed(
            device.idx, device.name, device.description, params,
            object : CommandAnswer() {
                override fun taken(result: String) {
                    // back on the schedule, the setpoint is the server's to say
                    Haptics.done(anchor(), if (auto) context.getString(R.string.announce_done) else setTo(value))
                    onSent(result)
                }

                override fun failed(failure: CommandFailure) = commandFailed(device, failure, resend)
            })
    }

    private fun sendMode(device: DevicesInfo, mode: Int, password: String?) {
        val resend = TryAgain.sending(context, device, RetryCommand.MODE) { sendMode(device, mode, null) }
        StaticHelper.getDomoticz(context).setAction(
            device.idx, DomoticzValues.Json.Url.Set.THERMOSTAT, DomoticzValues.Device.Thermostat.Action.TMODE, mode, password,
            object : CommandAnswer() {
                override fun taken(result: String) {
                    Haptics.done(anchor(), context.getString(R.string.announce_done))
                    onSent(result)
                }

                override fun failed(failure: CommandFailure) = commandFailed(device, failure, resend)
            })
    }

    private fun commandFailed(device: DevicesInfo, failure: CommandFailure, resend: Resend) {
        sync()?.revertDevice(device.idx)
        TryAgain.tell(activity(), context, anchor(), failure, 0, device, resend)
        CommandFailures.reread(sync(), device, failure)
    }

    private fun message(resId: Int) {
        UsefulBits.showSnackbar(context, anchor(), resId, Snackbar.LENGTH_SHORT)
        val host = activity()
        if (host is MainActivity) host.Talk(resId)
    }

    companion object {
        const val PERMANENT_OVERRIDE = "PermanentOverride"
        const val AUTO = "Auto"
    }
}
