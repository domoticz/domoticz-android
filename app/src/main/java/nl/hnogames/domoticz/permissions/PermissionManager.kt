package nl.hnogames.domoticz.permissions

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.result.ActivityResultCaller
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentActivity
import androidx.fragment.app.FragmentManager
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.savedstate.SavedStateRegistry

/**
 * Drives the permission flow of one screen: rationale sheet, system dialog, optional background step
 * (disclosure first), Settings round trip. Create it in `onCreate` of the activity or fragment (before STARTED)
 * and call [request]. The result of every flow is reported to the [Listener] given at creation, which is set up
 * again on every `onCreate`, so the flow survives rotation and process death.
 *
 * Java: `PermissionManager.forActivity(this, (feature, granted) -> { ... })`.
 */
class PermissionManager private constructor(
    private val host: Host,
    private val listener: Listener
) {
    fun interface Listener {
        /** @param granted the feature may be used now (required permissions granted). */
        fun onResult(feature: Feature, granted: Boolean)
    }

    private interface Host {
        val context: Context
        val owner: LifecycleOwner
        val caller: ActivityResultCaller
        val fragmentManager: FragmentManager
        val activity: FragmentActivity?
        val registry: SavedStateRegistry
        val stateKey: String
    }

    private enum class Phase { IDLE, SHEET_FG, WAIT_FG, SHEET_BG, WAIT_BG }

    private var feature: Feature? = null
    private var includeBackground = true
    private var phase = Phase.IDLE

    private val permissionLauncher = host.caller.registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { onSystemResult() }

    private val settingsLauncher = host.caller.registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { onSystemResult() }

    init {
        host.registry.consumeRestoredStateForKey(host.stateKey)?.let { state ->
            feature = state.getString(KEY_FEATURE)?.let { runCatching { Feature.valueOf(it) }.getOrNull() }
            includeBackground = state.getBoolean(KEY_BACKGROUND, true)
            phase = state.getString(KEY_PHASE)?.let { runCatching { Phase.valueOf(it) }.getOrNull() } ?: Phase.IDLE
        }
        host.registry.registerSavedStateProvider(host.stateKey) {
            Bundle().apply {
                putString(KEY_FEATURE, feature?.name)
                putBoolean(KEY_BACKGROUND, includeBackground)
                putString(KEY_PHASE, phase.name)
            }
        }
        host.fragmentManager.setFragmentResultListener(BasePermissionSheet.RESULT_KEY, host.owner) { _, result ->
            onSheetResult(result.getString(BasePermissionSheet.ARG_MODE), result.getBoolean(BasePermissionSheet.RESULT_CONFIRMED))
        }
        host.owner.lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onDestroy(owner: LifecycleOwner) {
                host.registry.unregisterSavedStateProvider(host.stateKey)
            }
        })
    }

    /**
     * Start (or continue) the flow for [feature]. When it is already usable the listener is called right away.
     * @param includeBackground also run the background location step if the feature has one
     * @param explained the screen has just said why, so the first sheet which only explains is left out. The sheets
     * about approximate location and the settings, and the background location disclosure, still show.
     */
    @JvmOverloads
    fun request(feature: Feature, includeBackground: Boolean = true, explained: Boolean = false) {
        this.feature = feature
        this.includeBackground = includeBackground
        advance(afterSystem = false, explained = explained)
    }

    /** True when no sheet or system dialog of this manager is outstanding. */
    fun isIdle(): Boolean = phase == Phase.IDLE

    // ---- state machine -------------------------------------------------------------------------------------

    private fun missingForeground(spec: PermissionSpec) =
        spec.requiredForeground.filter { !PermissionGate.isGranted(host.context, it) }

    private fun backgroundNeeded(spec: PermissionSpec) =
        includeBackground && spec.background != null && !PermissionGate.isGranted(host.context, spec.background)

    private fun advance(afterSystem: Boolean, explained: Boolean = false) {
        val f = feature ?: return finish(null, false)
        val spec = PermissionGate.spec(f)
        val missing = missingForeground(spec)
        if (missing.isNotEmpty()) {
            if (afterSystem) return finish(f, false)
            phase = Phase.SHEET_FG
            val permanent = missing.any { PermissionGate.permanentlyDenied(host.context, host.activity, it) }
            val approximate = spec.requiresPrecise && PermissionRegistry.FINE in missing &&
                    PermissionGate.isGranted(host.context, PermissionRegistry.COARSE)
            val mode = rationaleMode(permanent, approximate, explained)
            if (mode == null) askForeground(spec)
            else showSheet(PermissionRationaleSheet.newInstance(f, mode))
            return
        }
        if (backgroundNeeded(spec)) {
            if (afterSystem && phase == Phase.WAIT_BG) return finish(f, !spec.backgroundRequired)
            phase = Phase.SHEET_BG
            showSheet(BackgroundLocationDisclosureSheet.newInstance(f))
            return
        }
        finish(f, true)
    }

    private fun onSheetResult(mode: String?, confirmed: Boolean) {
        val f = feature ?: return
        val spec = PermissionGate.spec(f)
        when (phase) {
            Phase.SHEET_FG -> {
                if (!confirmed) return finish(f, false)
                if (mode == PermissionRationaleSheet.MODE_SETTINGS) {
                    phase = Phase.WAIT_FG
                    openSettings()
                } else {
                    askForeground(spec)
                }
            }
            Phase.SHEET_BG -> {
                if (!confirmed) return finish(f, !spec.backgroundRequired)
                phase = Phase.WAIT_BG
                val bg = spec.background ?: return finish(f, !spec.backgroundRequired)
                if (Build.VERSION.SDK_INT == Build.VERSION_CODES.Q) {
                    PermissionGate.markAsked(host.context, listOf(bg))
                    permissionLauncher.launch(arrayOf(bg))
                } else {
                    openSettings()
                }
            }
            else -> Unit
        }
    }

    private fun askForeground(spec: PermissionSpec) {
        val toAsk = (spec.foreground + spec.extras).filter { !PermissionGate.isGranted(host.context, it) }
        PermissionGate.markAsked(host.context, toAsk)
        phase = Phase.WAIT_FG
        permissionLauncher.launch(toAsk.toTypedArray())
    }

    private fun onSystemResult() {
        if (phase == Phase.WAIT_FG || phase == Phase.WAIT_BG) advance(afterSystem = true)
    }

    private fun openSettings() {
        settingsLauncher.launch(appSettingsIntent(host.context))
    }

    private fun showSheet(sheet: BasePermissionSheet) {
        val fm = host.fragmentManager
        if (fm.findFragmentByTag(BasePermissionSheet.TAG) != null) return
        fm.beginTransaction().add(sheet, BasePermissionSheet.TAG).commitAllowingStateLoss()
    }

    private fun finish(f: Feature?, granted: Boolean) {
        phase = Phase.IDLE
        feature = null
        if (f != null) listener.onResult(f, granted)
    }

    // ---- hosts ---------------------------------------------------------------------------------------------

    companion object {
        private const val KEY_FEATURE = "feature"
        private const val KEY_BACKGROUND = "background"
        private const val KEY_PHASE = "phase"

        /** The sheet to show before asking, or null when the system dialog can come right away. */
        internal fun rationaleMode(permanent: Boolean, approximate: Boolean, explained: Boolean): String? = when {
            permanent -> PermissionRationaleSheet.MODE_SETTINGS
            approximate -> PermissionRationaleSheet.MODE_PRECISE
            explained -> null
            else -> PermissionRationaleSheet.MODE_REQUEST
        }

        /** A key not used by another manager on the same registry; stable across recreation (same order). */
        private fun uniqueKey(registry: SavedStateRegistry): String {
            var i = 0
            while (registry.getSavedStateProvider("permission_manager_$i") != null) i++
            return "permission_manager_$i"
        }

        @JvmStatic
        fun forActivity(activity: FragmentActivity, listener: Listener): PermissionManager =
            PermissionManager(object : Host {
                override val context: Context get() = activity
                override val owner: LifecycleOwner get() = activity
                override val caller: ActivityResultCaller get() = activity
                override val fragmentManager: FragmentManager get() = activity.supportFragmentManager
                override val activity: FragmentActivity get() = activity
                override val registry: SavedStateRegistry = activity.savedStateRegistry
                override val stateKey: String = uniqueKey(registry)
            }, listener)

        @JvmStatic
        fun forFragment(fragment: Fragment, listener: Listener): PermissionManager =
            PermissionManager(object : Host {
                override val context: Context get() = fragment.requireContext()
                override val owner: LifecycleOwner get() = fragment
                override val caller: ActivityResultCaller get() = fragment
                override val fragmentManager: FragmentManager get() = fragment.childFragmentManager
                override val activity: FragmentActivity? get() = fragment.activity
                override val registry: SavedStateRegistry = fragment.savedStateRegistry
                override val stateKey: String = uniqueKey(registry)
            }, listener)

        @JvmStatic
        fun appSettingsIntent(context: Context): Intent =
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK.takeIf { context !is android.app.Activity } ?: 0)

        @JvmStatic
        fun openAppSettings(context: Context) = context.startActivity(appSettingsIntent(context))
    }
}
