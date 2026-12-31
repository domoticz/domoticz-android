package nl.hnogames.domoticz.ui.message

import android.app.Activity
import android.content.Context
import android.view.View
import androidx.annotation.StringRes
import nl.hnogames.domoticz.MainActivity
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.ui.Haptics
import nl.hnogames.domoticz.ui.device.KeySource
import nl.hnogames.domoticz.ui.device.card.DeviceCardModels
import nl.hnogames.domoticz.ui.device.color.ColorDeviceSync
import nl.hnogames.domoticz.utils.ServerErrors
import nl.hnogames.domoticzapi.Containers.DevicesInfo

/** Tells the user about a [CommandFailure]. */
object CommandFailures {
    /** [refused] is the text for a refusal without a reason of the server, 0 for the general one. */
    @JvmStatic
    @JvmOverloads
    fun text(context: Context, failure: CommandFailure, @StringRes refused: Int = 0): String = when (failure.kind) {
        CommandFailure.Kind.WRONG_CODE -> context.getString(R.string.security_wrong_code)
        CommandFailure.Kind.NO_RIGHTS -> context.getString(R.string.security_no_rights)
        CommandFailure.Kind.REFUSED ->
            if (failure.reason.isEmpty() && refused != 0) context.getString(refused)
            else ServerErrors.text(context, failure.reason)
        CommandFailure.Kind.NOT_SENT -> context.getString(R.string.command_not_sent)
        CommandFailure.Kind.NO_ANSWER -> context.getString(R.string.command_no_answer)
    }

    /** Shows the failure and, with the app's speech option on, says it. */
    @JvmStatic
    @JvmOverloads
    fun tell(host: Activity?, context: Context, anchor: View?, failure: CommandFailure, @StringRes refused: Int = 0) {
        val text = text(context, failure, refused)
        val message = AppMessage(
            text, MessageKind.ERROR, long = true, generic = context.getString(R.string.server_error_no_message)
        )
        AppMessages.show(context, message, anchor)
        Haptics.reject(anchor)
        if (host is MainActivity) host.Talk(text)
    }

    /**
     * Reads [device] again when the command may have run. Only a device: a scene or group shares its idx numbers with
     * them and has no read of its own.
     */
    @JvmStatic
    fun reread(sync: ColorDeviceSync?, device: DevicesInfo, failure: CommandFailure) {
        if (failure.mayHaveRun && DeviceCardModels.keyOf(device).source == KeySource.DEVICE)
            sync?.refreshDevice(device.idx)
    }
}
