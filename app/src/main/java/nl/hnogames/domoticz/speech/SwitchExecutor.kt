package nl.hnogames.domoticz.speech

import android.content.Context
import android.util.Log
import nl.hnogames.domoticz.helpers.StaticHelper
import nl.hnogames.domoticzapi.Containers.DevicesInfo
import nl.hnogames.domoticzapi.Interfaces.DevicesReceiver
import nl.hnogames.domoticzapi.Interfaces.setCommandReceiver
import java.util.ArrayList

/** Looks the device up and sends the command [SwitchCommandPlan] makes of it. Shared by MainActivity (QR) and speech. */
object SwitchExecutor {
    private const val TAG = "SwitchExecutor"

    /**
     * @param inputAction -1 toggles, 1 on, 0 off
     * @param result told once: sent when the server answered with status OK, failed otherwise; may be null
     * @param refuseIf asked with the fetched device before anything is sent; true: nothing is sent and [result] is told failed with
     * [refusedMessage]
     */
    @JvmStatic
    fun execute(
        context: Context,
        idx: Int,
        password: String?,
        inputAction: Int,
        value: String?,
        isSceneOrGroup: Boolean,
        result: SwitchResult?,
        refuseIf: ((DevicesInfo) -> Boolean)? = null,
        refusedMessage: String = ""
    ) {
        val domoticz = StaticHelper.getDomoticz(context)
        domoticz.getDevice(object : DevicesReceiver {
            override fun onReceiveDevices(mDevicesInfo: ArrayList<DevicesInfo>?) {}

            override fun onReceiveDevice(mDevicesInfo: DevicesInfo?) {
                if (mDevicesInfo == null) {
                    result?.onFailed("")
                    return
                }
                if (refuseIf?.invoke(mDevicesInfo) == true) {
                    result?.onFailed(refusedMessage)
                    return
                }
                val command = SwitchCommandPlan.plan(
                    mDevicesInfo.switchTypeVal,
                    mDevicesInfo.statusBoolean,
                    isSceneOrGroup,
                    if (isSceneOrGroup) mDevicesInfo.type else null,
                    mDevicesInfo.levelNames,
                    inputAction,
                    value
                )
                domoticz.setAction(idx, command.jsonUrl, command.jsonAction, command.jsonValue, password, object : setCommandReceiver {
                    override fun onReceiveResult(commandResult: String?) {
                        Log.d(TAG, commandResult.orEmpty())
                        if (result == null) return
                        if (SwitchResponse.isOk(commandResult)) result.onSent()
                        else result.onFailed(SwitchResponse.reason(commandResult))
                    }

                    override fun onError(error: Exception?) {
                        result?.onFailed("") // not a server answer: the sheet shows its own text
                    }
                })
            }

            override fun onError(error: Exception?) {
                result?.onFailed("") // not a server answer: the sheet shows its own text
            }
        }, idx, isSceneOrGroup)
    }
}
