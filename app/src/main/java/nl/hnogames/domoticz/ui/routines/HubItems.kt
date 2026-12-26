package nl.hnogames.domoticz.ui.routines

import nl.hnogames.domoticz.permissions.Feature
import nl.hnogames.domoticz.routines.StarterKind
import nl.hnogames.domoticz.routines.KindSwitchRules
import nl.hnogames.domoticz.routines.engine.RoutineEntry
import nl.hnogames.domoticz.routines.engine.RoutineReason

/** One filter chip of the hub; [kind] null is "All". */
data class HubChip(val kind: StarterKind?)

/**
 * Which kinds the hub shows and in which order. [WIRED] is the one place that says which kinds have a working
 * add path and a master switch.
 */
object HubKinds {
    /** Display order of all kinds (chips and sections). */
    val ORDER: List<StarterKind> = listOf(
        StarterKind.NFC, StarterKind.QR, StarterKind.WIFI, StarterKind.BLUETOOTH,
        StarterKind.BEACON, StarterKind.GEOFENCE, StarterKind.SPEECH,
    )

    /** The kinds that are fully wired in the hub. */
    val WIRED: Set<StarterKind> = setOf(StarterKind.NFC, StarterKind.QR, StarterKind.WIFI, StarterKind.BLUETOOTH, StarterKind.BEACON, StarterKind.GEOFENCE, StarterKind.SPEECH)

    /** "All" first, then each wired kind in [ORDER]. */
    fun chips(wired: Set<StarterKind> = WIRED): List<HubChip> =
        listOf(HubChip(null)) + ORDER.filter { it in wired }.map { HubChip(it) }

    /** The wired kinds in display order. */
    fun kinds(wired: Set<StarterKind> = WIRED): List<StarterKind> = ORDER.filter { it in wired }

    /** The filter named by an intent extra or saved state; null (All) for a missing, unknown or unwired name. */
    fun parseFilter(name: String?, wired: Set<StarterKind> = WIRED): StarterKind? =
        StarterKind.values().firstOrNull { it.name == name }?.takeIf { it in wired }

}

/** A settings row of the hub, shown inside the section of its kind. Add a value here for each further row. */
enum class HubSetting(val kind: StarterKind) {
    /** "Built-in commands" switch, in the Voice section. */
    VOICE_TEMPLATES(StarterKind.SPEECH),

    /** "What you can say", in the Voice section. */
    VOICE_HELP(StarterKind.SPEECH),
}

/** A heading of the hub list, over a group of sections. */
enum class HubHeading {
    /** "What can start a routine", over the sections of the kinds. */
    KINDS,

    /** Voice, which also works without routines, has its own section. */
    VOICE,
}

/** One item of the hub list. [key] is the stable DiffUtil identity. */
sealed class HubItem {
    abstract val key: String

    /** [available] is false for a kind this phone cannot do (NFC without the hardware). */
    /** The banner of an ended premium. An item of the list, so that it scrolls away with it. */
    object Paused : HubItem() {
        override val key: String get() = "p"
    }

    data class Header(val kind: StarterKind, val count: Int, val masterOn: Boolean, val available: Boolean = true) : HubItem() {
        override val key: String get() = "h:${kind.name}"
    }

    data class Heading(val heading: HubHeading) : HubItem() {
        override val key: String get() = "t:${heading.name}"
    }

    /** A row of the section of [setting]'s kind, right under its header, [checked] is the switch state, null for a row with no switch. */
    data class Setting(val setting: HubSetting, val checked: Boolean? = null) : HubItem() {
        override val key: String get() = "s:${setting.name}"
    }

    /** [canCreate]: the header offers a new routine; with none yet, the button is under the text instead. */
    data class RoutineHeader(val count: Int, val canCreate: Boolean = false) : HubItem() {
        override val key: String get() = "rh"
    }

    /** [empty] says of what there is none: of all, or of the kind of the filter. */
    data class NoRoutines(val canCreate: Boolean = false, val empty: HubEmpty = HubEmpty.All) : HubItem() {
        override val key: String get() = "rn"
    }

    /** [index] is the place of [entry] in the stored list. */
    data class RoutineCard(
        val index: Int,
        val entry: RoutineEntry,
        val starters: List<RoutineStarterLine>,
        val notes: List<RoutineNote>,
        val run: RoutineRun?,
        val serverLabel: String?,
        /** The kinds named by [RoutineNote.MASTER_KINDS_OFF]. */
        val offKinds: List<StarterKind> = emptyList(),
        val reason: RoutineReason? = null,
    ) : HubItem() {
        override val key: String get() = "r:$index"
    }
}

/** Whether there are no routines to show, and of what. */
sealed class HubEmpty {
    object All : HubEmpty()
    data class Filtered(val kind: StarterKind) : HubEmpty()
}

/** Pure building of the hub list: the routines, then what can start them, then voice. */
object HubSections {
    /** [items] under the banner of an ended premium while [paused]. */
    fun withPaused(items: List<HubItem>, paused: Boolean): List<HubItem> =
        if (paused) listOf(HubItem.Paused) + items else items

    /**
     * After the routines, a section for each kind that [filter] lets through, in display order: the header, then the
     * kind's [HubSetting] rows. A section stays when its kind is off or unused, so it can be turned on and set up there.
     * The kinds sit under one heading and voice, which also works without routines, under its own.
     */
    fun build(
        filter: StarterKind?,
        masterOn: (StarterKind) -> Boolean,
        serverCount: Int,
        now: Long,
        wired: Set<StarterKind> = HubKinds.WIRED,
        settingChecked: (HubSetting) -> Boolean? = { null },
        routines: RoutineHubInput? = null,
        available: (StarterKind) -> Boolean = { true },
    ): List<HubItem> {
        val out = ArrayList<HubItem>()
        if (routines != null) out.addAll(RoutineHubSection.build(filter, routines, masterOn, serverCount, now))
        var heading: HubHeading? = null
        // voice is last in the display order, so its heading closes the kinds
        for (kind in HubKinds.kinds(wired)) {
            if (filter != null && filter != kind) continue
            val group = if (kind == StarterKind.SPEECH) HubHeading.VOICE else HubHeading.KINDS
            if (group != heading) out.add(HubItem.Heading(group))
            heading = group
            // the starters of the routines, each source once
            val used = routines?.let { RoutineHubSection.sources(it.list, kind) } ?: 0
            out.add(HubItem.Header(kind, used, masterOn(kind), available(kind)))
            for (setting in HubSetting.values()) if (setting.kind == kind) out.add(HubItem.Setting(setting, settingChecked(setting)))
        }
        return out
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
        fun of(banner: StarterBanner): BannerFix? = when (banner.type) {
            StarterBannerType.PERMISSION_MISSING ->
                banner.kinds.firstNotNullOfOrNull { KindSwitchRules.featureOf(it) }?.let { RequestPermission(it) }
            StarterBannerType.NFC_OFF -> NfcSettings
            StarterBannerType.BLUETOOTH_OFF -> BluetoothSettings
            StarterBannerType.LOCATION_OFF -> LocationSettings
            StarterBannerType.NOTIFICATIONS_DENIED -> RequestNotifications
        }
    }
}
