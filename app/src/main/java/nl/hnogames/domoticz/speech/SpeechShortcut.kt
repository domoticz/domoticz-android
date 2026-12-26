package nl.hnogames.domoticz.speech

import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import nl.hnogames.domoticz.routines.engine.TodaysStarts
import nl.hnogames.domoticz.BuildConfig
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.billing.EntitlementRepository
import nl.hnogames.domoticz.speech.SpeechLaunch.ShortcutChange
import nl.hnogames.domoticz.utils.SharedPrefUtil

/** The dynamic "Voice command" launcher shortcut, published only while voice commands are usable. */
object SpeechShortcut {
    private const val TAG = "SpeechShortcut"

    /** Goes to the private alias, so only this app can send it. */
    @JvmStatic
    fun listenIntent(ctx: Context): Intent =
        Intent(SpeechLaunch.ACTION_LISTEN).setClassName(ctx.packageName, SpeechLaunch.ALIAS_CLASS)

    /**
     * @param premiumFinal true when the entitlement answer is final (from RevenueCat): then "not premium" may remove.
     * Otherwise an unknown answer leaves the shortcut as it is.
     */
    @JvmStatic
    fun sync(ctx: Context, premiumFinal: Boolean) {
        try {
            val prefs = SharedPrefUtil(ctx)
            val premium: Boolean? = when {
                !BuildConfig.NEW_VERSION || EntitlementRepository.isPremium() -> true
                premiumFinal || EntitlementRepository.isPaused() -> false
                else -> null
            }
            val present = ShortcutManagerCompat.getDynamicShortcuts(ctx).any { it.id == SpeechLaunch.SHORTCUT_ID }
            val change = SpeechLaunch.shortcutChange(
                premium, prefs.isSpeechEnabled, TodaysStarts.index(ctx).readyCount(), prefs.isSpeechTemplatesEnabled, present,
            )
            when (change) {
                ShortcutChange.PUBLISH -> ShortcutManagerCompat.pushDynamicShortcut(
                    ctx,
                    ShortcutInfoCompat.Builder(ctx, SpeechLaunch.SHORTCUT_ID)
                        .setShortLabel(ctx.getString(R.string.speech_listen_short))
                        .setLongLabel(ctx.getString(R.string.speech_listen_long))
                        .setIcon(IconCompat.createWithResource(ctx, R.drawable.shortcut_mic_24px))
                        .setRank(0)
                        .setIntent(listenIntent(ctx))
                        .build(),
                )
                ShortcutChange.REMOVE -> ShortcutManagerCompat.removeDynamicShortcuts(ctx, listOf(SpeechLaunch.SHORTCUT_ID))
                ShortcutChange.NONE -> Unit
            }
        } catch (e: Exception) {
            // e.g. direct boot, storage not yet unlocked
            Log.w(TAG, "Shortcut sync failed: ${e.message}")
        }
    }
}
