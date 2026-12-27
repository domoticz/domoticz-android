package nl.hnogames.domoticz.sensors

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.telephony.TelephonyManager
import android.util.Log
import nl.hnogames.domoticz.billing.EntitlementRepository

/**
 * The calls of the phone changed. Only that is taken from the broadcast: its extras, which can name the caller, are
 * never read. The run asks Android for the state itself, so a very short ring can be over by then.
 */
class CallStateReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != TelephonyManager.ACTION_PHONE_STATE_CHANGED) return
        try {
            // at once, without the wait which batches other changes
            if (!isWanted(context)) return
            // Android may stop a process which this started before the run is queued
            val pending = goAsync()
            SensorScheduler.runNow(context) { pending.finish() }
        } catch (e: Exception) {
            Log.e(TAG, "Start failed: ${e.javaClass.simpleName}")
        }
    }

    companion object {
        private const val TAG = "CallStateReceiver"

        private fun isWanted(context: Context): Boolean =
            SensorEvent.sends(SensorStore.of(context).state(), PhoneSensor.CALL_STATE, EntitlementRepository.isPaused())

        /** What to set the receiver to, or null when [current] is right already. */
        fun change(wanted: Boolean, current: Int): Int? {
            // the default is the manifest, which has it off
            val target = if (wanted) {
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            } else {
                PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
            }
            return target.takeIf { it != current }
        }

        /** Has the receiver on only while the sensor is sent. Android keeps this over a restart of the phone. */
        @JvmStatic
        fun sync(context: Context) {
            try {
                val manager = context.packageManager
                val receiver = ComponentName(context, CallStateReceiver::class.java)
                change(isWanted(context), manager.getComponentEnabledSetting(receiver))?.let {
                    manager.setComponentEnabledSetting(receiver, it, PackageManager.DONT_KILL_APP)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Switching failed: ${e.javaClass.simpleName}")
            }
        }
    }
}
