package nl.hnogames.domoticz.sensors.source

import nl.hnogames.domoticz.sensors.DeviceException
import nl.hnogames.domoticz.sensors.DeviceFailure
import nl.hnogames.domoticz.sensors.HomeRule
import nl.hnogames.domoticz.sensors.NamedPlace
import nl.hnogames.domoticz.sensors.Position
import nl.hnogames.domoticz.sensors.StopRun
import nl.hnogames.domoticzapi.Containers.ServerInfo

/** What Domoticz said about home; [home] is null when no location was set there. */
class HomeAnswer(val home: Position?)

/**
 * The answer which a stored configuration gives: none without a location, as newer servers never have it there, so that
 * it does not say that none is set.
 */
internal fun cachedHome(latitude: Double, longitude: Double): HomeAnswer? =
    HomeRule.position(latitude, longitude)?.let(::HomeAnswer)

/** Where home is; null when that is not known. */
interface HomeSource {
    fun home(): HomeAnswer? = null
}

/** The saved places of the user's routines; null when they cannot be read. */
interface PlaceSource {
    fun places(): List<NamedPlace>? = null
}

/**
 * The answers of this process, so that a server which has a location is asked at most once a day. One which has none is
 * asked again every run, so that setting one there counts at once.
 */
class HomeAnswers {
    private val kept = HashMap<String, Pair<HomeAnswer, Long>>()
    private val shown = HashMap<String, HomeAnswer>()

    @Synchronized
    fun fresh(server: String, now: Long): HomeAnswer? =
        kept[server]?.takeIf { (answer, at) -> answer.home != null && now - at in 0 until KEEP_MS }?.first

    @Synchronized
    fun keep(server: String, answer: HomeAnswer, now: Long) {
        kept[server] = answer to now
        shown[server] = answer
    }

    /** Of a run which could not ask: for the pages only. */
    @Synchronized
    fun used(server: String, answer: HomeAnswer) {
        shown[server] = answer
    }

    /** The one of the last run for [server], for the pages: they never ask the server. */
    @Synchronized
    fun last(server: String): HomeAnswer? = shown[server]

    @Synchronized
    fun clear() {
        kept.clear()
        shown.clear()
    }

    companion object {
        const val KEEP_MS = 24 * 60 * 60 * 1000L
    }
}

/** The answers of this process. */
val LastRunHome = HomeAnswers()

/** What a server is known by here: an answer never counts for another one, or for another address of it. */
val ServerInfo.homeKey: String
    get() = listOf(
        serverUniqueId, serverName, localServerUrl, localServerPort, remoteServerUrl, remoteServerPort,
    ).joinToString("\n")

/**
 * Home for one run: an answer which still holds, else asked now. When that fails, what the app knew of the server
 * before is used, and the next run asks again. A refused sign-in ends the run, so that it is tried only once.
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
    } catch (e: StopRun) {
        throw e
    } catch (e: DeviceException) {
        if (e.failure == DeviceFailure.SIGN_IN) throw e
        null
    } catch (e: Exception) {
        // the run's other requests tell what is wrong with the server
        null
    }

    private fun before(): HomeAnswer? = try {
        cached()?.also { answers.used(server, it) }
    } catch (e: RuntimeException) {
        null
    }
}
