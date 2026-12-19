package nl.hnogames.domoticz.triggers

import android.content.Context
import android.nfc.NfcAdapter
import android.os.RemoteException
import androidx.work.OneTimeWorkRequest
import androidx.work.WorkManager
import nl.hnogames.domoticz.app.AppController
import nl.hnogames.domoticz.permissions.Feature
import nl.hnogames.domoticz.service.WifiReceiver
import nl.hnogames.domoticz.service.WifiReceiverManager

/**
 * The pure rules for turning a trigger kind on, shared by the settings screen and the Quick Settings tiles.
 * Kept free of Android classes so it runs in plain JVM tests.
 */
object TriggerSwitchRules {
    /** Pref keys of the master switches (SwitchPreference keys). They must never change. */
    const val KEY_NFC = "enableNFC"
    const val KEY_QR = "enableQRCode"
    const val KEY_WIFI = "enableWifi"
    const val KEY_BLUETOOTH = "enableBluetooth"
    const val KEY_BEACON = "enableBeacon"
    const val KEY_SPEECH = "enableSpeech"

    enum class Verdict {
        /** The change may go through. */
        ALLOW,

        /** The kind is premium and the user is not. */
        PREMIUM_REQUIRED,

        /** Turning on needs a permission that is not usable yet: ask for it, and switch on once granted. */
        NEEDS_PERMISSION,

        /** The device has no NFC hardware. */
        NFC_UNSUPPORTED,
    }

    /** The permission feature a kind needs; NFC needs none. */
    @JvmStatic
    fun featureOf(kind: TriggerKind): Feature? = when (kind) {
        TriggerKind.NFC -> null
        TriggerKind.QR -> Feature.QR_SCAN
        TriggerKind.WIFI -> Feature.WIFI_TRIGGER
        TriggerKind.BLUETOOTH -> Feature.BLUETOOTH_TRIGGER
        TriggerKind.BEACON -> Feature.BEACON
        TriggerKind.GEOFENCE -> Feature.GEOFENCE
        TriggerKind.SPEECH -> Feature.SPEECH
    }

    /** The pref key a permission result switches on; null for features without a trigger switch. */
    @JvmStatic
    fun prefKeyOf(feature: Feature): String? = when (feature) {
        Feature.WIFI_TRIGGER -> KEY_WIFI
        Feature.BLUETOOTH_TRIGGER -> KEY_BLUETOOTH
        Feature.BEACON -> KEY_BEACON
        Feature.QR_SCAN -> KEY_QR
        Feature.SPEECH -> KEY_SPEECH
        else -> null
    }

    /**
     * What happens when the user flips the switch of [kind] (the order of the old settings screen: premium first).
     * NFC checks the hardware on every change; every other kind asks for its permission only when [turningOn].
     */
    @JvmStatic
    fun verdict(kind: TriggerKind, premium: Boolean, turningOn: Boolean, permissionUsable: Boolean, nfcSupported: Boolean): Verdict = when {
        !premium -> Verdict.PREMIUM_REQUIRED
        kind == TriggerKind.NFC -> if (nfcSupported) Verdict.ALLOW else Verdict.NFC_UNSUPPORTED
        turningOn && !permissionUsable -> Verdict.NEEDS_PERMISSION
        else -> Verdict.ALLOW
    }
}

/**
 * What switching a trigger kind on or off does besides storing the pref. The settings screen and the tiles call this
 * instead of each keeping its own copy.
 */
object TriggerFeatureSwitch {
    @JvmStatic
    fun isNfcSupported(context: Context): Boolean = NfcAdapter.getDefaultAdapter(context) != null

    /** Wi-Fi trigger: stop the workers, and start the manager again when [enabled]. */
    @JvmStatic
    fun applyWifi(context: Context, enabled: Boolean) {
        val work = WorkManager.getInstance(context)
        work.cancelAllWorkByTag(WifiReceiver.workTag)
        work.cancelAllWorkByTag(WifiReceiverManager.workTag)
        if (enabled) {
            work.enqueue(OneTimeWorkRequest.Builder(WifiReceiverManager::class.java).addTag(WifiReceiverManager.workTag).build())
        }
    }

    /** Beacon scanning: stop when off, start when [enabled]. */
    @JvmStatic
    fun applyBeacon(enabled: Boolean) {
        if (!enabled) {
            AppController.getInstance().StopBeaconScanning()
            return
        }
        try {
            AppController.getInstance().StartBeaconScanning()
        } catch (e: RemoteException) {
            e.printStackTrace()
        }
    }

    /** The permission flow finished with a grant: start what the switch of [feature] runs. */
    @JvmStatic
    fun onPermissionGranted(context: Context, feature: Feature) {
        when (feature) {
            Feature.WIFI_TRIGGER -> applyWifi(context, true)
            Feature.BEACON -> applyBeacon(true)
            else -> Unit
        }
    }
}
