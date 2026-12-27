package nl.hnogames.domoticz.ui.routines.editor

import nl.hnogames.domoticz.ui.message.AppMessage
import nl.hnogames.domoticz.ui.message.AppMessages
import nl.hnogames.domoticz.ui.message.MessageKind
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.MenuItem
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.widget.Toolbar
import androidx.core.view.ViewCompat
import androidx.lifecycle.ViewModelProvider
import com.google.android.material.button.MaterialButton
import com.google.android.material.checkbox.MaterialCheckBox
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.app.AppCompatAssistActivity
import nl.hnogames.domoticz.billing.EntitlementRepository
import nl.hnogames.domoticz.routines.engine.RoutineReason
import nl.hnogames.domoticz.routines.engine.RoutineStore
import nl.hnogames.domoticz.routines.engine.RoutineWrite
import nl.hnogames.domoticz.ui.routines.RoutineConfirmDialog
import nl.hnogames.domoticz.ui.routines.RoutineTexts
import nl.hnogames.domoticz.ui.routines.RoutineStarterLine
import nl.hnogames.domoticz.ui.routines.RoutinesEntry
import nl.hnogames.domoticz.ui.routines.RoutinesActivity
import nl.hnogames.domoticz.utils.SharedPrefUtil
import nl.hnogames.domoticz.utils.UsefulBits
import nl.hnogames.domoticz.widgets.WidgetEntitlement

/**
 * The routines that are off until the user looked at them. Ordinary ones are chosen and switched on together; the others
 * one by one. Premium only, gated as the routine hub ([RoutinesEntry]).
 */
class RoutineReviewActivity : AppCompatAssistActivity() {
    /** The premium answer is awaited, so a recreated activity is not one that was already let in. */
    private var checking = false
    private var model: RoutineReviewViewModel? = null

    /** The headers and rows, kept so that a change updates them in place and focus stays where it is. */
    private val headers = HashMap<Int, View>()
    private val rows = HashMap<String, View>()

    override fun onCreate(savedInstanceState: Bundle?) {
        val prefs = SharedPrefUtil(this)
        if (!UsefulBits.isEmpty(prefs.displayLanguage)) UsefulBits.setDisplayLanguage(this, prefs.displayLanguage)
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_routine_review)
        setSupportActionBar(findViewById<Toolbar>(R.id.toolbar))
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        setTitle(R.string.routine_review_title)
        RoutineConfirmDialog.listen(supportFragmentManager, this) { action, payload ->
            val review = model ?: return@listen
            when (action) {
                ACTION_CONFIRM -> {
                    val id = payload.substringBefore('\n')
                    switched(mapOf(id to review.confirm(id, payload.substringAfter('\n'))))
                }
                ACTION_BULK -> switched(review.confirmAsked())
                ACTION_MASTER -> RoutineMasterAsk.tellNeeded(this, review.turnMastersOn(RoutineMasterAsk.kinds(payload)))
            }
        }
        val loading = findViewById<View>(R.id.routine_review_loading)
        RoutinesEntry.open(
            premium = EntitlementRepository::isPremium,
            restored = savedInstanceState != null && !savedInstanceState.getBoolean(STATE_CHECKING),
            ask = { answered -> WidgetEntitlement.resolveRepository { runOnUiThread { if (!isDestroyed && !isFinishing) answered() } } },
            waiting = {
                checking = true
                loading.visibility = View.VISIBLE
            },
            show = {
                checking = false
                loading.visibility = View.GONE
                showReview()
            },
            reject = {
                AppMessages.show(this, AppMessage(getString(R.string.routines_title) + " " + getString(R.string.premium_feature),
                        MessageKind.INFO, true, fixed = true))
                finish()
            },
        )
    }

    private fun showReview() {
        val review = ViewModelProvider(this)[RoutineReviewViewModel::class.java]
        model = review
        review.items.observe(this) { render(review, it) }
        review.load()
        askMasters()
    }

    override fun onResume() {
        super.onResume()
        // a routine may have been edited in the meantime
        model?.load()
        askMasters()
    }

    /** Asks what is still to be asked; what cannot be shown now stays with the model. */
    private fun askMasters() {
        val review = model ?: return
        if (isFinishing) return
        review.masterPending = RoutineMasterAsk.show(
            this, supportFragmentManager, ACTION_MASTER, review.masterPending, RoutineStore.of(this).ready(),
        )
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(STATE_CHECKING, checking)
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == android.R.id.home) {
            finish()
            return true
        }
        return super.onOptionsItemSelected(item)
    }

    private fun render(review: RoutineReviewViewModel, items: List<ReviewItem>) {
        findViewById<View>(R.id.routine_review_empty).visibility = if (items.isEmpty()) View.VISIBLE else View.GONE

        val chosen = review.selected().map { it.routine.id }.toSet()
        val wanted = ArrayList<View>()
        GROUPS.forEach { (group, title) ->
            val mine = items.filter { it.group == group }
            if (mine.isEmpty()) return@forEach
            wanted.add(headers.getOrPut(title) { header(title) })
            mine.forEach { item ->
                val view = rows.getOrPut(item.routine.id) { inflate(R.layout.item_routine_review) }
                bind(view, review, item, item.routine.id in chosen)
                wanted.add(view)
            }
        }
        show(findViewById(R.id.routine_review_list), wanted)

        val ordinary = items.any { it.group == ReviewGroup.ORDINARY }
        findViewById<View>(R.id.routine_review_bar).visibility = if (ordinary) View.VISIBLE else View.GONE
        findViewById<View>(R.id.routine_review_all).setOnClickListener { review.selectAll() }
        findViewById<View>(R.id.routine_review_confirm).apply {
            isEnabled = chosen.isNotEmpty()
            setOnClickListener { askSelected(review) }
        }
    }

    /** Makes [wanted] the children of [list]; one that stays where it is is not taken out. */
    private fun show(list: LinearLayout, wanted: List<View>) {
        for (i in list.childCount - 1 downTo 0) {
            if (list.getChildAt(i) !in wanted) list.removeViewAt(i)
        }
        val focused = list.findFocus()
        wanted.forEachIndexed { i, view ->
            if (list.getChildAt(i) !== view) {
                list.removeView(view)
                list.addView(view, i)
            }
        }
        if (focused != null && !focused.hasFocus()) focused.requestFocus()
    }

    private fun inflate(layout: Int): View =
        layoutInflater.inflate(layout, findViewById<LinearLayout>(R.id.routine_review_list), false)

    private fun header(title: Int): View {
        val view = inflate(R.layout.item_routine_review_header) as TextView
        view.setText(title)
        ViewCompat.setAccessibilityHeading(view, true)
        return view
    }

    private fun bind(view: View, review: RoutineReviewViewModel, item: ReviewItem, chosen: Boolean) {
        val routine = item.routine
        val name = RoutineTexts.name(this, routine.name)
        val check = view.findViewById<MaterialCheckBox>(R.id.review_check)
        val title = view.findViewById<TextView>(R.id.review_title)
        val button = view.findViewById<MaterialButton>(R.id.review_button)
        val selectable = item.group == ReviewGroup.ORDINARY
        check.visibility = if (selectable) View.VISIBLE else View.GONE
        title.visibility = if (selectable) View.GONE else View.VISIBLE
        set(check, name)
        set(title, name)
        // the state is the model's, also after a new process
        check.isSaveEnabled = false
        check.setOnCheckedChangeListener(null)
        check.isChecked = chosen
        check.setOnCheckedChangeListener { _, on -> review.choose(item, on) }
        set(view.findViewById(R.id.review_body), body(review, item))

        fun action(label: Int, run: () -> Unit) {
            button.visibility = View.VISIBLE
            set(button, getString(label))
            button.contentDescription = getString(label) + ": " + name
            button.setOnClickListener { run() }
        }
        val open = { startActivity(RoutineEditorActivity.intent(this, routine.id)) }
        view.setOnClickListener(null)
        view.isClickable = false
        when (item.group) {
            ReviewGroup.SINGLE, ReviewGroup.WAS_OFF -> action(R.string.routine_review_turn_on) { ask(review, item) }
            ReviewGroup.UNREADABLE -> {
                action(R.string.retry) { review.load(retry = true) }
                view.setOnClickListener { open() }
            }
            ReviewGroup.PHRASE -> action(R.string.routine_review_open, open)
            else -> button.visibility = View.GONE
        }
    }

    /** Text that stays the same is not set again, which a screen reader would announce. */
    private fun set(view: TextView, text: String) {
        if (view.text.toString() != text) view.text = text
    }

    /** All that a yes switches on. */
    private fun body(review: RoutineReviewViewModel, item: ReviewItem): String {
        val routine = item.routine
        val lines = ArrayList<String>()
        RoutineReviewModel.starters(routine).forEach { (starter, events) ->
            lines.add(RoutineTexts.whenLine(this, RoutineStarterLine(starter.kind, starter.name.orEmpty(), events)))
        }
        lines.addAll(RoutineGuardTexts.actions(this, routine.actions))
        lines.add(RoutineGuardTexts.conditions(this, routine.checks))
        lines.add(RoutineGuardTexts.server(this, routine.activeServer, routine.serverName))
        if (item.codeMissing) lines.add(getString(R.string.routine_review_code_missing))
        // why it is off, such as a tag another routine already starts on
        RoutineReason.of(routine, emptyList())?.let { lines.add(RoutineTexts.reason(this, it)) }
        if (item.group == ReviewGroup.PHRASE) lines.add(getString(R.string.routine_phrase_taken))
        return lines.joinToString("\n")
    }

    private fun askSelected(review: RoutineReviewViewModel) {
        val items = review.ask()
        if (items.isEmpty()) return
        val message = items.joinToString("\n\n") {
            RoutineTexts.name(this, it.routine.name) + "\n" + body(review, it)
        }
        RoutineConfirmDialog.show(
            supportFragmentManager, ACTION_BULK, "", getString(R.string.routine_review_bulk_title), message,
            getString(R.string.routine_review_confirm), freshOnly = true,
        )
    }

    /** The same question as the switch of the hub. */
    private fun ask(review: RoutineReviewViewModel, item: ReviewItem) {
        val routine = item.routine
        val summary = GuardSummary.of(
            routine, routine.actions.filter { it.unconfirmed }.ifEmpty { routine.actions }, { _, _ -> null },
        ).copy(unchecked = !item.guarded)
        RoutineConfirmDialog.show(
            supportFragmentManager, ACTION_CONFIRM, routine.id + "\n" + item.baseline,
            getString(RoutineGuardTexts.title(summary)), RoutineGuardTexts.message(this, summary),
            getString(R.string.routine_guard_allow), freshOnly = true,
        )
    }

    /** Says what failed, and asks about the master switches of what was switched on. */
    private fun switched(results: Map<String, RoutineWrite>) {
        told(results.values)
        val on = results.filterValues { it == RoutineWrite.OK }.keys
        if (on.isEmpty()) return
        val review = model ?: return
        review.masterPending = review.masterPending + on
        askMasters()
    }

    private fun told(results: Collection<RoutineWrite>) {
        val failed = results.firstOrNull { it != RoutineWrite.OK } ?: return
        val why = when (failed) {
            RoutineWrite.PHRASE_TAKEN -> R.string.routine_phrase_taken
            RoutineWrite.INVALID -> R.string.routine_review_changed
            RoutineWrite.OLD_TRIGGER -> R.string.routine_old_trigger_on
            else -> R.string.routine_not_saved
        }
        val view = findViewById<View>(R.id.coordinatorLayout)
        if (failed == RoutineWrite.OLD_TRIGGER) {
            AppMessages.offer(view, AppMessage(getString(why), MessageKind.ERROR, true,
                getString(R.string.routine_import_open_routines),
                Runnable { startActivity(RoutinesActivity.intent(this)) }))
        } else {
            AppMessages.show(this, AppMessage(getString(why), MessageKind.ERROR, true), view)
        }
    }

    companion object {
        private const val STATE_CHECKING = "checking_premium"
        private const val ACTION_CONFIRM = "review_confirm"
        private const val ACTION_BULK = "review_confirm_bulk"
        private const val ACTION_MASTER = "review_master"

        private val GROUPS = listOf(
            ReviewGroup.ORDINARY to R.string.routine_review_ordinary,
            ReviewGroup.SINGLE to R.string.routine_review_single,
            ReviewGroup.WAS_OFF to R.string.routine_review_was_off,
            ReviewGroup.READING to R.string.routine_review_reading,
            ReviewGroup.UNREADABLE to R.string.routine_review_unreadable,
            ReviewGroup.PHRASE to R.string.routine_review_phrase,
        )

        @JvmStatic
        fun intent(context: Context): Intent = Intent(context, RoutineReviewActivity::class.java)
    }
}
