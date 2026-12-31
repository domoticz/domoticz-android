package nl.hnogames.domoticz.sensors

import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

/** One reading; of a blood pressure [value] is the systolic one and [diastolic] is there too. */
class HealthRecord(val at: Instant, val value: Double, val diastolic: Double? = null) {
    override fun toString() = "HealthRecord"
}

enum class SleepPhase { DEEP, LIGHT, REM, AWAKE, OTHER }

class SleepStage(val phase: SleepPhase, val start: Instant, val end: Instant) {
    override fun toString() = "SleepStage"
}

/** Time within a night of several sessions which none of them recorded. */
class SleepGap(val start: Instant, val end: Instant) {
    override fun toString() = "SleepGap"
}

/**
 * [app] wrote it; the offsets are those of its time zone at [start] and [end], where it says. [partly] is a night of
 * several sessions of which some tell sleep depths and some do not.
 */
class SleepSession(
    val start: Instant, val end: Instant, val stages: List<SleepStage> = emptyList(), val app: String = "",
    val startOffset: ZoneOffset? = null, val endOffset: ZoneOffset? = null, val gaps: List<SleepGap> = emptyList(),
    val partly: Boolean = false,
) {
    override fun toString() = "SleepSession"
}

/**
 * Of one session, in minutes. [duration] is the time asleep. A phase is null when the session does not tell it. Deep,
 * light and REM are also null for a night of which only a part tells them, as that sum would look like a whole night.
 */
class SleepSums(
    val duration: Long, val deep: Long?, val light: Long?, val rem: Long?, val awake: Long?,
    val fellAsleep: Instant, val wokeUp: Instant,
    val fellAsleepOffset: ZoneOffset? = null, val wokeUpOffset: ZoneOffset? = null,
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
    private val SAME_DAY = Duration.ofHours(24)

    /** A longer session is no sleep. */
    private val LONGEST = Duration.ofHours(16)

    /** A session which ended later than this may still grow. */
    private val SETTLED = Duration.ofMinutes(30)

    /** Sessions of one app which are closer than this are one night. */
    private val MERGE_GAP = Duration.ofHours(2)

    /** This much sleep is no nap. */
    private val REAL_SLEEP = Duration.ofHours(3)

    /** A time in the future is of a clock which was wrong, and would stay the newest for as long as it is ahead. */
    private fun recent(at: Instant, now: Instant) = !at.isBefore(now.minus(MAX_AGE)) && !at.isAfter(now.plus(SLACK))

    fun newest(records: List<HealthRecord>, now: Instant): HealthRecord? =
        records.filter { recent(it.at, now) }.maxByOrNull { it.at }

    private fun counted(sessions: List<SleepSession>, now: Instant) = sessions.filter {
        it.end.isAfter(it.start) && Duration.between(it.start, it.end) <= LONGEST && recent(it.end, now)
    }

    /** Whether there is no last sleep yet only because a session which counts may still grow. */
    fun settling(sessions: List<SleepSession>, now: Instant): Boolean =
        counted(sessions, now).any { it.end.isAfter(now.minus(SETTLED)) }

    /**
     * The last sleep, by these rules.
     *
     * Only a session which ends after it starts, lasts at most 16 hours and ended at most 30 days ago and no more
     * than [SLACK] ahead counts. While one of them ended less than 30 minutes ago there is no last sleep, so that half
     * a night is not sent.
     * Sessions of one app which are less than 2 hours apart are one night, and so are overlapping ones which tell the
     * same [detail]: the time between them is no sleep and no time awake, and no minute or stage counts twice.
     * A night which tells more drops one which tells less when they share at least half of the latter's time. Times
     * of different apps are never added up.
     * Of the nights which ended within 24 hours before the newest end, the latest one with at least 3 hours of sleep
     * is taken, or a longer one with at least that much which shares half of the shorter one's time with it.
     * Without any of 3 hours it is the longest sleep, and of equal ones the latest.
     */
    fun lastSleep(sessions: List<SleepSession>, now: Instant): SleepSession? {
        if (settling(sessions, now)) return null
        val counted = counted(sessions, now)
        val all = nights(counted)
        val best = whole(all.filter { night ->
            all.none { detail(it) > detail(night) && half(shared(it, night), covered(night)) }
        })
        val from = best.maxOfOrNull { it.end }?.minus(SAME_DAY) ?: return null
        val day = best.filter { !it.end.isBefore(from) }
        val real = day.filter { asleep(it) >= REAL_SLEEP }
        val latest = real.maxByOrNull { it.end }
        val rivals = if (latest == null) day else real.filter {
            half(shared(it, latest), minOf(covered(it), covered(latest)))
        }
        return rivals.maxWithOrNull(compareBy<SleepSession> { asleep(it) }.thenBy { it.end })
    }

    private fun nights(sessions: List<SleepSession>): List<SleepSession> =
        sessions.groupBy { it.app to detail(it) }.values.flatMap { group ->
            val nights = ArrayList<SleepSession>()
            for (next in group.sortedWith(compareBy<SleepSession> { it.start }.thenBy { it.end })) {
                val last = nights.lastOrNull()
                if (last != null && Duration.between(last.end, next.start) < MERGE_GAP) {
                    nights[nights.lastIndex] = joined(last, next)
                } else {
                    nights += next
                }
            }
            nights
        }

    /** What is left of one app's nights and shares no time is one night too, whatever it tells. */
    private fun whole(nights: List<SleepSession>): List<SleepSession> = nights.groupBy { it.app }.values.flatMap { own ->
        val whole = ArrayList<SleepSession>()
        for (next in own.sortedWith(compareBy<SleepSession> { it.start }.thenBy { it.end })) {
            val at = whole.indexOfLast { Duration.between(it.end, next.start) < MERGE_GAP && shared(it, next).isZero }
            if (at < 0) whole += next else whole[at] = joined(whole[at], next)
        }
        whole
    }

    /** [next] does not start before [night]. */
    private fun joined(night: SleepSession, next: SleepSession): SleepSession {
        val last = if (next.end.isAfter(night.end)) next else night
        // the next one can lie in a gap of the night
        val spans = (spans(night) + spans(next)).sortedBy { it.first }
        val gaps = ArrayList<SleepGap>()
        var until = spans.first().second
        for ((from, to) in spans) {
            if (from.isAfter(until)) gaps += SleepGap(until, from)
            until = maxOf(until, to)
        }
        var told = night.start
        val stages = (within(night) + within(next)).sortedBy { it.start }.mapNotNull { stage ->
            val from = maxOf(stage.start, told)
            if (!stage.end.isAfter(from)) return@mapNotNull null
            told = stage.end
            SleepStage(stage.phase, from, stage.end)
        }
        return SleepSession(
            night.start, last.end, stages, night.app, night.startOffset, last.endOffset, gaps,
            night.partly || next.partly || depths(night) != depths(next),
        )
    }

    private fun within(session: SleepSession) = session.stages.map {
        SleepStage(it.phase, maxOf(it.start, session.start), minOf(it.end, session.end))
    }

    /** The time a night was recorded. */
    private fun covered(night: SleepSession): Duration = night.gaps.fold(Duration.between(night.start, night.end)) {
        sum, gap -> sum.minus(Duration.between(gap.start, gap.end))
    }

    private fun spans(night: SleepSession): List<Pair<Instant, Instant>> =
        (listOf(night.start) + night.gaps.map { it.end }).zip(night.gaps.map { it.start } + night.end)

    /** The time which both nights recorded. */
    private fun shared(a: SleepSession, b: SleepSession): Duration {
        var sum = Duration.ZERO
        for ((from, to) in spans(a)) {
            for ((otherFrom, otherTo) in spans(b)) {
                val part = Duration.between(maxOf(from, otherFrom), minOf(to, otherTo))
                if (!part.isNegative) sum = sum.plus(part)
            }
        }
        return sum
    }

    private fun half(part: Duration, whole: Duration) = part.multipliedBy(2) >= whole

    private fun depth(phase: SleepPhase) =
        phase == SleepPhase.DEEP || phase == SleepPhase.LIGHT || phase == SleepPhase.REM

    private fun depths(session: SleepSession) = session.stages.any { depth(it.phase) }

    /** Sleep depths tell more than other stages, and those more than none. */
    private fun detail(session: SleepSession) = when {
        depths(session) -> 2
        session.stages.isNotEmpty() -> 1
        else -> 0
    }

    /** The time of the stages of a phase, as far as it lies within the session. */
    private fun time(session: SleepSession, phase: SleepPhase): Duration = session.stages.filter { it.phase == phase }
        .fold(Duration.ZERO) { sum, stage ->
            val part = Duration.between(maxOf(stage.start, session.start), minOf(stage.end, session.end))
            if (part.isNegative) sum else sum.plus(part)
        }

    private fun asleep(session: SleepSession): Duration = covered(session).minus(time(session, SleepPhase.AWAKE))

    fun sums(session: SleepSession): SleepSums {
        // without any sleep depth, no depth is known; with one, a missing one took no time
        val depths = depths(session)
        val whole = depths && !session.partly
        val awakeKnown = !session.partly && (depths || session.stages.any { it.phase == SleepPhase.AWAKE })
        fun minutes(phase: SleepPhase) = time(session, phase).toMinutes()
        // in from the bounds over time awake only: time which no stage tells counts as sleep
        val awake = session.stages.filter { it.phase == SleepPhase.AWAKE }
        var from = session.start
        for (stage in awake.sortedBy { it.start }) if (!stage.start.isAfter(from)) from = maxOf(from, stage.end)
        var to = session.end
        for (stage in awake.sortedByDescending { it.end }) if (!stage.end.isBefore(to)) to = minOf(to, stage.start)
        val slept = from.isBefore(to)
        return SleepSums(
            asleep(session).toMinutes(),
            minutes(SleepPhase.DEEP).takeIf { whole },
            minutes(SleepPhase.LIGHT).takeIf { whole },
            minutes(SleepPhase.REM).takeIf { whole },
            minutes(SleepPhase.AWAKE).takeIf { awakeKnown },
            if (slept) from else session.start,
            if (slept) to else session.end,
            session.startOffset,
            session.endOffset,
        )
    }
}
