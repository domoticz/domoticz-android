package nl.hnogames.domoticz.ui.routines

import nl.hnogames.domoticz.routines.StarterKind

enum class StarterBannerType {
    /** A switch is on but the permission it needs is missing; the affected kinds are in [StarterBanner.kinds]. */
    PERMISSION_MISSING,
    NFC_OFF,
    BLUETOOTH_OFF,
    LOCATION_OFF,
    NOTIFICATIONS_DENIED,
}

data class StarterBanner(val type: StarterBannerType, val kinds: List<StarterKind> = emptyList())

/** What the hub knows about one kind. */
data class StarterKindFacts(val masterOn: Boolean, val hasEnabledEntries: Boolean, val permissionGranted: Boolean)

/** All input of [StarterBanners.pick]. A kind missing from [kinds] counts as off with no entries. */
data class StarterBannerFacts(
    val kinds: Map<StarterKind, StarterKindFacts>,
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
object StarterBanners {
    const val MAX = 2

    fun pick(f: StarterBannerFacts): List<StarterBanner> {
        fun inUse(k: StarterKind) = f.kinds[k]?.let { it.masterOn && it.hasEnabledEntries } == true
        val out = ArrayList<StarterBanner>()

        val noPermission = StarterKind.values().filter { k ->
            k != StarterKind.SPEECH && inUse(k) && f.kinds[k]?.permissionGranted == false
        }
        if (noPermission.isNotEmpty()) out.add(StarterBanner(StarterBannerType.PERMISSION_MISSING, noPermission))

        if (!f.nfcHardwareOn && inUse(StarterKind.NFC)) out.add(StarterBanner(StarterBannerType.NFC_OFF, listOf(StarterKind.NFC)))

        val bt = listOf(StarterKind.BLUETOOTH, StarterKind.BEACON).filter(::inUse)
        if (!f.bluetoothOn && bt.isNotEmpty()) out.add(StarterBanner(StarterBannerType.BLUETOOTH_OFF, bt))

        val loc = listOf(StarterKind.GEOFENCE, StarterKind.WIFI, StarterKind.BEACON).filter(::inUse)
        if (!f.locationServicesOn && loc.isNotEmpty()) out.add(StarterBanner(StarterBannerType.LOCATION_OFF, loc))

        if (f.notificationsWanted && f.notificationsDenied) out.add(StarterBanner(StarterBannerType.NOTIFICATIONS_DENIED))
        return out.take(MAX)
    }
}
