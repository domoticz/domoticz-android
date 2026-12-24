package nl.hnogames.domoticz.ui.triggers

import nl.hnogames.domoticz.permissions.Feature
import nl.hnogames.domoticz.triggers.TriggerEvent
import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.triggers.TriggerLastRun
import nl.hnogames.domoticz.triggers.TriggerSwitchRules
import nl.hnogames.domoticz.triggers.routine.RoutineEntry
import nl.hnogames.domoticz.triggers.routine.RoutineReason

/** One filter chip of the hub; [kind] null is "All". */
data class HubChip(val kind: TriggerKind?)

/**
 * Which kinds the hub shows and in which order. [WIRED] is the one place that says which kinds have a working
 * list, edit and add path; later commits add their kind here and nothing else in this file changes.
 */
object TriggerHubKinds {
    /** Display order of all kinds (chips and sections). */
    val ORDER: List<TriggerKind> = listOf(
        TriggerKind.NFC, TriggerKind.QR, TriggerKind.WIFI, TriggerKind.BLUETOOTH,
        TriggerKind.BEACON, TriggerKind.GEOFENCE, TriggerKind.SPEECH,
    )

    /** The kinds that are fully wired in the hub. */
    val WIRED: Set<TriggerKind> = setOf(TriggerKind.NFC, TriggerKind.QR, TriggerKind.WIFI, TriggerKind.BLUETOOTH, TriggerKind.BEACON, TriggerKind.GEOFENCE, TriggerKind.SPEECH)

    /** "All" first, then each wired kind in [ORDER]. */
    fun chips(wired: Set<TriggerKind> = WIRED): List<HubChip> =
        listOf(HubChip(null)) + ORDER.filter { it in wired }.map { HubChip(it) }

    /** The wired kinds in display order. */
    fun kinds(wired: Set<TriggerKind> = WIRED): List<TriggerKind> = ORDER.filter { it in wired }

    /** The filter named by an intent extra or saved state; null (All) for a missing, unknown or unwired name. */
    fun parseFilter(name: String?, wired: Set<TriggerKind> = WIRED): TriggerKind? =
        TriggerKind.values().firstOrNull { it.name == name }?.takeIf { it in wired }

    /** The event a "Test" runs for [kind]: the scan kinds fire, the others act as if they just arrived. */
    fun testEvent(kind: TriggerKind): TriggerEvent = when (kind) {
        TriggerKind.NFC, TriggerKind.QR, TriggerKind.SPEECH -> TriggerEvent.FIRE
        TriggerKind.WIFI, TriggerKind.BLUETOOTH -> TriggerEvent.CONNECT
        TriggerKind.BEACON, TriggerKind.GEOFENCE -> TriggerEvent.ENTER
    }
}

/** Line 2 of a card. */
sealed class DeviceLine {
    object ChooseDevice : DeviceLine()

    /** [name] may be empty (an entry saved without a name): the screen shows the idx then. */
    data class Device(val idx: Int, val name: String, val level: String?) : DeviceLine()
}

/** A settings row of the hub, shown inside the section of its kind. Add a value here for each further row. */
enum class HubSetting(val kind: TriggerKind) {
    /** "Built-in commands" switch, in the Voice section. */
    VOICE_TEMPLATES(TriggerKind.SPEECH),

    /** "What you can say", in the Voice section. */
    VOICE_HELP(TriggerKind.SPEECH),
}

/** One item of the hub list. [key] is the stable DiffUtil identity, (kind, id, occurrence) for a card. */
sealed class HubItem {
    abstract val key: String

    data class Header(val kind: TriggerKind, val count: Int, val masterOn: Boolean) : HubItem() {
        override val key: String get() = "h:${kind.name}"
    }

    /** A row of the section of [setting]'s kind, right under its header, before the cards. [checked] is the switch state, null for a row with no switch. */
    data class Setting(val setting: HubSetting, val checked: Boolean? = null) : HubItem() {
        override val key: String get() = "s:${setting.name}"
    }

    data class Card(
        val kind: TriggerKind,
        val row: TriggerRow,
        val device: DeviceLine,
        /** The kind's master switch is off. */
        val dimmed: Boolean,
        /** The server name; only set when more than one server is configured. */
        val serverLabel: String?,
        val status: TriggerRowUi.Status?,
        /** Set when a routine holds the trigger, so its own action does not run. */
        val usedBy: UsedBy? = null,
    ) : HubItem() {
        override val key: String get() = "c:${kind.name}:${row.draft.key.id}:${row.draft.key.occurrence}"
    }

    /** [canCreate]: the header offers a new routine; with none yet, the button is under the text instead. */
    data class RoutineHeader(val count: Int, val canCreate: Boolean = false) : HubItem() {
        override val key: String get() = "rh"
    }

    /** [onlyRoutines]: there are no triggers to make one from. */
    data class NoRoutines(val canCreate: Boolean = false, val onlyRoutines: Boolean = false) : HubItem() {
        override val key: String get() = "rn"
    }

    /** [index] is the place of [entry] in the stored list. */
    data class RoutineCard(
        val index: Int,
        val entry: RoutineEntry,
        val triggers: List<RoutineTriggerLine>,
        val notes: List<RoutineNote>,
        val run: RoutineRun?,
        val serverLabel: String?,
        /** The kinds named by [RoutineNote.MASTER_KINDS_OFF]. */
        val offKinds: List<TriggerKind> = emptyList(),
        val reason: RoutineReason? = null,
    ) : HubItem() {
        override val key: String get() = "r:$index"
    }
}

/** What the hub shows instead of a list. */
sealed class HubEmpty {
    object None : HubEmpty()
    object All : HubEmpty()
    data class Filtered(val kind: TriggerKind) : HubEmpty()
}

/** Pure building of the hub list: sections by kind, then cards. */
object TriggerHubSections {
    fun deviceLine(d: TriggerDraft): DeviceLine =
        if (!d.hasDevice) DeviceLine.ChooseDevice else DeviceLine.Device(d.deviceIdx, d.deviceName, d.value?.takeIf { it.isNotEmpty() })

    /**
     * A section for each kind that [filter] lets through and that has at least one row or whose master switch is on, in display
     * order: the header, the kind's [HubSetting] rows, then its cards. A kind that is on with no rows keeps its header and settings
     * (and no cards), so its master switch can still be turned off; a kind that is off with no rows is hidden.
     * [lastRun] looks up the stored last run by kind and entry id.
     */
    fun build(
        filter: TriggerKind?,
        rows: Map<TriggerKind, List<TriggerRow>>,
        masterOn: (TriggerKind) -> Boolean,
        serverCount: Int,
        lastRun: (TriggerKind, String?) -> TriggerLastRun?,
        now: Long,
        wired: Set<TriggerKind> = TriggerHubKinds.WIRED,
        settingChecked: (HubSetting) -> Boolean? = { null },
        routines: RoutineHubInput? = null,
        /** Routines took the place of the lists: a kind keeps its header for the master switch, without cards. */
        onlyRoutines: Boolean = false,
    ): List<HubItem> {
        val out = ArrayList<HubItem>()
        if (routines != null) {
            val section = RoutineHubSection.build(filter, routines, rows, masterOn, serverCount, now)
            out.addAll(if (onlyRoutines) section.map { if (it is HubItem.NoRoutines) it.copy(onlyRoutines = true) else it } else section)
        }
        for (kind in TriggerHubKinds.kinds(wired)) {
            if (filter != null && filter != kind) continue
            val list = if (onlyRoutines) emptyList() else rows[kind].orEmpty()
            // the starters of the routines, each source once
            val used = if (!onlyRoutines) 0 else (routines?.let { RoutineHubSection.sources(it.list, kind) } ?: 0)
            val on = masterOn(kind)
            if (list.isEmpty() && used == 0 && !on) continue
            out.add(HubItem.Header(kind, if (onlyRoutines) used else list.size, on))
            for (setting in HubSetting.values()) if (setting.kind == kind) out.add(HubItem.Setting(setting, settingChecked(setting)))
            for (row in list) {
                val usedBy = routines?.let { RoutineHubSection.usedBy(it, kind, row.draft.runId) }
                out.add(
                    HubItem.Card(
                        kind, row, deviceLine(row.draft), !on,
                        TriggerRowUi.serverLabel(row.draft.serverName, serverCount),
                        // the last run of its own action says nothing while a routine holds the trigger
                        if (usedBy == null) TriggerRowUi.status(lastRun(kind, row.draft.runId), now) else null,
                        usedBy,
                    )
                )
            }
        }
        return out
    }

    fun emptyState(items: List<HubItem>, filter: TriggerKind?): HubEmpty = when {
        items.any { it is HubItem.Card || it is HubItem.Header || it is HubItem.RoutineCard } -> HubEmpty.None
        filter != null -> HubEmpty.Filtered(filter)
        else -> HubEmpty.All
    }
}

/** What the one-tap fix of a banner does. */
sealed class BannerFix {
    data class RequestPermission(val feature: Feature) : BannerFix()
    object NfcSettings : BannerFix()
    object BluetoothSettings : BannerFix()
    object LocationSettings : BannerFix()
    object RequestNotifications : BannerFix()

    companion object {
        /** Null when nothing can be fixed from here (a permission banner without a kind that needs a permission). */
        fun of(banner: TriggerBanner): BannerFix? = when (banner.type) {
            TriggerBannerType.PERMISSION_MISSING ->
                banner.kinds.firstNotNullOfOrNull { TriggerSwitchRules.featureOf(it) }?.let { RequestPermission(it) }
            TriggerBannerType.NFC_OFF -> NfcSettings
            TriggerBannerType.BLUETOOTH_OFF -> BluetoothSettings
            TriggerBannerType.LOCATION_OFF -> LocationSettings
            TriggerBannerType.NOTIFICATIONS_DENIED -> RequestNotifications
        }
    }
}
