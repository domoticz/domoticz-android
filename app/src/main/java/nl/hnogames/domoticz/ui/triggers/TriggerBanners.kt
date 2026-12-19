package nl.hnogames.domoticz.ui.triggers

import nl.hnogames.domoticz.triggers.TriggerKind

enum class TriggerBannerType {
    /** A switch is on but the permission it needs is missing; the affected kinds are in [TriggerBanner.kinds]. */
    PERMISSION_MISSING,
    NFC_OFF,
    BLUETOOTH_OFF,
    LOCATION_OFF,
    NOTIFICATIONS_DENIED,
}

data class TriggerBanner(val type: TriggerBannerType, val kinds: List<TriggerKind> = emptyList())

/** What the hub knows about one kind. */
data class TriggerKindFacts(val masterOn: Boolean, val hasEnabledEntries: Boolean, val permissionGranted: Boolean)

/** All input of [TriggerBanners.pick]. A kind missing from [kinds] counts as off with no entries. */
data class TriggerBannerFacts(
    val kinds: Map<TriggerKind, TriggerKindFacts>,
    val nfcHardwareOn: Boolean,
    val bluetoothOn: Boolean,
    val locationServicesOn: Boolean,
    val notificationsWanted: Boolean,
    val notificationsDenied: Boolean,
)

/**
 * Which hint banners the hub shows. A kind is "in use" when its master switch is on and it has enabled entries; only kinds
 * in use count. Order: permission missing, NFC off, Bluetooth off, location off, notifications denied. At most [MAX] are returned.
 * Speech never gets the permission banner (it needs no background permission).
 */
object TriggerBanners {
    const val MAX = 2

    fun pick(f: TriggerBannerFacts): List<TriggerBanner> {
        fun inUse(k: TriggerKind) = f.kinds[k]?.let { it.masterOn && it.hasEnabledEntries } == true
        val out = ArrayList<TriggerBanner>()

        val noPermission = TriggerKind.values().filter { k ->
            k != TriggerKind.SPEECH && inUse(k) && f.kinds[k]?.permissionGranted == false
        }
        if (noPermission.isNotEmpty()) out.add(TriggerBanner(TriggerBannerType.PERMISSION_MISSING, noPermission))

        if (!f.nfcHardwareOn && inUse(TriggerKind.NFC)) out.add(TriggerBanner(TriggerBannerType.NFC_OFF, listOf(TriggerKind.NFC)))

        val bt = listOf(TriggerKind.BLUETOOTH, TriggerKind.BEACON).filter(::inUse)
        if (!f.bluetoothOn && bt.isNotEmpty()) out.add(TriggerBanner(TriggerBannerType.BLUETOOTH_OFF, bt))

        val loc = listOf(TriggerKind.GEOFENCE, TriggerKind.WIFI, TriggerKind.BEACON).filter(::inUse)
        if (!f.locationServicesOn && loc.isNotEmpty()) out.add(TriggerBanner(TriggerBannerType.LOCATION_OFF, loc))

        if (f.notificationsWanted && f.notificationsDenied) out.add(TriggerBanner(TriggerBannerType.NOTIFICATIONS_DENIED))
        return out.take(MAX)
    }
}
