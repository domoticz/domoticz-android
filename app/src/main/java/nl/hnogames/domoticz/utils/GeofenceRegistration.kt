package nl.hnogames.domoticz.utils

/** What [GeoUtils.AddGeofences] must do with the registration in Play Services. Pure. */
object GeofenceRegistration {
    enum class Action { ADD, REMOVE, NOTHING }

    /**
     * [enabledCount] is the number of enabled geofences in the stored list, or negative when the list was never saved.
     * With nothing enabled a registration left over from an earlier list must go, or it keeps using location.
     */
    @JvmStatic
    fun plan(masterOn: Boolean, usable: Boolean, fineGranted: Boolean, enabledCount: Int): Action = when {
        !masterOn || !usable || !fineGranted || enabledCount < 0 -> Action.NOTHING
        enabledCount == 0 -> Action.REMOVE
        else -> Action.ADD
    }
}
