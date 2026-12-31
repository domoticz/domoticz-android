package nl.hnogames.domoticz.sensors.source

import android.content.Intent
import androidx.activity.result.contract.ActivityResultContract
import nl.hnogames.domoticz.sensors.HealthGroup
import nl.hnogames.domoticz.sensors.HealthKind
import nl.hnogames.domoticz.sensors.HealthRecord
import nl.hnogames.domoticz.sensors.HealthRules
import nl.hnogames.domoticz.sensors.PhoneFacts
import nl.hnogames.domoticz.sensors.PhoneSensor
import nl.hnogames.domoticz.sensors.SensorEncoder
import nl.hnogames.domoticz.sensors.SensorReading
import nl.hnogames.domoticz.sensors.SleepSession
import nl.hnogames.domoticz.sensors.SleepSums
import nl.hnogames.domoticz.sensors.health
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.math.roundToLong

/** INSTALL: Health Connect is not installed or out of date. */
enum class HealthAvailability { AVAILABLE, INSTALL, UNSUPPORTED }

/** Why the last read gave no value. */
enum class HealthProblem { FAILED, NO_DATA, REFUSED, SETTLING }

/** What a read gave. The value is in no toString. */
sealed class HealthAnswer<out T> {
    class Value<T>(val value: T) : HealthAnswer<T>()
    object NoData : HealthAnswer<Nothing>()
    object Refused : HealthAnswer<Nothing>()
    object Failed : HealthAnswer<Nothing>()

    /** There is sleep, but it may still grow. */
    object Settling : HealthAnswer<Nothing>()
}

/** The names of the permissions besides those of [HealthKind], as the free app must not declare them. */
object HealthPermissions {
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

    /** The total of a kind of the activity group, in the unit of its sensor. Takes at most [timeoutMs]. */
    fun total(kind: HealthKind, from: Instant, to: Instant, timeoutMs: Long): HealthAnswer<Double>

    /** The sleep sessions of that time, the newest first. Takes at most [timeoutMs]. */
    fun sleep(from: Instant, to: Instant, timeoutMs: Long): HealthAnswer<List<SleepSession>>

    /** The newest records of a kind of the body group in that time, in the unit of its sensor. */
    fun records(kind: HealthKind, from: Instant, to: Instant, timeoutMs: Long): HealthAnswer<List<HealthRecord>>

    fun permissionContract(): ActivityResultContract<Set<String>, Set<String>>

    /** The settings of Health Connect. */
    fun settings(): Intent
}

/** A value which the library gave, or why it gave none; null is no record. */
fun <T : Any> healthAnswer(call: () -> T?): HealthAnswer<T> =
    healthGuard { call()?.let { HealthAnswer.Value(it) } ?: HealthAnswer.NoData }

/** The exception's message never leaves here, as it may tell about health data. */
private fun <T> healthGuard(call: () -> HealthAnswer<T>): HealthAnswer<T> = try {
    call()
} catch (e: SecurityException) {
    HealthAnswer.Refused
} catch (e: InterruptedException) {
    Thread.currentThread().interrupt()
    HealthAnswer.Failed
} catch (e: Exception) {
    // a time limit too
    HealthAnswer.Failed
} catch (e: LinkageError) {
    HealthAnswer.Failed
}

/** What Health Connect allows now. Nothing is allowed which was not said. */
data class HealthAccess(
    val availability: HealthAvailability,
    val granted: Set<String> = emptySet(),
    /** Granted, or the phone has no such permission. */
    val background: Boolean = false,
    /** The phone only reads while the app is on screen. */
    val openOnly: Boolean = false,
) {
    fun read(kind: HealthKind): Boolean = kind.permission in granted

    /** What is still to be asked for a sensor of this kind, and nothing for any other. */
    fun missing(kind: HealthKind): Set<String> = listOfNotNull(
        kind.permission.takeIf { !read(kind) }, HealthPermissions.BACKGROUND.takeIf { !background },
    ).toSet()

    fun facts(kind: HealthKind) = PhoneFacts(
        permission = read(kind), background = background, healthApp = availability == HealthAvailability.AVAILABLE,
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
                HealthAccess(availability, granted, !possible || HealthPermissions.BACKGROUND in granted, !possible)
            }
        } catch (e: RuntimeException) {
            HealthAccess(HealthAvailability.UNSUPPORTED)
        } catch (e: LinkageError) {
            HealthAccess(HealthAvailability.UNSUPPORTED)
        }
    }
}

/** A total in the unit and with the precision of its sensor. */
fun totalReading(kind: HealthKind, total: Double): SensorReading? = when {
    total.isNaN() || total.isInfinite() -> null
    kind == HealthKind.DISTANCE || kind == HealthKind.HYDRATION -> SensorReading.Decimal(total)
    else -> SensorReading.Whole(total.roundToLong())
}

/** A last reading in the unit and with the precision of its sensor. */
fun lastReading(kind: HealthKind, value: Double): SensorReading? = when {
    value.isNaN() || value.isInfinite() -> null
    kind == HealthKind.BASAL_METABOLIC_RATE || kind == HealthKind.HEART_RATE ||
        kind == HealthKind.RESTING_HEART_RATE || kind == HealthKind.HEART_RATE_VARIABILITY ||
        kind == HealthKind.SYSTOLIC_PRESSURE || kind == HealthKind.DIASTOLIC_PRESSURE ->
        SensorReading.Whole(value.roundToLong())
    else -> SensorReading.Decimal(value)
}

/** A number of a blood pressure, with the moment which tells that both are of one measurement. */
private fun pressureReading(kind: HealthKind, value: Double, at: Instant): SensorReading? =
    (lastReading(kind, value) as? SensorReading.Whole)?.let { SensorReading.Whole(it.value, at.toString()) }

/** A value of the last night, in the unit of its sensor; null when the night does not tell it. */
fun sleepReading(kind: HealthKind, sleep: SleepSums, zone: ZoneId): SensorReading? {
    fun minutes(value: Long?) = value?.let { SensorReading.Whole(it) }
    // without a zone of its own the moment goes along, so that another zone of the phone sends nothing again
    fun time(at: Instant, offset: ZoneOffset?) = SensorReading.Moment(
        LocalDateTime.ofInstant(at, offset ?: zone).format(SensorEncoder.TIME), at.toString().takeIf { offset == null },
    )
    return when (kind) {
        HealthKind.SLEEP_DURATION -> minutes(sleep.duration)
        HealthKind.DEEP_SLEEP -> minutes(sleep.deep)
        HealthKind.LIGHT_SLEEP -> minutes(sleep.light)
        HealthKind.REM_SLEEP -> minutes(sleep.rem)
        HealthKind.AWAKE_IN_SLEEP -> minutes(sleep.awake)
        HealthKind.FELL_ASLEEP -> time(sleep.fellAsleep, sleep.fellAsleepOffset)
        HealthKind.WOKE_UP -> time(sleep.wokeUp, sleep.wokeUpOffset)
        else -> null
    }
}

/** The health values for [SensorReader]. */
interface HealthSource {
    fun prepare(sensors: Collection<PhoneSensor>) {}

    /** Null when there is nothing to send. */
    fun reading(kind: HealthKind): SensorReading? = null
}

/**
 * Reads each kind once, so one instance serves one run or one round of a page. All its reads share [BUDGET_MS]: what
 * does not fit fails. The first which got less than its full time is told to [cut], and the next run begins with it,
 * as [first]: so no kind is left out for good.
 */
class LinkHealth(
    private val link: HealthLink?,
    private val zone: () -> ZoneId = ZoneId::systemDefault,
    private val now: () -> Instant = Instant::now,
    private val keep: (Map<HealthKind, HealthProblem?>) -> Unit = {},
    private val elapsed: () -> Long = { System.nanoTime() / 1_000_000 },
    private val first: () -> HealthKind? = { null },
    private val cut: (HealthKind) -> Unit = {},
) : HealthSource {
    private val values = HashMap<HealthKind, SensorReading?>()
    private var spent = 0L
    private var night: HealthAnswer<SleepSums>? = null
    private var pressure: HealthAnswer<HealthRecord>? = null

    override fun prepare(sensors: Collection<PhoneSensor>) {
        val link = link ?: return
        val kinds = sensors.mapNotNull { it.health }.distinct().filter { it !in values }
        if (kinds.isEmpty()) return
        val problems = LinkedHashMap<HealthKind, HealthProblem?>()
        var waits: HealthKind? = null
        for (kind in from(first(), kinds)) {
            // the other sensors of the night, or of a blood pressure, share the first one's read
            val shared = kind.group == HealthGroup.SLEEP && night != null || kind.pressure && pressure != null
            val short = BUDGET_MS - spent < CALL_MS && !shared
            val answer = read(link, kind)
            if (waits == null && short && answer === HealthAnswer.Failed) waits = kind
            values[kind] = (answer as? HealthAnswer.Value)?.value
            problems[kind] = when (answer) {
                is HealthAnswer.Value -> null
                HealthAnswer.NoData -> HealthProblem.NO_DATA
                HealthAnswer.Refused -> HealthProblem.REFUSED
                HealthAnswer.Failed -> HealthProblem.FAILED
                HealthAnswer.Settling -> HealthProblem.SETTLING
            }
        }
        keep(problems)
        waits?.let(cut)
    }

    /** [kinds] in their fixed order, begun at [start] or the first after it. */
    private fun from(start: HealthKind?, kinds: List<HealthKind>): List<HealthKind> {
        val ordered = kinds.sorted()
        val (before, rest) = ordered.partition { start != null && it < start }
        return rest + before
    }

    private fun read(link: HealthLink, kind: HealthKind): HealthAnswer<SensorReading> {
        if (kind.group == HealthGroup.SLEEP) return night(link).then { sleepReading(kind, it, zone()) }
        if (kind.pressure) {
            return pressure(link).then { record ->
                val value = if (kind == HealthKind.SYSTOLIC_PRESSURE) record.value else record.diastolic
                value?.let { pressureReading(kind, it, record.at) }
            }
        }
        if (kind.lastReading) return newest(link, kind).then { lastReading(kind, it.value) }
        val at = now()
        val total = timed { link.total(kind, HealthRules.dayStart(at, zone()), at, it) }
        return total.then { totalReading(kind, it) }
    }

    private fun newest(link: HealthLink, kind: HealthKind): HealthAnswer<HealthRecord> {
        val at = now()
        return timed { link.records(kind, at.minus(HealthRules.RECORD_READ_BACK), at.plus(HealthRules.SLACK), it) }
            .then { records -> HealthRules.newest(records, at) }
    }

    /** One read for both numbers, so that they are always of the same measurement. */
    private fun pressure(link: HealthLink): HealthAnswer<HealthRecord> =
        pressure ?: newest(link, HealthKind.SYSTOLIC_PRESSURE).also { pressure = it }

    private val HealthKind.pressure: Boolean
        get() = this == HealthKind.SYSTOLIC_PRESSURE || this == HealthKind.DIASTOLIC_PRESSURE

    /** One read for all sensors of the night. */
    private fun night(link: HealthLink): HealthAnswer<SleepSums> = night ?: run {
        val at = now()
        val read = timed { link.sleep(at.minus(HealthRules.SLEEP_READ_BACK), at.plus(HealthRules.SLACK), it) }
        if (read is HealthAnswer.Value && HealthRules.settling(read.value, at)) {
            HealthAnswer.Settling
        } else {
            read.then { sessions -> HealthRules.lastSleep(sessions, at)?.let(HealthRules::sums) }
        }
    }.also { night = it }

    /** A call with its share of the time which is left for all of them. */
    private fun <T> timed(call: (Long) -> HealthAnswer<T>): HealthAnswer<T> {
        val left = BUDGET_MS - spent
        if (left <= 0) return HealthAnswer.Failed
        val start = elapsed()
        return healthGuard { call(minOf(left, CALL_MS)) }.also { spent += elapsed() - start }
    }

    private fun <T, R : Any> HealthAnswer<T>.then(make: (T) -> R?): HealthAnswer<R> = when (this) {
        is HealthAnswer.Value -> healthAnswer { make(value) }
        HealthAnswer.NoData -> HealthAnswer.NoData
        HealthAnswer.Refused -> HealthAnswer.Refused
        HealthAnswer.Failed -> HealthAnswer.Failed
        HealthAnswer.Settling -> HealthAnswer.Settling
    }

    override fun reading(kind: HealthKind): SensorReading? = values[kind]

    companion object {
        const val CALL_MS = 10_000L
        const val BUDGET_MS = 30_000L
    }
}
