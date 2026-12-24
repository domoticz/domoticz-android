package nl.hnogames.domoticz.ui.triggers

import android.content.Context
import nl.hnogames.domoticz.helpers.StaticHelper
import nl.hnogames.domoticz.speech.SpeechMatcher
import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.triggers.routine.RoutineStore
import nl.hnogames.domoticz.ui.triggers.routine.RoutineStarters
import nl.hnogames.domoticz.utils.SharedPrefUtil
import nl.hnogames.domoticz.utils.UsefulBits
import nl.hnogames.domoticzapi.Containers.ServerInfo
import java.util.Locale

/**
 * The stored trigger lists as the screens need them, one list per kind. Over [SharedPrefUtil] in the app.
 */
interface TriggerListPrefs {
    /** The stored entries of [kind]; null when the list was never saved. */
    fun <T : Any> load(kind: TriggerKind): List<T>?
}

/** [TriggerListPrefs] over [SharedPrefUtil]. */
class SharedPrefTriggerListPrefs(private val util: SharedPrefUtil) : TriggerListPrefs {
    @Suppress("UNCHECKED_CAST")
    override fun <T : Any> load(kind: TriggerKind): List<T>? = when (kind) {
        TriggerKind.NFC -> util.getNFCList()
        TriggerKind.QR -> util.getQRCodeList()
        TriggerKind.WIFI -> util.getWifiList()
        TriggerKind.BLUETOOTH -> util.getBluetoothList()
        TriggerKind.BEACON -> util.getBeaconList()
        TriggerKind.GEOFENCE -> util.getLocations()
        TriggerKind.SPEECH -> util.getSpeechList()
    } as List<T>?
}

/**
 * Reads the trigger lists. [effects] run when a master switch changes.
 * [servers] and [active] come from the app's server util (never construct ServerUtil here: its constructor writes).
 */
class TriggerRepository(
    private val prefs: TriggerListPrefs,
    private val effects: TriggerSideEffects,
    private val servers: () -> List<ServerInfo>?,
    private val active: () -> ServerInfo?,
    /**
     * How voice phrases are normalized for keys. The app passes the matcher's (display locale); the default
     * is the device default locale, which only tests rely on.
     */
    val speechNormalize: (String?) -> String = { SpeechMatcher("", "", Locale.getDefault()).normalize(it) },
    /** Phrases that routines or their claims use. */
    private val claimedPhrases: () -> Set<String> = { emptySet() },
    /** Routines own their starters: the lists show as empty. */
    val listsClosed: Boolean = false,
) {
    /** All configured servers; the hub lists the triggers of all of them. */
    fun serverList(): List<ServerInfo> = servers().orEmpty()

    fun activeServer(): ServerInfo? = active()

    fun rows(kind: TriggerKind): List<TriggerRow> = rows(kind, load(kind))

    /** As [rows], for entries that are not those of the stored list alone. */
    fun rows(kind: TriggerKind, list: List<Any>): List<TriggerRow> {
        val all = servers()
        val act = active()
        return access(kind).drafts(list).map { TriggerRow.of(it, all, act) }
    }

    fun draft(kind: TriggerKind, key: TriggerKey): TriggerDraft? {
        val list = load(kind)
        val i = access(kind).indexOf(list, key)
        return if (i < 0) null else access(kind).toDraft(list[i], key.occurrence)
    }

    /** The stored entry with [key], to read only; null when it is gone. */
    fun entry(kind: TriggerKind, key: TriggerKey): Any? {
        val acc = access(kind)
        val list = load(kind)
        val i = acc.indexOf(list, key)
        return if (i < 0) null else list[i]
    }

    /**
     * After the master switch of [kind] was stored. No permission checks are done here: callers must run
     * [nl.hnogames.domoticz.triggers.TriggerSwitchRules.verdict] first.
     */
    fun masterChanged(kind: TriggerKind, on: Boolean) = effects.masterChanged(kind, on)

    private fun load(kind: TriggerKind): List<Any> = if (listsClosed) emptyList() else prefs.load<Any>(kind).orEmpty()

    @Suppress("UNCHECKED_CAST")
    private fun access(kind: TriggerKind): TriggerAccess<Any> = (when (kind) {
        TriggerKind.NFC -> TriggerAccess.nfc
        TriggerKind.QR -> TriggerAccess.qr
        TriggerKind.WIFI -> TriggerAccess.wifi
        TriggerKind.BLUETOOTH -> TriggerAccess.bluetooth
        TriggerKind.BEACON -> TriggerAccess.beacon
        TriggerKind.GEOFENCE -> TriggerAccess.geofence
        TriggerKind.SPEECH -> speechAccess
    }) as TriggerAccess<Any>

    private val speechAccess by lazy { TriggerAccess.speech(speechNormalize, claimedPhrases) }

    companion object {
        /** The app's repository. Reads servers from the shared server util (no new ServerUtil). */
        @JvmStatic
        fun create(context: Context): TriggerRepository {
            val app = context.applicationContext
            return TriggerRepository(
                SharedPrefTriggerListPrefs(SharedPrefUtil(app)),
                AndroidTriggerSideEffects(app),
                { StaticHelper.getServerUtil(app).serverList },
                { StaticHelper.getServerUtil(app).activeServer },
                // the same locale the matcher and the capture sheet use, so the hub and the runtime agree on what a phrase is
                SpeechMatcher("", "", UsefulBits.getDisplayLocale(app))::normalize,
                { RoutineStore.of(app).usedSources(TriggerKind.SPEECH) },
                RoutineStarters.OWN_STARTERS,
            )
        }
    }
}
