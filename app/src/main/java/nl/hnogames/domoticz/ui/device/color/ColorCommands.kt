package nl.hnogames.domoticz.ui.device.color

import android.app.Activity
import android.content.Context
import android.view.View
import com.google.android.material.snackbar.Snackbar
import nl.hnogames.domoticz.MainActivity
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.helpers.StaticHelper
import nl.hnogames.domoticz.ui.PasswordDialog
import nl.hnogames.domoticz.utils.UsefulBits
import nl.hnogames.domoticzapi.Containers.DevicesInfo
import nl.hnogames.domoticzapi.Containers.UserInfo
import nl.hnogames.domoticzapi.DomoticzValues
import nl.hnogames.domoticzapi.Interfaces.setCommandReceiver

/**
 * The colour commands of a device page (a kelvin or an RGB colour, the night and full light), shared by the pages that
 * show device cards. The page supplies what is its own: [anchor] and [activity] for the messages, [currentUser] for the
 * rights check, [onSent] for a final command the server took (the page refreshes), [onFailed] for an error and
 * [onNoRights] for a user without rights.
 */
class ColorCommands(
    private val context: Context,
    private val anchor: () -> View?,
    private val activity: () -> Activity?,
    private val currentUser: () -> UserInfo?,
    private val onSent: (String) -> Unit,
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
     * the password of a protected device (which has no live values).
     */
    fun send(device: DevicesInfo, value: ColorValue, final: Boolean) {
        if (final && device.isProtected) {
            withPassword { password -> sendNow(device, value, password, true) }
        } else {
            sendNow(device, value, null, final)
        }
    }

    fun night(device: DevicesInfo) = light(device, DomoticzValues.Json.Url.Set.NIGHTLIGHT, R.string.switch_night)

    fun full(device: DevicesInfo) = light(device, DomoticzValues.Json.Url.Set.FULLLIGHT, R.string.switch_full)

    private fun light(device: DevicesInfo, jsonUrl: Int, label: Int) {
        if (device.isProtected) {
            withPassword { password -> sendLight(device, jsonUrl, label, password) }
        } else {
            sendLight(device, jsonUrl, label, null)
        }
    }

    private fun sendLight(device: DevicesInfo, jsonUrl: Int, label: Int, password: String?) {
        StaticHelper.getDomoticz(context).setAction(
            device.idx, jsonUrl, DomoticzValues.Device.Switch.Action.ON, 0, password,
            object : setCommandReceiver {
                override fun onReceiveResult(result: String) {
                    if (result.contains("WRONG CODE")) message(R.string.security_wrong_code)
                    else announce(context.getString(label) + ": " + device.name)
                }

                override fun onError(error: Exception) = failed(password)
            })
    }

    private fun sendNow(device: DevicesInfo, value: ColorValue, password: String?, final: Boolean) {
        val receiver = object : setCommandReceiver {
            override fun onReceiveResult(result: String) {
                if (result.contains("WRONG CODE")) {
                    if (final) message(R.string.security_wrong_code)
                } else if (final) {
                    announce(context.getString(R.string.color_set) + ": " + device.name, R.string.color_set)
                    onSent(result)
                }
            }

            override fun onError(error: Exception) {
                if (final) {
                    failed(password)
                    onFailed(error)
                }
            }
        }
        val domoticz = StaticHelper.getDomoticz(context)
        when (value) {
            is ColorValue.Kelvin -> domoticz.setAction(
                device.idx, DomoticzValues.Json.Url.Set.KELVIN, DomoticzValues.Device.Dimmer.Action.KELVIN,
                value.value, password, receiver
            )
            is ColorValue.Rgb -> {
                val hsv = UsefulBits.rgb2hsv(red(value.argb), green(value.argb), blue(value.argb))
                if (hsv == null || hsv.isEmpty()) return
                domoticz.setRGBColorAction(
                    device.idx, DomoticzValues.Json.Url.Set.RGBCOLOR, Math.round(hsv[0]), device.level,
                    value.argb == WHITE, password, receiver
                )
            }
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
