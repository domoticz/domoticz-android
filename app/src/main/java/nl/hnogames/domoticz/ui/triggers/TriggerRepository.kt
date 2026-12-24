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

/** An entry taken out of its list, with what [TriggerRepository.restore] needs to put it back. */
class TriggerRemoved internal constructor(
    val kind: TriggerKind, internal val dto: Any, val index: Int, internal val raw: JsonObject?, internal val copies: Int = 1,
) {
    /** The entry as it was put back when it had to get another id (see [TriggerRepository.restore]), so a second undo finds it. */
    internal var restoredAs: Any? = null
}

/**
 * Reads and changes the trigger lists. Every change loads the list fresh, finds the entry by [TriggerKey], changes it
 * and saves through [TriggerListPrefs], so a screen that holds an old copy never overwrites newer data and fields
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

    /** Writes the fields of [draft] into the stored entry with [key]. False when that entry is gone. */
    fun update(kind: TriggerKind, key: TriggerKey, draft: TriggerDraft): Boolean {
        val acc = access(kind)
        val list = load(kind).toMutableList()
        val i = acc.indexOf(list, key)
        if (i < 0) return false
        list[i] = acc.apply(list[i], draft)
        save(kind, list)
        return true
    }

    /**
     * Appends [dto] (an entry of the class of [kind]) and saves. The last run stored under its id is dropped first: it
     * belongs to an earlier, deleted entry. (Not done in [remove], so undo keeps the history.) Returns that id.
     */
    fun add(kind: TriggerKind, dto: Any): String? {
        if (listsClosed) return null
        val id = access(kind).runId(dto)
        runLog?.forget(kind, id)
        save(kind, load(kind) + dto)
        return id
    }

    /** Takes the entry out and saves. Null when it is already gone. */
    fun remove(kind: TriggerKind, key: TriggerKey): TriggerRemoved? {
        val acc = access(kind)
        val list = load(kind)
        val r = TriggerListEdit.remove(list, key, acc)
        val dto = r.dto ?: return null
        val raw = prefs.rawEntries(kind).getOrNull(r.index)
        save(kind, r.list)
        return TriggerRemoved(kind, dto, r.index, raw, r.copies)
    }

    /** Puts a removed entry back where it was, with the fields this version does not know. Doing it twice changes nothing. */
    fun restore(removed: TriggerRemoved) {
        if (listsClosed) return
        val list = load(removed.kind)
        val dto = removed.restoredAs ?: removed.dto
        val back = TriggerListEdit.restore(list, dto, removed.index, removed.copies)
        if (back === list) return
        val taken = removed.kind == TriggerKind.GEOFENCE && dto is LocationInfo && list.any { it is LocationInfo && it.id == dto.id }
        if (!taken) {
            save(removed.kind, back, listOfNotNull(removed.raw))
            return
        }
        // A new place took the id after the removal (ids are the highest + 1): two places with one id would share a geofence.
        // The restored one gets a fresh id, also in its raw JSON (carried fields are matched by id). Its run history stays with the old id.
        val old = dto as LocationInfo
        val fresh = TriggerAddPlace.nextId(list.mapNotNull { (it as? LocationInfo)?.id }, reservedPlaceIds())
        val moved = LocationInfo(fresh, old.name, old.location, old.radius).also {
            it.switchIdx = old.switchIdx; it.switchPassword = old.switchPassword; it.enabled = old.enabled; it.address = old.address
            it.switchName = old.switchName; it.value = old.value; it.isSceneOrGroup = old.isSceneOrGroup
            it.serverId = old.serverId; it.serverName = old.serverName
        }
        val raw = removed.raw?.deepCopy()?.also { it.addProperty(removed.kind.idField, fresh) }
        runLog?.forget(removed.kind, access(removed.kind).runId(moved))
        save(removed.kind, TriggerListEdit.restore(list, moved, removed.index), listOfNotNull(raw))
        removed.restoredAs = moved
    }

    /**
     * After the master switch of [kind] was stored. No permission checks are done here: callers must run
     * [nl.hnogames.domoticz.triggers.TriggerSwitchRules.verdict] first.
     */
    fun masterChanged(kind: TriggerKind, on: Boolean) = effects.masterChanged(kind, on)

    // empty when closed, so update and remove find no entry to write
    private fun load(kind: TriggerKind): List<Any> = if (listsClosed) emptyList() else prefs.load<Any>(kind).orEmpty()

    private fun save(kind: TriggerKind, list: List<Any>, carried: List<JsonObject> = emptyList()) {
        effects.beforeSave(kind)
        prefs.save(kind, list, carried)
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
