package nl.hnogames.domoticz.routines.engine

import nl.hnogames.domoticz.billing.EntitlementRepository
import android.content.Context
import com.google.android.gms.location.Geofence
import nl.hnogames.domoticz.routines.StarterEvent
import nl.hnogames.domoticz.routines.StarterKind
import nl.hnogames.domoticz.routines.WifiPrimary
import nl.hnogames.domoticzapi.Utils.ServerUtil

/** What to offer after a scan of a tag that started nothing. */
enum class NewTagOffer {
    NONE,

    /** A new routine that starts on the tag. */
    EDITOR,

    /** The app, which runs its startup lock; the editor has none of its own. */
    APP;

    companion object {
        /** Whether no routine has the tag; false when that cannot be told. */
        @JvmStatic
        fun isNew(routineIds: List<String>, unknown: Boolean, held: Boolean) = routineIds.isEmpty() && !unknown && !held

        @JvmStatic
        fun of(premium: Boolean, startupLock: Boolean): NewTagOffer = when {
            !premium -> NONE
            startupLock -> APP
            else -> EDITOR
        }
    }
}

/** What a scanned code means to routines. */
enum class QrOutcome {
    STARTED,

    /** A routine has the code, but it or its starter is switched off. */
    OFF,
    UNKNOWN,

    /** It may be in a routine that cannot be read. */
    UNREADABLE,

    /** Premium has ended: no code starts anything. */
    PAUSED;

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

/** A network to start routines for. */
internal data class WifiStep(
    val ssid: String, val event: StarterEvent, val announced: Boolean, val skip: Set<String> = emptySet(),
) {
    override fun toString() = "WifiStep($event)"

    companion object {
        /**
         * The leaving and the joining to start for [update] of a change to [ssid]. With routines that cannot be read the
         * joining is started, which runs nothing and tells the user. When the memory was not stored there is neither.
         */
        fun of(update: WifiUpdate, ssid: String, announced: Boolean): Pair<WifiStep?, WifiStep?> = when (update) {
            WifiUpdate.NotStored -> null to null
            WifiUpdate.Unreadable -> null to WifiStep(ssid, StarterEvent.CONNECT, announced)
            is WifiUpdate.Changed -> {
                val change = update.change
                val leave = change.leave?.let {
                    WifiStep(it, StarterEvent.DISCONNECT, announced && change.join == null, change.skipLeave)
                }
                leave to change.join?.let { WifiStep(it, StarterEvent.CONNECT, announced, change.skipJoin) }
            }
        }
    }
}

/** What a change of network asked [start] to do; [update] tells what was stored and what is still to be sent. */
internal class WifiStarted<D>(val update: WifiUpdate, val leave: D?, val join: D?)

/**
 * Pure: what each event of the phone is matched as. [start] is given what was observed, the event, whether it is
 * announced and the routines it must not start.
 */
internal class RoutineEvents<D>(private val start: (Observed, StarterEvent, Boolean, Set<String>) -> D) {
    fun tag(tagId: String): D = start(Observed.Source(StarterKind.NFC, tagId), StarterEvent.FIRE, false, emptySet())

    fun qr(code: String?): D = start(Observed.Source(StarterKind.QR, code.orEmpty()), StarterEvent.FIRE, false, emptySet())

    fun bluetooth(address: String?, name: String?, event: StarterEvent, announced: Boolean): D =
        start(Observed.Bluetooth(address, name), event, announced, emptySet())

    fun beacon(region: String?, event: StarterEvent, announced: Boolean, skip: Set<String> = emptySet()): D =
        start(Observed.Beacon(region), event, announced, skip)

    fun place(id: Int, event: StarterEvent, announced: Boolean): D =
        start(Observed.Source(StarterKind.GEOFENCE, id.toString()), event, announced, emptySet())

    /** Stores in [store] what is to be remembered of the network [ssid], then starts for leaving and joining. */
    fun wifi(
        store: RoutineStore, ssid: String, activeId: String?, activeName: String?, announced: Boolean, activeOld: OldPin? = null,
    ): WifiStarted<D> {
        val update = store.changeWifi(ssid, activeId, activeName, activeOld = activeOld)
        val (leaving, joining) = WifiStep.of(update, ssid, announced)
        fun run(step: WifiStep) =
            start(Observed.Source(StarterKind.WIFI, step.ssid), step.event, step.announced, step.skip)

        val leave = leaving?.let { run(it) }
        return WifiStarted(update, leave, joining?.let { run(it) })
    }
}

/** The firing points of routines that own their starters. No premium check: a run has its own rules. */
object RoutineStarts {
    private fun events(context: Context) = RoutineEvents { observed, event, announced, skip ->
        RoutineDispatcher.start(context, observed, event, announced = announced, skip = skip)
    }

    @JvmStatic
    fun tag(context: Context, tagId: String): RoutineDispatcher.Dispatched =
        events(context).tag(tagId)

    /** Whether no routine has the tag that [started] nothing; false when that cannot be told. */
    @JvmStatic
    fun isNewTag(context: Context, started: RoutineDispatcher.Dispatched, tagId: String): Boolean =
        NewTagOffer.isNew(
            started.routineIds, started.unknown, StarterMatch.holds(RoutineStore.of(context).ready(), StarterKind.NFC, tagId),
        )

    @JvmStatic
    fun qr(context: Context, code: String?): QrStart {
        val started = events(context).qr(code)
        if (EntitlementRepository.isPaused()) return QrStart(QrOutcome.PAUSED, "")
        val knownButOff = StarterMatch.qrKnownButOff(RoutineStore.of(context).ready(), code.orEmpty())
        return QrStart(
            QrOutcome.of(started.routineIds.isNotEmpty(), knownButOff, started.unknown),
            started.names.firstOrNull().orEmpty(),
        )
    }

    @JvmStatic
    fun bluetooth(
        context: Context, address: String?, name: String?, event: StarterEvent, announced: Boolean,
    ): RoutineDispatcher.Dispatched = events(context).bluetooth(address, name, event, announced)

    @JvmStatic
    fun beacon(context: Context, region: String?, event: StarterEvent, announced: Boolean): RoutineDispatcher.Dispatched =
        events(context).beacon(
            region, event, announced,
            if (region == null) emptySet() else RoutineStore.of(context).freshBeacon(region, event),
        )

    @JvmStatic
    fun place(context: Context, id: Int, event: StarterEvent, announced: Boolean): RoutineDispatcher.Dispatched =
        events(context).place(id, event, announced)

    /** Whether the state of the place [id] is to be followed; also when that cannot be told, so it stays right. */
    @JvmStatic
    fun watches(context: Context, id: Int): Boolean =
        RoutineRegistrations.places(RoutineStore.of(context).list())?.any { it.id == id } ?: true

    @JvmStatic
    fun beaconRegistered(context: Context, region: String) = RoutineStore.of(context).beaconRegistered(region)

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
        val started =
            events(app).wifi(
                RoutineStore.of(app), ssid, active?.serverUniqueId, active?.serverName, announced, OldPin.of(active),
            )
        val update = started.update
        val leave = started.leave
        val join = started.join
        val change = (update as? WifiUpdate.Changed)?.change
        val notice = if (update == WifiUpdate.Unreadable) join?.names?.firstOrNull()
        else change?.noticeName(join?.names.orEmpty(), leave?.names.orEmpty())
        return WifiRun(change?.off.orEmpty(), join, leave, join != null, notice)
    }
}
