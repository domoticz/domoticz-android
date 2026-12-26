package nl.hnogames.domoticz.ui.routines.editor

import nl.hnogames.domoticz.speech.SpeechAction
import nl.hnogames.domoticz.routines.StarterEvent
import nl.hnogames.domoticz.routines.StarterKind
import nl.hnogames.domoticz.routines.engine.ActionRecord
import nl.hnogames.domoticz.routines.engine.CheckFacts
import nl.hnogames.domoticz.routines.engine.CheckReason
import nl.hnogames.domoticz.routines.engine.FactsNeeded
import nl.hnogames.domoticz.routines.engine.Routine
import nl.hnogames.domoticz.routines.engine.RoutineAction
import nl.hnogames.domoticz.routines.engine.RoutineCheck
import nl.hnogames.domoticz.routines.engine.RoutineChecks
import nl.hnogames.domoticz.routines.engine.RoutineCommand
import nl.hnogames.domoticz.routines.engine.RoutineRunRecord
import nl.hnogames.domoticz.routines.engine.RunMode
import nl.hnogames.domoticz.routines.engine.RunRequest
import nl.hnogames.domoticz.routines.engine.RunState
import nl.hnogames.domoticz.routines.engine.RunUpdate
import nl.hnogames.domoticz.routines.engine.SensorKey
import nl.hnogames.domoticz.routines.engine.SensorReading
import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import java.util.UUID

enum class CheckStatus { PASSES, BLOCKS, UNREADABLE, NOT_CHECKED, READING }

/** [reading] is the value a sensor check was judged on, when that sensor was read. */
data class CheckLine(val check: RoutineCheck, val status: CheckStatus, val reading: SensorReading? = null)

/** A starter event a test can pretend happened; [spoken] is the word said with a voice phrase. */
data class EventChoice(val kind: StarterKind, val event: StarterEvent, val spoken: SpeechAction = SpeechAction.TOGGLE) {
    val key: String get() = "$kind|$event|$spoken"
}

data class ActionLine(val action: RoutineAction, val result: ActionRecord? = null)

enum class TestPhase { READY, RUNNING, FINISHED, INTERRUPTED }

/**
 * AT_START and DURING: the checks changed after they were shown, before anything was sent or between two actions.
 * PAUSED: premium ended, so nothing was sent.
 */
enum class TestBlock { AT_START, DURING, PAUSED }

data class TestView(
    val phase: TestPhase,
    val choices: List<EventChoice> = emptyList(),
    val chosen: Int = 0,
    val checks: List<CheckLine> = emptyList(),
    val actions: List<ActionLine> = emptyList(),
    /** The stored routine is running right now. */
    val busy: Boolean = false,
    /** Stopped, but the action being sent has not answered yet. */
    val stopping: Boolean = false,
    val block: TestBlock? = null,
    /** The server is being asked for what the checks need. */
    val reading: Boolean = false,
) {
    /** The checks do not all pass, so running means running without them. */
    val anyway: Boolean get() = checks.any { it.status == CheckStatus.BLOCKS || it.status == CheckStatus.UNREADABLE }
    val canRun: Boolean get() = phase == TestPhase.READY && !busy && !reading
}

interface RoutineTestEnv {
    fun now(): Long
    /** [done] is called once, on the caller's thread. */
    fun checks(routine: Routine, at: Long, done: (List<CheckLine>) -> Unit)
    fun lastRun(routineId: String): RoutineRunRecord?

    /** Runs [routine] as [request] says; [update] and [done] are called on the caller's thread. Returns how to stop it. */
    fun start(routine: Routine, request: RunRequest, update: (RunUpdate) -> Unit, done: () -> Unit): () -> Unit
}

/**
 * "Test now" for one draft. Nothing is sent before [run], and nothing is ever started again by itself: after the process
 * died only the fact that a test was interrupted is left. Without Android; everything on one thread.
 */
class RoutineTest(private val state: EditorState, private val env: RoutineTestEnv, private val changed: () -> Unit) {
    var view: TestView? = null
        private set

    private var routine: Routine? = null
    private var stop: (() -> Unit)? = null

    /** Which question for the checks is the newest one; answers to older ones are dropped. */
    private var asked = 0

    init {
        if (state[RUNNING] != null) {
            state[RUNNING] = null
            view = TestView(TestPhase.INTERRUPTED)
        }
    }

    /** Shows [draft], which must be valid. A test that runs, or one that was interrupted, stays. */
    fun open(draft: Routine) {
        val phase = view?.phase
        if (phase == TestPhase.RUNNING || phase == TestPhase.INTERRUPTED) return
        routine = draft
        val choices = choices(draft)
        val chosen = choices.indexOfFirst { it.key == state[CHOSEN] }.coerceAtLeast(0)
        view = TestView(
            TestPhase.READY, choices, chosen = chosen, actions = draft.actions.map { ActionLine(it) }, busy = busy(draft),
        )
        readChecks(draft)
    }

    /**
     * One per event. Where an action follows the starter, a voice phrase does three things: it is said alone, with "on"
     * or with "off".
     */
    private fun choices(draft: Routine): List<EventChoice> {
        val follows = draft.actions.any { it.command == RoutineCommand.FOLLOW_TRIGGER }
        fun worded(kind: StarterKind) = follows && kind == StarterKind.SPEECH
        return draft.starters.flatMap { t ->
            val words = if (worded(t.kind)) listOf(SpeechAction.TOGGLE, SpeechAction.ON, SpeechAction.OFF)
            else listOf(SpeechAction.TOGGLE)
            words.map { EventChoice(t.kind, t.event, it) }
        }.distinctBy { Triple(it.event, it.spoken, worded(it.kind)) }
    }

    private fun readChecks(routine: Routine) {
        val question = ++asked
        view = view?.copy(
            checks = routine.checks.map { CheckLine(it, CheckStatus.READING) }, reading = routine.checks.isNotEmpty(),
        )
        changed()
        env.checks(routine, env.now()) { lines ->
            val v = view
            if (v != null && question == asked && v.phase == TestPhase.READY) {
                view = v.copy(checks = lines, reading = false)
                changed()
            }
        }
    }

    fun choose(index: Int) {
        val v = view ?: return
        if (v.phase != TestPhase.READY || index == v.chosen || index !in v.choices.indices) return
        state[CHOSEN] = v.choices[index].key
        view = v.copy(chosen = index)
        changed()
    }

    fun run() {
        val v = view ?: return
        val routine = routine ?: return
        val id = routine.id ?: return
        val choice = v.choices.getOrNull(v.chosen) ?: return
        if (!v.canRun) return
        if (busy(routine)) {
            view = v.copy(busy = true)
            changed()
            return
        }
        val mode = if (v.anyway) RunMode.TEST_WITHOUT_CHECKS else RunMode.TEST
        state[RUNNING] = "1"
        view = v.copy(phase = TestPhase.RUNNING, block = null)
        changed()
        var blocked = false
        var sending = false
        var finished = false
        var paused = false
        val request = RunRequest(
            id, choice.kind, choice.event, env.now(), "test-" + UUID.randomUUID(), mode, spoken = choice.spoken,
        )
        stop = env.start(routine, request, { update ->
            when (update) {
                is RunUpdate.Action -> {
                    sending = true
                    result(update.index, update.record)
                }
                is RunUpdate.Finished -> {
                    finished = true
                    update.actions.forEachIndexed { i, record -> result(i, record) }
                }
                is RunUpdate.ChecksBlocked -> blocked = true
                RunUpdate.Paused -> paused = true
                RunUpdate.NoRoutine -> Unit
            }
        }) { done(routine, blocked, sending || finished, finished, paused) }
    }

    private fun result(index: Int, record: ActionRecord) {
        val v = view ?: return
        view = v.copy(actions = v.actions.mapIndexed { i, line -> if (i == index) line.copy(result = record) else line })
        changed()
    }

    private fun done(routine: Routine, blocked: Boolean, acted: Boolean, finished: Boolean, paused: Boolean) {
        stop = null
        state[RUNNING] = null
        val v = view ?: return
        view = when {
            paused -> v.copy(phase = TestPhase.FINISHED, stopping = false, block = TestBlock.PAUSED)
            blocked && !acted -> v.copy(phase = TestPhase.READY, stopping = false, block = TestBlock.AT_START)
            finished -> v.copy(phase = TestPhase.FINISHED, stopping = false, block = TestBlock.DURING.takeIf { blocked })
            else -> v.copy(phase = TestPhase.INTERRUPTED, stopping = false)
        }
        if (blocked && !acted) readChecks(routine) else changed()
    }

    /** The user closed the test: an action being sent finishes, no other one is started. */
    fun close() {
        val v = view ?: return
        state[CHOSEN] = null
        if (v.phase == TestPhase.RUNNING) {
            view = v.copy(stopping = true)
            stop?.invoke()
        } else {
            view = null
            routine = null
        }
        changed()
    }

    /** The screen is gone for good. */
    fun clear() {
        stop?.invoke()
    }

    private fun busy(routine: Routine): Boolean =
        routine.id?.let { running(env.lastRun(it), env.now()) } == true

    companion object {
        private const val RUNNING = "test.running"
        private const val CHOSEN = "test.event"

        /** A run that has said nothing for this long is not running any more. */
        const val RECENT_MS = 5 * 60 * 1000L

        fun running(last: RoutineRunRecord?, now: Long): Boolean =
            last != null && last.state == RunState.RUNNING && now - last.eventTime < RECENT_MS

        /** How each of [checks] stands at [at], judged with the same facts as a run. */
        fun checkLines(
            checks: List<RoutineCheck>, at: Long, zone: ZoneId, facts: (FactsNeeded) -> CheckFacts, locale: Locale,
        ): List<CheckLine> = try {
            val instant = Instant.ofEpochMilli(at)
            val needed = RoutineChecks.needed(checks, instant, zone)
            val read = facts(needed)
            val result = RoutineChecks.evaluate(checks, instant, zone, read, locale)
            checks.mapIndexed { i, check ->
                val reason: CheckReason? = result.blocks.firstOrNull { it.index == i }?.reason
                val skipped = needed == FactsNeeded.NOTHING &&
                    (check is RoutineCheck.Night || check is RoutineCheck.SensorRange)
                CheckLine(
                    check,
                    reading = (check as? RoutineCheck.SensorRange)?.let { sensor ->
                        read.sensors[SensorKey(sensor.idx, sensor.field)]
                            ?.takeIf { it.value != null && reason != CheckReason.CHANGED }
                    },
                    status = when {
                        reason?.unreadable == true -> CheckStatus.UNREADABLE
                        reason != null -> CheckStatus.BLOCKS
                        skipped -> CheckStatus.NOT_CHECKED
                        else -> CheckStatus.PASSES
                    },
                )
            }
        } catch (e: Exception) {
            checks.map { CheckLine(it, CheckStatus.UNREADABLE) }
        }
    }
}
