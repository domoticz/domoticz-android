package nl.hnogames.domoticz.ui.routines

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.core.os.bundleOf
import androidx.fragment.app.Fragment
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.billing.EntitlementRepository
import nl.hnogames.domoticz.permissions.BasePermissionSheet
import nl.hnogames.domoticz.permissions.Feature
import nl.hnogames.domoticz.permissions.PermissionGate
import nl.hnogames.domoticz.permissions.PermissionManager
import nl.hnogames.domoticz.routines.KindFeatureSwitch
import nl.hnogames.domoticz.routines.StarterKind
import nl.hnogames.domoticz.routines.KindSwitchRules
import nl.hnogames.domoticz.utils.SharedPrefUtil

/** The master switch of each kind, stored through [SharedPrefUtil] (the same prefs the settings screen shows). */
object KindMasterPrefs {
    /** Whether [kind] runs: switched on, and routines not paused. [isOn] stays what the switches show. */
    @JvmStatic
    fun isActive(context: Context, kind: StarterKind): Boolean = isOn(context, kind) && !EntitlementRepository.isPaused()

    fun isOn(context: Context, kind: StarterKind): Boolean = SharedPrefUtil(context).let {
        when (kind) {
            StarterKind.NFC -> it.isNFCEnabled
            StarterKind.QR -> it.isQRCodeEnabled
            StarterKind.WIFI -> it.isWifiEnabled
            StarterKind.BLUETOOTH -> it.isBluetoothEnabled
            StarterKind.BEACON -> it.isBeaconEnabled
            StarterKind.GEOFENCE -> it.isGeofenceEnabled
            StarterKind.SPEECH -> it.isSpeechEnabled
        }
    }

    fun set(context: Context, kind: StarterKind, on: Boolean) {
        SharedPrefUtil(context).let {
            when (kind) {
                StarterKind.NFC -> it.setNFCEnabled(on)
                StarterKind.QR -> it.setQRCodeEnabled(on)
                StarterKind.WIFI -> it.setWifiEnabled(on)
                StarterKind.BLUETOOTH -> it.setBluetoothEnabled(on)
                StarterKind.BEACON -> it.setBeaconEnabled(on)
                StarterKind.GEOFENCE -> it.setGeofenceEnabled(on)
                StarterKind.SPEECH -> it.setSpeechEnabled(on)
            }
        }
    }
}

/**
 * Turns the master switch of a kind on or off the way the settings screen does ([KindSwitchRules.verdict] first, then
 * the permission flow, then [KindMaster.set]). Create it in `onCreate` of [fragment]
 * (the permission manager needs that). [message] shows text with an optional action; [onChanged] runs after anything
 * that may have changed what the screen shows.
 */
class KindMasterController(
    private val fragment: Fragment,
    private val repo: StarterRepository,
    private val message: (text: String, actionLabel: String?, action: (() -> Unit)?) -> Unit,
    private val onChanged: () -> Unit,
) {
    private val manager = PermissionManager.forFragment(fragment) { feature, granted -> onPermission(feature, granted) }
    private val context: Context get() = fragment.requireContext().applicationContext

    /**
     * The master switch that was flipped on and waits for a permission. The kind name (not secret) is kept in the
     * fragment's saved state, so a grant that arrives after a rotation or process death still turns the switch on; the
     * verdict is evaluated again at that moment ([onPermission]).
     */
    private val pending = PendingMaster()

    private var queue = TurnOnQueue()
    private val handler = Handler(Looper.getMainLooper())

    init {
        fragment.savedStateRegistry.consumeRestoredStateForKey(STATE_KEY)?.let {
            pending.restore(it.getStringArrayList(STATE_PENDING))
            queue = TurnOnQueue(it.getStringArrayList(STATE_QUEUE))
        }
        fragment.savedStateRegistry.registerSavedStateProvider(STATE_KEY) {
            bundleOf(
                STATE_PENDING to ArrayList(pending.names()),
                STATE_QUEUE to ArrayList(queue.names()),
            )
        }
        fragment.lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onResume(owner: LifecycleOwner) = turnOnNext()
        })
    }

    /** Turns [kinds] on as the switches do, the next one only when the permission question before it is answered. */
    fun turnOnInTurn(kinds: List<StarterKind>) {
        queue.add(kinds)
        turnOnNext()
    }

    private fun turnOnNext() {
        handler.post {
            if (!fragment.isResumed) return@post
            // the sheet that was just answered is still on its way out, and no other is shown next to it
            if (manager.isIdle() && fragment.childFragmentManager.findFragmentByTag(BasePermissionSheet.TAG) != null) {
                turnOnNext()
                return@post
            }
            queue.run(manager::isIdle) { if (!isOn(it)) toggle(it, true) }
        }
    }

    fun isOn(kind: StarterKind): Boolean = KindMasterPrefs.isOn(context, kind)

    /** Starts the permission flow of [feature] (a banner or "Fix" button). */
    fun requestPermission(feature: Feature) {
        pending.askedWithoutSwitch()
        manager.request(feature, feature != Feature.BEACON)
    }

    /** True when the switch of [kind] now is [on]; false when it was refused or waits for a permission. */
    fun toggle(kind: StarterKind, on: Boolean): Boolean {
        if (!on) {
            queue.remove(kind)
            pending.switchedOff(kind)
        }
        val feature = KindSwitchRules.featureOf(kind)
        val verdict = KindSwitchRules.verdict(
            kind, EntitlementRepository.isPremium(), on,
            feature == null || PermissionGate.isUsable(context, feature),
            kind != StarterKind.NFC || KindFeatureSwitch.isNfcSupported(context),
        )
        when (verdict) {
            KindSwitchRules.Verdict.PREMIUM_REQUIRED -> {
                val name = StarterTexts.kindName(context, kind)
                message("$name ${context.getString(R.string.premium_feature)}", context.getString(R.string.upgrade)) { openPremium() }
                return false
            }
            KindSwitchRules.Verdict.NFC_UNSUPPORTED -> {
                message(context.getString(R.string.nfc_not_supported), null, null)
                return false
            }
            KindSwitchRules.Verdict.NEEDS_PERMISSION -> {
                if (feature != null) {
                    pending.flipped(kind)
                    manager.request(feature, kind != StarterKind.BEACON)
                }
                return false
            }
            KindSwitchRules.Verdict.ALLOW -> {
                apply(kind, on)
                return true
            }
        }
    }

    /** True when the permission part of a flow for [kind] is not needed or is usable. */
    fun permissionUsable(kind: StarterKind): Boolean {
        val feature = KindSwitchRules.featureOf(kind) ?: return true
        return PermissionGate.isUsable(context, feature)
    }

    private fun apply(kind: StarterKind, on: Boolean) {
        KindMaster.set(context, kind, on)
        onChanged()
    }

    private fun onPermission(feature: Feature, granted: Boolean) {
        turnOnNext()
        val kind = StarterKind.values().firstOrNull { KindSwitchRules.featureOf(it) == feature }
        if (kind != null) {
            val wasPending = pending.answered(kind)
            val verdict = KindSwitchRules.verdict(
                kind, EntitlementRepository.isPremium(), true, granted, kind != StarterKind.NFC || KindFeatureSwitch.isNfcSupported(context),
            )
            when (KindMasterRules.afterPermission(wasPending, granted, isOn(kind), verdict)) {
                KindMasterRules.AfterPermission.APPLY -> {
                    apply(kind, true)
                    return
                }
                KindMasterRules.AfterPermission.PREMIUM_REQUIRED -> {
                    val name = StarterTexts.kindName(context, kind)
                    message("$name ${context.getString(R.string.premium_feature)}", context.getString(R.string.upgrade)) { openPremium() }
                    onChanged()
                    return
                }
                KindMasterRules.AfterPermission.NOTHING -> Unit
            }
        }
        if (!granted && feature != Feature.NOTIFICATIONS) {
            message(context.getString(PermissionGate.spec(feature).ifDenied), null, null)
        }
        onChanged()
    }

    private companion object {
        const val STATE_KEY = "trigger_master"
        const val STATE_PENDING = "pending"
        const val STATE_QUEUE = "queue"
    }

    private fun openPremium() {
        val activity = fragment.activity ?: return
        nl.hnogames.domoticz.utils.UsefulBits.openPremiumAppStore(activity) { onChanged() }
    }
}
