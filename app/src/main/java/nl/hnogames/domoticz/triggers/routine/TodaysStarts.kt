package nl.hnogames.domoticz.triggers.routine

import android.content.Context
import nl.hnogames.domoticz.speech.SpeechMatcher
import nl.hnogames.domoticz.ui.triggers.routine.RoutineStarters
import nl.hnogames.domoticz.utils.SharedPrefUtil
import nl.hnogames.domoticz.utils.UsefulBits

/** Temporary: a [StartIndex] over the trigger lists and routines as they are stored today. */
object TodaysStarts {
    @JvmStatic
    fun index(context: Context, prefs: SharedPrefUtil): StartIndex {
        val stored = sources(context, prefs)
        return StartIndex(
            if (RoutineStarters.OWN_STARTERS) RoutinesOnly(stored) else stored,
            RoutineStarters.OWN_STARTERS, SpeechMatcher("", "", UsefulBits.getDisplayLocale(context))::normalize,
        )
    }

    private fun sources(context: Context, prefs: SharedPrefUtil) = object : StartSources {
        override fun nfc() = prefs.getNFCList()
        override fun qr() = prefs.getQRCodeList()
        override fun wifi() = prefs.getWifiList()
        override fun bluetooth() = prefs.getBluetoothList()
        override fun beacons() = prefs.getBeaconList()
        override fun places() = prefs.getLocations()
        override fun speech() = prefs.getSpeechList()
        override fun routines() = (RoutineStore.of(context).list() as? RoutineList.Ok)?.entries.orEmpty()
            .filterIsInstance<RoutineEntry.Ready>()
            .map { it.routine }

        override fun routinesReadable() = RoutineStore.of(context).list().let { list ->
            list == RoutineList.Missing ||
                (list is RoutineList.Ok && !list.newer && list.entries.all { it is RoutineEntry.Ready })
        }
    }
}
