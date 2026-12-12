package nl.hnogames.domoticz.ui.device.color

import android.app.Activity
import android.content.Context
import android.view.View
import com.google.android.material.snackbar.Snackbar
import nl.hnogames.domoticz.MainActivity
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.helpers.StaticHelper
import nl.hnogames.domoticz.speech.SwitchResponse
import nl.hnogames.domoticz.ui.PasswordDialog
import nl.hnogames.domoticz.utils.UsefulBits
import nl.hnogames.domoticzapi.Containers.DevicesInfo
import nl.hnogames.domoticzapi.Containers.UserInfo
import nl.hnogames.domoticzapi.DomoticzValues
import nl.hnogames.domoticzapi.Interfaces.setCommandReceiver
import nl.hnogames.domoticzapi.Utils.ColorJson

/**
 * The colour commands of a device page (a kelvin or an RGB colour, the night and full light), shared by the pages that
 * show device cards. The page supplies what is its own: [anchor] and [activity] for the messages, [currentUser] for the
 * rights check, [sync] to show a colour ahead of the answer and to refresh the one device afterwards (not the whole
 * list), [onFailed] for an error and [onNoRights] for a user without rights.
 */
class ColorCommands(
    private val context: Context,
    private val anchor: () -> View?,
    private val activity: () -> Activity?,
    private val currentUser: () -> UserInfo?,
    private val sync: () -> ColorDeviceSync?,
    private val onFailed: (Exception) -> Unit,
    private val onNoRights: () -> Unit
) {
    /** False (with a message) for a user without rights: the colour sheet is not opened then. */
    fun allowed(): Boolean {
        val user = currentUser()
        if (user != null && user.rights <= 0) {
            message(R.string.security_no_rights)
            onNoRights()
            return false
        }
        return true
    }

    /**
     * Sends [value] to [device]. A live value ([final] false) goes out silently; the final one is announced and asks for
     * the password of a protected device (which has no live values). The card and the Details sheet show the colour
     * at once; a final command that the server took refreshes the device, one it refused puts the old state back
     * and is reported to [outcome] (the page shows it when the sheet is gone). A colour goes out with [brightness]
     * (percent) when the sheet has a brightness chosen, else with the level the device has.
     */
    fun send(device: DevicesInfo, value: ColorValue, final: Boolean, brightness: Int? = null, outcome: ColorOutcome? = null) {
        if (final && device.isProtected) {
            withPassword { password -> sendNow(device, value, password, true, brightness, outcome) }
        } else {
            sendNow(device, value, null, final, brightness, outcome)
        }
    }

    /**
     * The explicit Set of a protected device: the staged colour [value] (null: none) and, when [brightnessChanged], the
     * [brightness] (percent), all with the one [password] that was asked for, so there is no second prompt. A colour
     * that carries the brightness (RGB, as JSON or hue) is the only command; a kelvin one, or no colour, is followed by
     * the level. [outcome] gets one result: the first failure, a wrong code, or the success of the last command.
     */
    fun sendAuthorized(
        device: DevicesInfo, value: ColorValue?, brightness: Int, brightnessChanged: Boolean, password: String, outcome: ColorOutcome
    ) {
        val raw = ColorSendPlan.rawLevel(brightness, device.maxDimLevel)
        val setLevel = {
            level(device, raw, password, object : ColorOutcome {
                override fun onResult(ok: Boolean, reason: String): Boolean = outcome.onLevelResult(ok, reason)

                override fun onWrongCode(): Boolean = outcome.onWrongCode()
            })
        }
        val plan = ColorSendPlan.setPlan(value, brightnessChanged)
        if (value == null) {
            if (plan.sendLevel) setLevel() else outcome.onResult(true, "")
            return
        }
        val levelAfter = plan.sendLevel
        sendNow(device, value, password, true, brightness, object : ColorOutcome {
            override fun onResult(ok: Boolean, reason: String): Boolean {
                if (ok && levelAfter) {
                    setLevel()
                    return true
                }
                return outcome.onResult(ok, reason)
            }

            override fun onWrongCode(): Boolean = outcome.onWrongCode()
        })
    }

    /**
     * Sets the dim level [raw] (on the device's own scale) of [device], the way the cards do (switches, dim level). A
     * protected device asks for its password when [password] is null. A refusal or an error puts the old state back and
     * is reported to [outcome] first; a success refreshes the device and is announced when nobody showed it.
     */
    fun level(device: DevicesInfo, raw: Int, password: String?, outcome: ColorOutcome? = null) {
        if (device.isProtected && password == null) {
            withPassword { level(device, raw, it, outcome) }
            return
        }
        StaticHelper.getDomoticz(context).setAction(
            device.idx, DomoticzValues.Json.Url.Set.SWITCHES, DomoticzValues.Device.Dimmer.Action.DIM_LEVEL, raw, password,
            object : setCommandReceiver {
                override fun onReceiveResult(result: String) {
                    if (result.contains("WRONG CODE")) {
                        sync()?.revertDevice(device.idx)
                        if (outcome?.onWrongCode() != true) message(R.string.security_wrong_code)
                    } else if (!SwitchResponse.isOk(result)) {
                        refused(device, result, outcome, true)
                    } else {
                        sync()?.refreshDevice(device.idx)
                        if (outcome == null || !outcome.onResult(true, "")) {
                            announce(context.getString(R.string.color_brightness) + ": " + device.name)
                        }
                    }
                }

                override fun onError(error: Exception) {
                    sync()?.revertDevice(device.idx)
                    if (outcome == null || !outcome.onResult(false, "")) {
                        failed(password)
                        onFailed(error)
                    }
                }
            })
    }

    fun night(device: DevicesInfo, outcome: ColorOutcome? = null) =
        light(device, DomoticzValues.Json.Url.Set.NIGHTLIGHT, R.string.switch_night, outcome)

    fun full(device: DevicesInfo, outcome: ColorOutcome? = null) =
        light(device, DomoticzValues.Json.Url.Set.FULLLIGHT, R.string.switch_full, outcome)

    private fun light(device: DevicesInfo, jsonUrl: Int, label: Int, outcome: ColorOutcome?) {
        if (device.isProtected) {
            withPassword { password -> sendLight(device, jsonUrl, label, password, outcome) }
        } else {
            sendLight(device, jsonUrl, label, null, outcome)
        }
    }

    private fun sendLight(device: DevicesInfo, jsonUrl: Int, label: Int, password: String?, outcome: ColorOutcome?) {
        sync()?.previewColor(device.idx, null)
        StaticHelper.getDomoticz(context).setAction(
            device.idx, jsonUrl, DomoticzValues.Device.Switch.Action.ON, 0, password,
            object : setCommandReceiver {
                override fun onReceiveResult(result: String) {
                    if (result.contains("WRONG CODE")) {
                        sync()?.revertDevice(device.idx)
                        if (outcome?.onWrongCode() != true) message(R.string.security_wrong_code)
                    } else if (!SwitchResponse.isOk(result)) {
                        refused(device, result, outcome)
                    } else {
                        sync()?.refreshDevice(device.idx)
                        if (outcome == null || !outcome.onResult(true, "")) announce(context.getString(label) + ": " + device.name)
                    }
                }

                override fun onError(error: Exception) {
                    sync()?.revertDevice(device.idx)
                    if (outcome == null || !outcome.onResult(false, "")) {
                        failed(password)
                        onFailed(error)
                    }
                }
            })
    }

    /** The server answered, but not with OK: the old state is back and the reason goes to the open sheet, else to the page. */
    private fun refused(device: DevicesInfo, result: String, outcome: ColorOutcome?, brightness: Boolean = false) {
        sync()?.revertDevice(device.idx)
        val reason = SwitchResponse.reason(result)
        if (outcome == null || !outcome.onResult(false, reason)) {
            if (reason.isEmpty()) message(if (brightness) R.string.error_brightness else R.string.error_color)
            else UsefulBits.showSnackbar(
                context, anchor(),
                context.getString(if (brightness) R.string.error_brightness_reason else R.string.error_color_reason, reason),
                Snackbar.LENGTH_SHORT
            )
        }
    }

    private fun serverId(): String =
        runCatching { StaticHelper.getServerUtil(context).activeServer.serverUniqueId }.getOrNull().orEmpty()

    private fun sendNow(device: DevicesInfo, value: ColorValue, password: String?, final: Boolean, chosen: Int?, outcome: ColorOutcome?) {
        sync()?.previewColor(device.idx, if (value is ColorValue.Rgb && value.argb != WHITE) value.argb else null)
        val brightness = chosen ?: ColorSendPlan.brightnessPercent(device.level, device.maxDimLevel)
        val server = serverId()
        val plan = ColorSendPlan.of(value, brightness, ColorJsonSupport.capable(device.jsonObject, server, device.idx))
        sendPlan(device, plan, password, final, outcome, server)
    }

    private fun sendPlan(device: DevicesInfo, plan: ColorSendPlan, password: String?, final: Boolean, outcome: ColorOutcome?, server: String) {
        // a JSON colour the server did not take is sent once more as a hue; only the answer to that one is reported
        fun fallBack(error: Boolean, result: String?): Boolean {
            if (plan !is ColorSendPlan.Json || !ColorSendPlan.shouldFallBack(error, result)) return false
            val next = ColorSendPlan.fallback(plan) ?: return false
            // any server ERR marks the device for the session (the JSON colour is not tried for it again)
            ColorJsonSupport.markFailed(server, device.idx)
            sendPlan(device, next, password, final, outcome, server)
            return true
        }
        val receiver = object : setCommandReceiver {
            override fun onReceiveResult(result: String) {
                if (fallBack(false, result)) return
                if (result.contains("WRONG CODE")) {
                    if (final) {
                        sync()?.revertDevice(device.idx)
                        if (outcome?.onWrongCode() != true) message(R.string.security_wrong_code)
                    }
                } else if (final) {
                    if (SwitchResponse.isOk(result)) {
                        sync()?.refreshDevice(device.idx)
                        if (outcome == null || !outcome.onResult(true, "")) {
                            announce(context.getString(R.string.color_set) + ": " + device.name, R.string.color_set)
                        }
                    } else {
                        refused(device, result, outcome)
                    }
                }
            }

            override fun onError(error: Exception) {
                // a transport error says nothing about the JSON colour: no retry, no mark, only the failure is reported
                if (final) {
                    sync()?.revertDevice(device.idx)
                    if (outcome == null || !outcome.onResult(false, "")) {
                        failed(password)
                        onFailed(error)
                    }
                }
            }
        }
        val domoticz = StaticHelper.getDomoticz(context)
        when (plan) {
            is ColorSendPlan.Kelvin -> domoticz.setAction(
                device.idx, DomoticzValues.Json.Url.Set.KELVIN, DomoticzValues.Device.Dimmer.Action.KELVIN,
                plan.value, password, receiver
            )
            is ColorSendPlan.Json -> domoticz.setColorAction(
                device.idx, ColorJson.build(3, 0, plan.r, plan.g, plan.b, 0, 0), plan.brightness, password, receiver
            )
            is ColorSendPlan.Hue -> domoticz.setRGBColorAction(
                device.idx, DomoticzValues.Json.Url.Set.RGBCOLOR, plan.hue.toLong(), plan.brightness, plan.white, password, receiver
            )
        }
    }

    private fun failed(password: String?) = message(if (!UsefulBits.isEmpty(password)) R.string.security_wrong_code else R.string.error_color)

    private fun withPassword(send: (String) -> Unit) {
        val dialog = PasswordDialog(context, StaticHelper.getDomoticz(context))
        dialog.show()
        dialog.onDismissListener(object : PasswordDialog.DismissListener {
            override fun onDismiss(password: String) = send(password)

            override fun onCancel() {
            }
        })
    }

    private fun message(resId: Int) {
        UsefulBits.showSnackbar(context, anchor(), resId, Snackbar.LENGTH_SHORT)
        val host = activity()
        if (host is MainActivity) host.Talk(resId)
    }

    private fun announce(text: String, spoken: Int = 0) {
        UsefulBits.showSnackbar(context, anchor(), text, Snackbar.LENGTH_SHORT)
        val host = activity()
        if (host is MainActivity && spoken != 0) host.Talk(spoken)
    }

    companion object {
        /** An opaque white in ARGB, which the old dialogs sent as the white of an RGB light. */
        const val WHITE = -1

        fun red(argb: Int) = (argb shr 16) and 0xFF
        fun green(argb: Int) = (argb shr 8) and 0xFF
        fun blue(argb: Int) = argb and 0xFF
    }
}
