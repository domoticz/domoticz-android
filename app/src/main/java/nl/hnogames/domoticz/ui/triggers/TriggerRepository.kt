package nl.hnogames.domoticz.ui.triggers

import android.content.Context
import nl.hnogames.domoticz.helpers.StaticHelper
import nl.hnogames.domoticz.speech.SpeechMatcher
import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.utils.UsefulBits
import nl.hnogames.domoticzapi.Containers.ServerInfo
import java.util.Locale

/**
 * The servers and master switches the screens need. [effects] run when a master switch changes.
 * [servers] and [active] come from the app's server util (never construct ServerUtil here: its constructor writes).
 */
class TriggerRepository(
    private val effects: TriggerSideEffects,
    private val servers: () -> List<ServerInfo>?,
    private val active: () -> ServerInfo?,
    /**
     * How voice phrases are normalized. The app passes the matcher's (display locale); the default
     * is the device default locale, which only tests rely on.
     */
    val speechNormalize: (String?) -> String = { SpeechMatcher("", "", Locale.getDefault()).normalize(it) },
) {
    /** All configured servers; the hub lists the triggers of all of them. */
    fun serverList(): List<ServerInfo> = servers().orEmpty()

    fun activeServer(): ServerInfo? = active()

    /**
     * After the master switch of [kind] was stored. No permission checks are done here: callers must run
     * [nl.hnogames.domoticz.triggers.TriggerSwitchRules.verdict] first.
     */
    fun masterChanged(kind: TriggerKind, on: Boolean) = effects.masterChanged(kind, on)

    companion object {
        /** The app's repository. Reads servers from the shared server util (no new ServerUtil). */
        @JvmStatic
        fun create(context: Context): TriggerRepository {
            val app = context.applicationContext
            return TriggerRepository(
                AndroidTriggerSideEffects(app),
                { StaticHelper.getServerUtil(app).serverList },
                { StaticHelper.getServerUtil(app).activeServer },
                // the same locale the matcher and the capture sheet use, so the hub and the runtime agree on what a phrase is
                SpeechMatcher("", "", UsefulBits.getDisplayLocale(app))::normalize,
            )
        }
    }
}
