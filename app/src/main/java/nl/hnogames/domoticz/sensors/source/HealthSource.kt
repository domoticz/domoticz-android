package nl.hnogames.domoticz.sensors.source

import android.content.Intent
import androidx.activity.result.contract.ActivityResultContract
import nl.hnogames.domoticz.sensors.HealthKind
import nl.hnogames.domoticz.sensors.HealthRules
import nl.hnogames.domoticz.sensors.PhoneFacts
import nl.hnogames.domoticz.sensors.PhoneSensor
import nl.hnogames.domoticz.sensors.health
import java.time.Instant
import java.time.ZoneId

/** INSTALL: Health Connect is not installed or out of date. */
enum class HealthAvailability { AVAILABLE, INSTALL, UNSUPPORTED }

/** Why the last read gave no value. */
enum class HealthProblem { FAILED, NO_DATA, REFUSED }

/** What a read gave. The count is in no toString. */
sealed class HealthCount {
    class Value(val count: Long) : HealthCount()
    object NoData : HealthCount()
    object Refused : HealthCount()
    object Failed : HealthCount()
}

/** The names of the permissions, as the free app must not declare them. */
object HealthPermissions {
    const val READ_STEPS = "android.permission.health.READ_STEPS"
    const val BACKGROUND = "android.permission.health.READ_HEALTH_DATA_IN_BACKGROUND"
}

/** Health Connect, in the flavour which has it. All but [availability] blocks: never on the main thread. */
interface HealthLink {
    /** Cheap, also for the main thread. */
    fun availability(): HealthAvailability

    /** Whether this phone can give reading while the app is closed. */
    fun backgroundAvailable(): Boolean

    /** The granted permissions; null when that could not be asked. */
    fun granted(): Set<String>?

    fun steps(from: Instant, to: Instant): HealthCount

    fun permissionContract(): ActivityResultContract<Set<String>, Set<String>>

    /** The settings of Health Connect. */
    fun settings(): Intent
}

/** A count which the library gave, or why it gave none; null is no record. */
fun healthCount(call: () -> Long?): HealthCount =
    healthGuard { call()?.let { HealthCount.Value(it) } ?: HealthCount.NoData }

/** The exception's message never leaves here, as it may tell about health data. */
private fun healthGuard(call: () -> HealthCount): HealthCount = try {
    call()
} catch (e: SecurityException) {
    HealthCount.Refused
} catch (e: InterruptedException) {
    Thread.currentThread().interrupt()
    HealthCount.Failed
} catch (e: Exception) {
    // a time limit too
    HealthCount.Failed
} catch (e: LinkageError) {
    HealthCount.Failed
}

/** What Health Connect allows now. Nothing is allowed which was not said. */
data class HealthAccess(
    val availability: HealthAvailability,
    val read: Boolean = false,
    /** Granted, or the phone has no such permission. */
    val background: Boolean = false,
    /** The phone only reads while the app is on screen. */
    val openOnly: Boolean = false,
) {
    /** What is still to be asked. */
    val missing: Set<String>
        get() = listOfNotNull(
            HealthPermissions.READ_STEPS.takeIf { !read }, HealthPermissions.BACKGROUND.takeIf { !background },
        ).toSet()

    fun facts() = PhoneFacts(
        permission = read, background = background, healthApp = availability == HealthAvailability.AVAILABLE,
    )

    companion object {
        /** Blocks, see [HealthLink]. */
        fun of(link: HealthLink?): HealthAccess = try {
            val availability = link?.availability() ?: HealthAvailability.UNSUPPORTED
            val granted = if (availability == HealthAvailability.AVAILABLE) link?.granted() else null
            if (link == null || granted == null) {
                HealthAccess(availability)
            } else {
                val possible = link.backgroundAvailable()
                HealthAccess(
                    availability, HealthPermissions.READ_STEPS in granted,
                    !possible || HealthPermissions.BACKGROUND in granted, !possible,
                )
            }
        } catch (e: RuntimeException) {
            HealthAccess(HealthAvailability.UNSUPPORTED)
        } catch (e: LinkageError) {
            HealthAccess(HealthAvailability.UNSUPPORTED)
        }
    }
}

/** The health values for [SensorReader]. */
interface HealthSource {
    fun prepare(sensors: Collection<PhoneSensor>) {}

    fun count(kind: HealthKind): Long? = null
}

/** Reads each value once, so one instance serves one run or one round of a page. */
class LinkHealth(
    private val link: HealthLink?,
    private val zone: () -> ZoneId = ZoneId::systemDefault,
    private val now: () -> Instant = Instant::now,
    private val keep: (HealthProblem?) -> Unit = {},
) : HealthSource {
    private var steps: HealthCount? = null

    override fun prepare(sensors: Collection<PhoneSensor>) {
        if (steps != null || sensors.none { it.health == HealthKind.STEPS }) return
        val link = link ?: return
        val at = now()
        val read = healthGuard { link.steps(HealthRules.dayStart(at, zone()), at) }
        steps = read
        keep(
            when (read) {
                is HealthCount.Value -> null
                HealthCount.NoData -> HealthProblem.NO_DATA
                HealthCount.Refused -> HealthProblem.REFUSED
                HealthCount.Failed -> HealthProblem.FAILED
            },
        )
    }

    override fun count(kind: HealthKind): Long? =
        (steps as? HealthCount.Value)?.takeIf { kind == HealthKind.STEPS }?.count?.takeIf { it >= 0 }
}
