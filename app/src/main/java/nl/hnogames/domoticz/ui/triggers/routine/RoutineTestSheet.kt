package nl.hnogames.domoticz.ui.triggers.routine

import android.app.Application
import android.content.DialogInterface
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.RadioGroup
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelProvider
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.android.material.button.MaterialButton
import com.google.android.material.radiobutton.MaterialRadioButton
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.triggers.routine.ActionRecord
import nl.hnogames.domoticz.triggers.routine.ActionStatus
import nl.hnogames.domoticz.triggers.routine.FactsNeeded
import nl.hnogames.domoticz.triggers.routine.Routine
import nl.hnogames.domoticz.triggers.routine.RoutineCheck
import nl.hnogames.domoticz.triggers.routine.RoutineChecks
import nl.hnogames.domoticz.triggers.routine.factsWithin
import nl.hnogames.domoticz.triggers.run.RunScheduler
import nl.hnogames.domoticz.triggers.routine.RoutineExecution
import nl.hnogames.domoticz.triggers.routine.RoutineRefusal
import nl.hnogames.domoticz.triggers.routine.RoutineRunLog
import nl.hnogames.domoticz.triggers.routine.RoutineRuns
import nl.hnogames.domoticz.triggers.routine.RunRequest
import nl.hnogames.domoticz.triggers.routine.RunUpdate
import nl.hnogames.domoticz.ui.device.color.ColorValue
import nl.hnogames.domoticz.utils.UsefulBits
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

/** Keeps a [RoutineTest] over a rotation and runs it on a thread of its own. */
class RoutineTestViewModel(app: Application, handle: SavedStateHandle) : AndroidViewModel(app) {
    private val _changes = MutableLiveData(0)
    val changes: LiveData<Int> get() = _changes

    val test = RoutineTest(
        object : EditorState {
            override fun get(key: String): String? = handle[key]
            override fun set(key: String, value: String?) {
                handle[key] = value
            }
        },
        AndroidTestEnv(app),
    ) { _changes.value = (_changes.value ?: 0) + 1 }

    override fun onCleared() {
        test.clear()
    }
}

private class AndroidTestEnv(private val app: Application) : RoutineTestEnv {
    override fun now(): Long = System.currentTimeMillis()

    override fun checks(routine: Routine, at: Long, done: (List<CheckLine>) -> Unit) {
        val zone = ZoneId.systemDefault()
        val needed = runCatching { RoutineChecks.needed(routine.checks, Instant.ofEpochMilli(at), zone) }
            .getOrDefault(FactsNeeded.NOTHING)
        val main = Handler(Looper.getMainLooper())
        val scheduler = RunScheduler { delayMs, task ->
            val runnable = Runnable { task() }
            main.postDelayed(runnable, delayMs)
            return@RunScheduler { main.removeCallbacks(runnable) }
        }
        factsWithin(scheduler, needed, { n, answer -> RoutineRuns.readFacts(app, main, routine, n, answer) }) { facts ->
            done(RoutineTest.checkLines(routine.checks, at, zone, { facts }, Locale.getDefault()))
        }
    }

    override fun lastRun(routineId: String) = RoutineRunLog.of(app).last(routineId)

    override fun start(routine: Routine, request: RunRequest, update: (RunUpdate) -> Unit, done: () -> Unit): () -> Unit {
        // RoutineExecution is not thread safe: it is made, run and stopped on this one thread
        val thread = HandlerThread("routine-test").apply { start() }
        val worker = Handler(thread.looper)
        val main = Handler(Looper.getMainLooper())
        var execution: RoutineExecution? = null
        fun end() {
            main.post { done() }
            thread.quitSafely()
        }
        worker.post {
            try {
                val run = RoutineRuns.execution(app, worker, { routine }) { u -> main.post { update(u) } }
                execution = run
                run.start(request) { end() }
            } catch (e: Exception) {
                Log.e("RoutineTest", "Test run failed: ${e.javaClass.simpleName}")
                end()
            }
        }
        return { worker.post { execution?.stop() } }
    }
}

/**
 * Shows what "Test now" will do and, after the user says so, what came of it. Shown by the editor in its child fragment
 * manager. Closing it while a test runs stops the test.
 */
class RoutineTestSheet : BottomSheetDialogFragment() {

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View =
        inflater.inflate(R.layout.sheet_routine_test, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val owner = requireParentFragment()
        val model = ViewModelProvider(owner)[RoutineTestViewModel::class.java]
        // restored after the process died while the test was not running
        if (model.test.view == null) {
            val draft = ViewModelProvider(owner)[RoutineEditorViewModel::class.java].editor.testRoutine()
            if (draft == null) return dismissAllowingStateLoss()
            model.test.open(draft)
        }
        view.findViewById<View>(R.id.test_run).setOnClickListener { model.test.run() }
        view.findViewById<View>(R.id.test_close).setOnClickListener {
            model.test.close()
            dismissAllowingStateLoss()
        }
        model.changes.observe(viewLifecycleOwner) { model.test.view?.let { render(view, model.test, it) } }
    }

    override fun onCancel(dialog: DialogInterface) {
        ViewModelProvider(requireParentFragment())[RoutineTestViewModel::class.java].test.close()
        super.onCancel(dialog)
    }

    private fun render(root: View, test: RoutineTest, v: TestView) {
        val c = root.context
        val locale = UsefulBits.getDisplayLocale(c)
        val texts = RoutineEditorStrings.texts(c, locale)

        val status = when {
            v.phase == TestPhase.INTERRUPTED -> getString(R.string.routine_test_interrupted)
            v.stopping -> getString(R.string.routine_test_stopping)
            v.phase == TestPhase.RUNNING -> getString(R.string.routine_test_running)
            v.block == TestBlock.DURING -> getString(R.string.routine_test_blocked_during)
            v.phase == TestPhase.FINISHED -> getString(R.string.routine_test_done)
            v.reading && v.block == null -> getString(R.string.routine_test_reading)
            v.busy -> getString(R.string.routine_test_busy)
            v.block == TestBlock.AT_START -> getString(R.string.routine_test_blocked_start)
            else -> null
        }
        val statusView = root.findViewById<TextView>(R.id.test_status)
        if (statusView.text.toString() != status.orEmpty()) statusView.text = status
        statusView.visibility = if (status == null) View.GONE else View.VISIBLE

        val ready = v.phase == TestPhase.READY
        show(root, R.id.test_event_title, v.choices.size > 1)
        val events = root.findViewById<RadioGroup>(R.id.test_events)
        show(root, R.id.test_events, v.choices.size > 1)
        if (events.childCount != v.choices.size) {
            events.setOnCheckedChangeListener(null)
            events.removeAllViews()
            v.choices.forEachIndexed { i, choice ->
                events.addView(MaterialRadioButton(c).apply {
                    id = View.generateViewId()
                    tag = i
                    text = RoutineEditorStrings.event(c, choice.event)
                    minHeight = (48 * resources.displayMetrics.density).toInt()
                })
            }
        }
        for (i in 0 until events.childCount) events.getChildAt(i).isEnabled = ready
        events.setOnCheckedChangeListener(null)
        events.getChildAt(v.chosen)?.let { events.check(it.id) }
        events.setOnCheckedChangeListener { group, id ->
            (group.findViewById<View>(id)?.tag as? Int)?.let { test.choose(it) }
        }

        show(root, R.id.test_checks_title, v.phase != TestPhase.INTERRUPTED)
        show(root, R.id.test_no_checks, v.phase != TestPhase.INTERRUPTED && v.checks.isEmpty())
        rows(root.findViewById(R.id.test_checks), v.checks.map { line ->
            val status = getString(
                when (line.status) {
                    CheckStatus.PASSES -> R.string.routine_test_pass
                    CheckStatus.BLOCKS -> R.string.routine_test_block
                    CheckStatus.UNREADABLE -> R.string.routine_test_unreadable
                    CheckStatus.NOT_CHECKED -> R.string.routine_test_not_checked
                    CheckStatus.READING -> R.string.routine_test_reading
                }
            )
            val value = line.reading?.value
            val sensor = line.check as? RoutineCheck.SensorRange
            RoutineEditorStrings.check(c, line.check, texts, locale) to
                if (value == null || sensor == null) status
                else getString(
                    R.string.routine_test_value, status, texts.amount(value, line.reading.unit),
                    needs(sensor, texts, line.reading.unit),
                )
        })
        show(root, R.id.test_actions_title, v.actions.isNotEmpty())
        rows(root.findViewById(R.id.test_actions), v.actions.map { line ->
            texts.action(line.action) to when (v.phase) {
                TestPhase.RUNNING -> line.result?.let { result(it) } ?: getString(R.string.routine_test_waiting)
                TestPhase.FINISHED -> line.result?.let { result(it) } ?: getString(R.string.routine_test_not_started)
                TestPhase.READY, TestPhase.INTERRUPTED -> null
            }
        }, v.actions.map { it.action.swatch })

        val run = root.findViewById<MaterialButton>(R.id.test_run)
        run.visibility = if (ready) View.VISIBLE else View.GONE
        run.isEnabled = v.canRun
        run.setText(if (v.anyway) R.string.routine_test_run_anyway else R.string.routine_test_run)
        show(root, R.id.test_close_note, v.phase == TestPhase.RUNNING && !v.stopping)
    }

    private fun needs(check: RoutineCheck.SensorRange, texts: RoutineEditorTexts, unit: String?): String {
        val min = check.min?.let { texts.amount(it, unit) }
        val max = check.max?.let { texts.amount(it, unit) }
        return when {
            min != null && max != null -> getString(R.string.routine_range_between, min, max)
            min != null -> getString(R.string.routine_range_min, min)
            else -> getString(R.string.routine_range_max, max.orEmpty())
        }
    }

    private fun show(root: View, id: Int, shown: Boolean) {
        root.findViewById<View>(id).visibility = if (shown) View.VISIBLE else View.GONE
    }

    /** One row per title and state; a row that changes is read out. */
    private fun rows(group: LinearLayout, lines: List<Pair<String, String?>>, swatches: List<ColorValue?> = emptyList()) {
        while (group.childCount > lines.size) group.removeViewAt(group.childCount - 1)
        val inflater = LayoutInflater.from(group.context)
        lines.forEachIndexed { i, (title, state) ->
            val row = group.getChildAt(i) ?: inflater.inflate(R.layout.item_routine_editor_row, group, false).also {
                it.findViewById<View>(R.id.row_more).visibility = View.GONE
                it.findViewById<View>(R.id.row_sub).visibility = View.GONE
                it.findViewById<View>(R.id.row_error).visibility = View.GONE
                val body = it.findViewById<View>(R.id.row_text)
                body.isClickable = false
                body.background = null
                ViewCompat.setAccessibilityLiveRegion(body, ViewCompat.ACCESSIBILITY_LIVE_REGION_POLITE)
                group.addView(it)
            }
            showSwatch(row, swatches.getOrNull(i))
            val name = row.findViewById<TextView>(R.id.row_title)
            if (name.text.toString() != title) name.text = title
            val note = row.findViewById<TextView>(R.id.row_note)
            if (note.text.toString() != state.orEmpty()) note.text = state
            note.visibility = if (state == null) View.GONE else View.VISIBLE
        }
    }

    private fun result(record: ActionRecord): String = when (record.status) {
        ActionStatus.SENT -> getString(R.string.routine_test_sent)
        ActionStatus.ALREADY -> getString(R.string.routine_test_already)
        ActionStatus.REFUSED -> {
            val reason = RoutineRefusal.values().firstOrNull { it.name == record.reason }
            val why = reason?.let { RoutineEditorStrings.refusal(requireContext(), it) } ?: record.reason
            why?.let { getString(R.string.routine_test_refused_why, it) } ?: getString(R.string.routine_test_refused)
        }
        ActionStatus.NO_ANSWER -> getString(R.string.routine_test_no_answer)
        ActionStatus.SERVER_MISSING -> getString(R.string.routine_server_missing)
        ActionStatus.NOT_STARTED -> getString(R.string.routine_test_not_started)
    }

    companion object {
        const val TAG = "routine_test"
    }
}
