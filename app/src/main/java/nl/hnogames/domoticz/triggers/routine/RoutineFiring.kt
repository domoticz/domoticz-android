package nl.hnogames.domoticz.triggers.routine

import android.content.Context
import com.google.android.gms.location.Geofence
import nl.hnogames.domoticz.triggers.TriggerEvent
import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.triggers.WifiPrimary
import nl.hnogames.domoticzapi.Utils.ServerUtil

/**
 * Pure: which of the two ways an event of the phone is handled, never both. With [pick] and [run] the routines that own
 * their starters ([nl.hnogames.domoticz.ui.triggers.routine.RoutineStarters.OWN_STARTERS]) take the first, the trigger
 * lists the second.
 */
object FiringPath {
    @JvmStatic
    fun <T> pick(ownStarters: Boolean, routines: () -> T, lists: () -> T): T = if (ownStarters) routines() else lists()

    @JvmStatic
    fun run(ownStarters: Boolean, routines: Runnable, lists: Runnable) =
        pick(ownStarters, { routines.run() }, { lists.run() })
}

/** What a scanned code means to routines. */
enum class QrOutcome {
    STARTED,

    /** A routine has the code, but it or its starter is switched off. */
    OFF,
    UNKNOWN,

    /** It may be in a routine that cannot be read. */
    UNREADABLE;

    companion object {
        fun of(started: Boolean, knownButOff: Boolean, unreadable: Boolean): QrOutcome = when {
            started -> STARTED
            knownButOff -> OFF
            unreadable -> UNREADABLE
            else -> UNKNOWN
        }
    }
}

class QrStart internal constructor(val outcome: QrOutcome, val name: String)

/**
 * What a change of network did: [join] and [leave] are the routines asked to run, [off] is still to be sent.
 * [noticeName] is the name to notify with, null for no notice.
 */
class WifiRun internal constructor(
    val off: List<WifiSend>,
    val join: RoutineDispatcher.Dispatched?,
    val leave: RoutineDispatcher.Dispatched?,
    val joined: Boolean,
    val noticeName: String?,
)

/** The firing points of routines that own their starters. No premium check: a run has its own rules. */
object RoutineStarts {
    private fun start(context: Context, observed: Observed, event: TriggerEvent, announced: Boolean) =
        RoutineDispatcher.start(context, observed, event, announced = announced)

    @JvmStatic
    fun tag(context: Context, tagId: String): RoutineDispatcher.Dispatched =
        start(context, Observed.Source(TriggerKind.NFC, tagId), TriggerEvent.FIRE, false)

    /** Whether no routine has the tag that [started] nothing; false when that cannot be told. */
    @JvmStatic
    fun isNewTag(context: Context, started: RoutineDispatcher.Dispatched, tagId: String): Boolean =
        started.routineIds.isEmpty() && !started.unknown &&
            !StarterMatch.holds(RoutineStore.of(context).ready(), TriggerKind.NFC, tagId)

    @JvmStatic
    fun qr(context: Context, code: String?): QrStart {
        val started = start(context, Observed.Source(TriggerKind.QR, code.orEmpty()), TriggerEvent.FIRE, false)
        val knownButOff = StarterMatch.qrKnownButOff(RoutineStore.of(context).ready(), code.orEmpty())
        return QrStart(
            QrOutcome.of(started.routineIds.isNotEmpty(), knownButOff, started.unknown),
            started.names.firstOrNull().orEmpty(),
        )
    }

    @JvmStatic
    fun bluetooth(
        context: Context, address: String?, name: String?, event: TriggerEvent, announced: Boolean,
    ): RoutineDispatcher.Dispatched = start(context, Observed.Bluetooth(address, name), event, announced)

    @JvmStatic
    fun beacon(context: Context, region: String?, event: TriggerEvent, announced: Boolean): RoutineDispatcher.Dispatched =
        start(context, Observed.Beacon(region), event, announced)

    @JvmStatic
    fun place(context: Context, id: Int, event: TriggerEvent, announced: Boolean): RoutineDispatcher.Dispatched =
        start(context, Observed.Source(TriggerKind.GEOFENCE, id.toString()), event, announced)

    /** Whether the state of the place [id] is to be followed; also when that cannot be told, so it stays right. */
    @JvmStatic
    fun watches(context: Context, id: Int): Boolean =
        RoutineRegistrations.places(RoutineStore.of(context).list())?.any { it.id == id } ?: true

    /** Null: leave what is registered. */
    @JvmStatic
    fun beacons(context: Context): List<BeaconRegistration>? = RoutineRegistrations.beacons(RoutineStore.of(context).list())

    /** Null: leave what is registered. */
    @JvmStatic
    fun geofences(context: Context): List<Geofence>? =
        RoutineRegistrations.placeEntries(RoutineStore.of(context).list())?.mapNotNull { it.toGeofence() }

    /**
     * The network is now [ssid]: stores what is to be remembered, then starts the routines. The caller has checked the
     * Wi-Fi switch and permission, sends [WifiRun.off] and waits.
     */
    @JvmStatic
    fun wifi(context: Context, ssid: String, announced: Boolean): WifiRun {
        val app = context.applicationContext
        val active = ServerUtil(app).activeServer
        val store = RoutineStore.of(app)
        val change = store.changeWifi(ssid, active?.serverUniqueId, active?.serverName)
        if (change == null) {
            // nothing is sent; with routines that cannot be read this tells the user
            val told = start(app, Observed.Source(TriggerKind.WIFI, ssid), TriggerEvent.CONNECT, announced)
            return WifiRun(emptyList(), told, null, true, told.names.firstOrNull())
        }
        val joins = change.join
        val leave = change.leave?.let {
            start(app, Observed.Source(TriggerKind.WIFI, it), TriggerEvent.DISCONNECT, announced && joins == null)
        }
        val join = joins?.let { start(app, Observed.Source(TriggerKind.WIFI, it), TriggerEvent.CONNECT, announced) }
        val notice = change.noticeName(join?.names.orEmpty(), leave?.names.orEmpty())
        return WifiRun(change.off, join, leave, join != null, notice)
    }
}
