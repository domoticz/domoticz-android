package nl.hnogames.domoticz.sensors.source

import nl.hnogames.domoticz.sensors.NamedPlace
import nl.hnogames.domoticz.sensors.Position

/** What Domoticz said about home; [home] is null when no location was set there. */
class HomeAnswer(val home: Position?)

/** Where home is; null when that is not known. */
interface HomeSource {
    fun home(): HomeAnswer? = null
}

/** The saved places of the user's routines; null when they cannot be read. */
interface PlaceSource {
    fun places(): List<NamedPlace>? = null
}

/**
 * The answers of this process, so that each server is asked at most once a day; once an hour while it has no location
 * set, so that setting one there soon counts.
 */
class HomeAnswers : HomeSource {
    private val kept = HashMap<String, Pair<HomeAnswer, Long>>()
    private var last: HomeAnswer? = null

    @Synchronized
    fun fresh(server: String, now: Long): HomeAnswer? =
        kept[server]?.takeIf { (answer, at) ->
            now - at in 0 until if (answer.home == null) KEEP_NONE_MS else KEEP_MS
        }?.first

    @Synchronized
    fun keep(server: String, answer: HomeAnswer, now: Long) {
        kept[server] = answer to now
        last = answer
    }

    /** Of a run which could not ask: for the pages only. */
    @Synchronized
    fun used(answer: HomeAnswer) {
        last = answer
    }

    /** The one of the last run, for the pages: they never ask the server. */
    @Synchronized
    override fun home(): HomeAnswer? = last

    companion object {
        const val KEEP_MS = 24 * 60 * 60 * 1000L
        const val KEEP_NONE_MS = 60 * 60 * 1000L
    }
}

/** The answers of this process. */
val LastRunHome = HomeAnswers()

/**
 * Home for one run: an answer which still holds, else asked now. When that fails, what the app knew of the server
 * before is used, and the next run asks again.
 */
class RunHome(
    private val server: String,
    private val ask: () -> Position?,
    private val cached: () -> HomeAnswer?,
    private val elapsed: () -> Long,
    private val answers: HomeAnswers = LastRunHome,
) : HomeSource {
    private val snapshot by lazy { answers.fresh(server, elapsed()) ?: asked() ?: before() }

    override fun home(): HomeAnswer? = snapshot

    private fun asked(): HomeAnswer? = try {
        HomeAnswer(ask()).also { answers.keep(server, it, elapsed()) }
    } catch (e: Exception) {
        // the run's other requests tell what is wrong with the server
        null
    }

    private fun before(): HomeAnswer? = try {
        cached()?.also(answers::used)
    } catch (e: RuntimeException) {
        null
    }
}
