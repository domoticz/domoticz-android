package nl.hnogames.domoticz.triggers.routine

import android.content.Context
import nl.hnogames.domoticz.speech.SpeechMatcher
import nl.hnogames.domoticz.utils.UsefulBits

/** A [StartIndex] over the routines as they are stored now. */
object TodaysStarts {
    @JvmStatic
    fun index(context: Context): StartIndex = StartIndex(
        object : StartSources {
            override fun routines() = (RoutineStore.of(context).list() as? RoutineList.Ok)?.entries.orEmpty()
                .filterIsInstance<RoutineEntry.Ready>()
                .map { it.routine }

            override fun routinesReadable() = RoutineStore.of(context).list().let { list ->
                list == RoutineList.Missing ||
                    (list is RoutineList.Ok && !list.newer && list.entries.all { it is RoutineEntry.Ready })
            }
        },
        SpeechMatcher("", "", UsefulBits.getDisplayLocale(context))::normalize,
    )
}
