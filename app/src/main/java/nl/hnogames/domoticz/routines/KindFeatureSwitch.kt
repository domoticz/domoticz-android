package nl.hnogames.domoticz.routines

import android.content.Context
import android.nfc.NfcAdapter
import android.os.RemoteException
import nl.hnogames.domoticz.app.AppController
import nl.hnogames.domoticz.billing.EntitlementRules
import nl.hnogames.domoticz.permissions.Feature
import nl.hnogames.domoticz.service.WifiReceiverManager
import nl.hnogames.domoticz.routines.engine.RoutineSideEffects

/**
 * The pure rules for turning a starter kind on, shared by the settings screen and the Quick Settings tiles.
 * Kept free of Android classes so it runs in plain JVM tests.
 */
object KindSwitchRules {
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

        /** The kind is premium, the user is not and wants it on. */
        PREMIUM_REQUIRED,

        /** Turning on needs a permission that is not usable yet: ask for it, and switch on once granted. */
        NEEDS_PERMISSION,

        /** The device has no NFC hardware. */
        NFC_UNSUPPORTED,
    }

    /** The permission feature a kind needs; NFC needs none. */
    @JvmStatic
    fun featureOf(kind: StarterKind): Feature? = when (kind) {
        StarterKind.NFC -> null
        StarterKind.QR -> Feature.QR_SCAN
        StarterKind.WIFI -> Feature.WIFI_TRIGGER
        StarterKind.BLUETOOTH -> Feature.BLUETOOTH_TRIGGER
        StarterKind.BEACON -> Feature.BEACON
        StarterKind.GEOFENCE -> Feature.GEOFENCE
        StarterKind.SPEECH -> Feature.SPEECH
    }

    /** The pref key a permission result switches on; null for features without a starter switch. */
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
     * Turning off is always allowed; premium, hardware and permission matter only when [turningOn].
     */
    @JvmStatic
    fun verdict(kind: StarterKind, premium: Boolean, turningOn: Boolean, permissionUsable: Boolean, nfcSupported: Boolean): Verdict = when {
        !EntitlementRules.mayChange(premium, turningOn) -> Verdict.PREMIUM_REQUIRED
        !turningOn -> Verdict.ALLOW
        kind == StarterKind.NFC -> if (nfcSupported) Verdict.ALLOW else Verdict.NFC_UNSUPPORTED
        !permissionUsable -> Verdict.NEEDS_PERMISSION
        else -> Verdict.ALLOW
    }
}

/**
 * What switching a starter kind on or off does besides storing the pref. The settings screen and the tiles call this
 * instead of each keeping its own copy.
 */
object KindFeatureSwitch {
    @JvmStatic
    fun isNfcSupported(context: Context): Boolean = NfcAdapter.getDefaultAdapter(context) != null

    /** Wi-Fi starter: stop the workers, and start the manager again when [enabled]. */
    @JvmStatic
    fun applyWifi(context: Context, enabled: Boolean) {
        // before the first check: being on a network already is not joining it
        if (enabled) RoutineSideEffects.switchedOn(context, StarterKind.WIFI)
        if (enabled) WifiReceiverManager.schedule(context) else WifiReceiverManager.cancel(context)
    }

    /** Beacon scanning: stop when off, start when [enabled]. */
    @JvmStatic
    fun applyBeacon(enabled: Boolean) {
        if (!enabled) {
            AppController.getInstance().StopBeaconScanning()
            return
        }
        RoutineSideEffects.switchedOn(AppController.getInstance(), StarterKind.BEACON)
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
