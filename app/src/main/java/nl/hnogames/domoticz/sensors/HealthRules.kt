package nl.hnogames.domoticz.sensors

import java.time.Duration
import java.time.Instant
import java.time.ZoneId

/** One reading. */
class HealthRecord(val at: Instant, val value: Double) {
    override fun toString() = "HealthRecord"
}

enum class SleepPhase { DEEP, LIGHT, REM, AWAKE, OTHER }

class SleepStage(val phase: SleepPhase, val start: Instant, val end: Instant) {
    override fun toString() = "SleepStage"
}

class SleepSession(val start: Instant, val end: Instant, val stages: List<SleepStage> = emptyList()) {
    override fun toString() = "SleepSession"
}

/** Minutes of one session. A phase is null when the session does not tell it. */
class SleepSums(val duration: Long, val deep: Long?, val light: Long?, val rem: Long?, val awake: Long?) {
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
    private val SLACK = Duration.ofMinutes(5)

    /** A time in the future is of a clock which was wrong, and would stay the newest for as long as it is ahead. */
    private fun recent(at: Instant, now: Instant) = !at.isBefore(now.minus(MAX_AGE)) && !at.isAfter(now.plus(SLACK))

    fun newest(records: List<HealthRecord>, now: Instant): HealthRecord? =
        records.filter { recent(it.at, now) }.maxByOrNull { it.at }

    /** The session which ended last. */
    fun lastSleep(sessions: List<SleepSession>, now: Instant): SleepSession? =
        sessions.filter { recent(it.end, now) }.maxByOrNull { it.end }

    fun sums(session: SleepSession): SleepSums {
        // without any sleep depth, no depth is known; with one, a missing one took no time
        val depths = session.stages.any {
            it.phase == SleepPhase.DEEP || it.phase == SleepPhase.LIGHT || it.phase == SleepPhase.REM
        }
        val awakeKnown = depths || session.stages.any { it.phase == SleepPhase.AWAKE }
        fun minutes(phase: SleepPhase) = session.stages.filter { it.phase == phase }
            .fold(Duration.ZERO) { sum, stage -> sum.plus(Duration.between(stage.start, stage.end)) }
            .toMinutes()
        return SleepSums(
            Duration.between(session.start, session.end).toMinutes(),
            minutes(SleepPhase.DEEP).takeIf { depths },
            minutes(SleepPhase.LIGHT).takeIf { depths },
            minutes(SleepPhase.REM).takeIf { depths },
            minutes(SleepPhase.AWAKE).takeIf { awakeKnown },
        )
    }
}
