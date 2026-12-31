package nl.hnogames.domoticz.sensors

import java.time.Duration
import java.time.Instant
import java.time.ZoneId

/** One reading; of a blood pressure [value] is the systolic one and [diastolic] is there too. */
class HealthRecord(val at: Instant, val value: Double, val diastolic: Double? = null) {
    override fun toString() = "HealthRecord"
}

enum class SleepPhase { DEEP, LIGHT, REM, AWAKE, OTHER }

class SleepStage(val phase: SleepPhase, val start: Instant, val end: Instant) {
    override fun toString() = "SleepStage"
}

class SleepSession(val start: Instant, val end: Instant, val stages: List<SleepStage> = emptyList()) {
    override fun toString() = "SleepSession"
}

/**
 * Of one session, in minutes. [duration] is the time asleep. A phase is null when the session does not tell it.
 */
class SleepSums(
    val duration: Long, val deep: Long?, val light: Long?, val rem: Long?, val awake: Long?,
    val fellAsleep: Instant, val wokeUp: Instant,
) {
    override fun toString() = "SleepSums"
}

/** Which health data counts. */
object HealthRules {
    /** An older last reading or night is not sent. */
    private val MAX_AGE = Duration.ofDays(30)

    /** Where the daily totals start: the first moment of today in [zone], which is not always midnight. */
    fun dayStart(now: Instant, zone: ZoneId): Instant =
        now.atZone(zone).toLocalDate().atStartOfDay(zone).toInstant()

    /** How far a writer's clock may be ahead of ours. */
    val SLACK: Duration = Duration.ofMinutes(5)

    /** How far back a record can be which still counts. */
    val RECORD_READ_BACK: Duration = MAX_AGE

    /** How far back a session can begin which still counts. */
    val SLEEP_READ_BACK: Duration = MAX_AGE.plusDays(1)

    /** A night stays the last sleep for this long after it, however many naps follow. */
    private val SAME_DAY = Duration.ofHours(16)

    /** A time in the future is of a clock which was wrong, and would stay the newest for as long as it is ahead. */
    private fun recent(at: Instant, now: Instant) = !at.isBefore(now.minus(MAX_AGE)) && !at.isAfter(now.plus(SLACK))

    fun newest(records: List<HealthRecord>, now: Instant): HealthRecord? =
        records.filter { recent(it.at, now) }.maxByOrNull { it.at }

    /**
     * The last night. Of sessions which overlap, as several apps write the same night, only those which tell most
     * about it count. Then it is the longest sleep of those which ended within 16 hours before the newest end.
     */
    fun lastSleep(sessions: List<SleepSession>, now: Instant): SleepSession? {
        val valid = sessions.filter { it.end.isAfter(it.start) && recent(it.end, now) }
        val best = valid.filter { session -> valid.none { detail(it) > detail(session) && overlap(it, session) } }
        val from = best.maxOfOrNull { it.end }?.minus(SAME_DAY) ?: return null
        return best.filter { !it.end.isBefore(from) }
            .maxWithOrNull(compareBy<SleepSession> { asleep(it) }.thenBy { it.end })
    }

    private fun overlap(a: SleepSession, b: SleepSession) = a.start.isBefore(b.end) && b.start.isBefore(a.end)

    private fun depth(phase: SleepPhase) =
        phase == SleepPhase.DEEP || phase == SleepPhase.LIGHT || phase == SleepPhase.REM

    /** Sleep depths tell more than other stages, and those more than none. */
    private fun detail(session: SleepSession) = when {
        session.stages.any { depth(it.phase) } -> 2
        session.stages.isNotEmpty() -> 1
        else -> 0
    }

    /** The time of the stages of a phase, as far as it lies within the session. */
    private fun time(session: SleepSession, phase: SleepPhase): Duration = session.stages.filter { it.phase == phase }
        .fold(Duration.ZERO) { sum, stage ->
            val part = Duration.between(maxOf(stage.start, session.start), minOf(stage.end, session.end))
            if (part.isNegative) sum else sum.plus(part)
        }

    private fun asleep(session: SleepSession): Duration =
        Duration.between(session.start, session.end).minus(time(session, SleepPhase.AWAKE))

    fun sums(session: SleepSession): SleepSums {
        // without any sleep depth, no depth is known; with one, a missing one took no time
        val depths = session.stages.any { depth(it.phase) }
        val awakeKnown = depths || session.stages.any { it.phase == SleepPhase.AWAKE }
        fun minutes(phase: SleepPhase) = time(session, phase).toMinutes()
        val sleeping = session.stages.filter { it.phase != SleepPhase.AWAKE }
        return SleepSums(
            asleep(session).toMinutes(),
            minutes(SleepPhase.DEEP).takeIf { depths },
            minutes(SleepPhase.LIGHT).takeIf { depths },
            minutes(SleepPhase.REM).takeIf { depths },
            minutes(SleepPhase.AWAKE).takeIf { awakeKnown },
            sleeping.minOfOrNull { it.start } ?: session.start,
            sleeping.maxOfOrNull { it.end } ?: session.end,
        )
    }
}
