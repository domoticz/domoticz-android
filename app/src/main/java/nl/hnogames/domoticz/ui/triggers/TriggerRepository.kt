package nl.hnogames.domoticz.ui.triggers

import android.content.Context
import com.google.gson.JsonObject
import nl.hnogames.domoticz.containers.LocationInfo
import nl.hnogames.domoticz.helpers.StaticHelper
import nl.hnogames.domoticz.speech.SpeechMatcher
import nl.hnogames.domoticz.triggers.ServerScoped
import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.triggers.TriggerRunLog
import nl.hnogames.domoticz.triggers.routine.RoutineStore
import nl.hnogames.domoticz.ui.triggers.routine.RoutineStarters
import nl.hnogames.domoticz.utils.SharedPrefUtil
import nl.hnogames.domoticz.utils.UsefulBits
import nl.hnogames.domoticzapi.Containers.ServerInfo
import java.util.Locale

/**
 * The stored trigger lists as the screens need them, one list per kind. Over [SharedPrefUtil] in the app:
 * saving through it stamps the server and keeps the fields this version does not know.
 */
interface TriggerListPrefs {
    /** The stored entries of [kind]; null when the list was never saved. */
    fun <T : Any> load(kind: TriggerKind): List<T>?

    /** [carried]: raw entries removed meanwhile whose unknown fields must survive (see TriggerJson.serialize). */
    fun <T : Any> save(kind: TriggerKind, list: List<T>, carried: List<JsonObject> = emptyList())

    /** The stored entries as raw JSON, in stored order. */
    fun rawEntries(kind: TriggerKind): List<JsonObject>
}

/** [TriggerListPrefs] over [SharedPrefUtil]. Every write goes through its save methods. */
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

    @Suppress("UNCHECKED_CAST")
    override fun <T : Any> save(kind: TriggerKind, list: List<T>, carried: List<JsonObject>) {
        util.saveTriggerList(kind, list as List<ServerScoped>, carried)
    }

    override fun rawEntries(kind: TriggerKind): List<JsonObject> = util.getTriggerRawEntries(kind)
}

/**
 * Reads the trigger lists and appends to them. A save loads the list fresh and goes through [TriggerListPrefs], so fields
 * this version does not know survive. [effects] run around each save.
 * [servers] and [active] come from the app's server util (never construct ServerUtil here: its constructor writes).
 */
class TriggerRepository(
    private val prefs: TriggerListPrefs,
    private val effects: TriggerSideEffects,
    private val servers: () -> List<ServerInfo>?,
    private val active: () -> ServerInfo?,
    private val runLog: TriggerRunLog? = null,
    /**
     * How voice phrases are normalized for keys and duplicate checks. The app passes the matcher's (display locale); the default
     * is the device default locale, which only tests rely on.
     */
    val speechNormalize: (String?) -> String = { SpeechMatcher("", "", Locale.getDefault()).normalize(it) },
    /** Place ids that routines or their claims still use; a new place must not get one, or it would inherit the routine. */
    private val reservedPlaceIds: () -> Collection<String> = { emptyList() },
    /** Phrases that routines or their claims use. */
    private val claimedPhrases: () -> Set<String> = { emptySet() },
    /** Routines own their starters: the lists show as empty and are never written. */
    val listsClosed: Boolean = false,
) {
    /** The id for a new place. */
    fun nextPlaceId(): Int = TriggerAddPlace.nextId(load(TriggerKind.GEOFENCE).mapNotNull { (it as? LocationInfo)?.id }, reservedPlaceIds())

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
     * Appends [dto] (an entry of the class of [kind]) and saves. The last run stored under its id is dropped first: it
     * belongs to an earlier, deleted entry. Returns that id.
     */
    fun add(kind: TriggerKind, dto: Any): String? {
        if (listsClosed) return null
        val id = access(kind).runId(dto)
        runLog?.forget(kind, id)
        save(kind, load(kind) + dto)
        return id
    }

    /**
     * After the master switch of [kind] was stored. No permission checks are done here: callers must run
     * [nl.hnogames.domoticz.triggers.TriggerSwitchRules.verdict] first.
     */
    fun masterChanged(kind: TriggerKind, on: Boolean) = effects.masterChanged(kind, on)

    private fun load(kind: TriggerKind): List<Any> = if (listsClosed) emptyList() else prefs.load<Any>(kind).orEmpty()

    private fun save(kind: TriggerKind, list: List<Any>) {
        effects.beforeSave(kind)
        prefs.save(kind, list)
        effects.afterSave(kind)
    }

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
                TriggerRunLog.of(app),
                // the same locale the matcher and the capture sheet use, so the hub and the runtime agree on what a phrase is
                SpeechMatcher("", "", UsefulBits.getDisplayLocale(app))::normalize,
                { RoutineStore.of(app).usedSources(TriggerKind.GEOFENCE) },
                { RoutineStore.of(app).usedSources(TriggerKind.SPEECH) },
                RoutineStarters.OWN_STARTERS,
            )
        }
    }
}
