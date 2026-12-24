package nl.hnogames.domoticz.ui.triggers.routine

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.MenuItem
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.widget.Toolbar
import androidx.core.view.ViewCompat
import androidx.lifecycle.ViewModelProvider
import com.google.android.material.button.MaterialButton
import com.google.android.material.checkbox.MaterialCheckBox
import com.google.android.material.snackbar.Snackbar
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.app.AppCompatAssistActivity
import nl.hnogames.domoticz.billing.EntitlementRepository
import nl.hnogames.domoticz.triggers.routine.RoutineReason
import nl.hnogames.domoticz.triggers.routine.RoutineWrite
import nl.hnogames.domoticz.ui.triggers.RoutineConfirmDialog
import nl.hnogames.domoticz.ui.triggers.RoutineTexts
import nl.hnogames.domoticz.ui.triggers.RoutineTriggerLine
import nl.hnogames.domoticz.ui.triggers.TriggerHubEntry
import nl.hnogames.domoticz.utils.SharedPrefUtil
import nl.hnogames.domoticz.utils.UsefulBits
import nl.hnogames.domoticz.widgets.WidgetEntitlement

/**
 * The routines that are off until the user looked at them. Ordinary ones are chosen and switched on together; the others
 * one by one. Premium only, gated as the trigger hub ([TriggerHubEntry]).
 */
class RoutineReviewActivity : AppCompatAssistActivity() {
    /** The premium answer is awaited, so a recreated activity is not one that was already let in. */
    private var checking = false
    private var model: RoutineReviewViewModel? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        val prefs = SharedPrefUtil(this)
        if (!UsefulBits.isEmpty(prefs.displayLanguage)) UsefulBits.setDisplayLanguage(this, prefs.displayLanguage)
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_routine_review)
        setSupportActionBar(findViewById<Toolbar>(R.id.toolbar))
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        setTitle(R.string.routine_review_title)
        RoutineConfirmDialog.listen(supportFragmentManager, this) { action, payload ->
            if (action == ACTION_CONFIRM) {
                model?.let { told(listOf(it.confirm(payload.substringBefore('\n'), payload.substringAfter('\n')))) }
            }
        }
        val loading = findViewById<View>(R.id.routine_review_loading)
        TriggerHubEntry.open(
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
                Toast.makeText(this, getString(R.string.triggers_title) + " " + getString(R.string.premium_feature), Toast.LENGTH_LONG).show()
                finish()
            },
        )
    }

    private fun showReview() {
        val review = ViewModelProvider(this)[RoutineReviewViewModel::class.java]
        model = review
        review.items.observe(this) { render(review, it) }
        review.load()
    }

    override fun onResume() {
        super.onResume()
        // a routine may have been edited in the meantime
        model?.load()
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
        val list = findViewById<LinearLayout>(R.id.routine_review_list)
        list.removeAllViews()
        findViewById<View>(R.id.routine_review_empty).visibility = if (items.isEmpty()) View.VISIBLE else View.GONE

        val ordinary = items.filter { it.group == ReviewGroup.ORDINARY }
        if (ordinary.isNotEmpty()) {
            header(list, R.string.routine_review_ordinary)
            val chosen = review.selected().map { it.routine.id }.toSet()
            ordinary.forEach { item -> row(list, review, item, item.routine.id in chosen) }
        }
        section(list, review, items, R.string.routine_review_single, ReviewGroup.SINGLE)
        section(list, review, items, R.string.routine_review_reading, ReviewGroup.READING)
        section(list, review, items, R.string.routine_review_unreadable, ReviewGroup.UNREADABLE)
        section(list, review, items, R.string.routine_review_phrase, ReviewGroup.PHRASE)

        val bar = findViewById<View>(R.id.routine_review_bar)
        bar.visibility = if (ordinary.isEmpty()) View.GONE else View.VISIBLE
        findViewById<View>(R.id.routine_review_all).setOnClickListener { review.selectAll() }
        findViewById<View>(R.id.routine_review_confirm).apply {
            isEnabled = review.selected().isNotEmpty()
            setOnClickListener { told(review.confirmSelected()) }
        }
    }

    private fun section(
        list: LinearLayout, review: RoutineReviewViewModel, items: List<ReviewItem>, title: Int, group: ReviewGroup,
    ) {
        val mine = items.filter { it.group == group }
        if (mine.isEmpty()) return
        header(list, title)
        mine.forEach { row(list, review, it, false) }
    }

    private fun header(list: LinearLayout, title: Int) {
        val view = layoutInflater.inflate(R.layout.item_routine_review_header, list, false) as TextView
        view.setText(title)
        ViewCompat.setAccessibilityHeading(view, true)
        list.addView(view)
    }

    private fun row(list: LinearLayout, review: RoutineReviewViewModel, item: ReviewItem, chosen: Boolean) {
        val view = layoutInflater.inflate(R.layout.item_routine_review, list, false)
        val routine = item.routine
        val name = RoutineTexts.name(this, routine.name)
        val check = view.findViewById<MaterialCheckBox>(R.id.review_check)
        val title = view.findViewById<TextView>(R.id.review_title)
        val button = view.findViewById<MaterialButton>(R.id.review_button)
        val selectable = item.group == ReviewGroup.ORDINARY
        check.visibility = if (selectable) View.VISIBLE else View.GONE
        title.visibility = if (selectable) View.GONE else View.VISIBLE
        check.text = name
        title.text = name
        // the state is the model's, also after a new process
        check.isSaveEnabled = false
        check.isChecked = chosen
        check.setOnCheckedChangeListener { _, on -> review.choose(item, on) }
        view.findViewById<TextView>(R.id.review_body).text = body(review, item)

        fun action(label: Int, run: () -> Unit) {
            button.visibility = View.VISIBLE
            button.setText(label)
            button.contentDescription = getString(label) + ": " + name
            button.setOnClickListener { run() }
        }
        button.visibility = View.GONE
        val open = { startActivity(RoutineEditorActivity.intent(this, routine.id)) }
        when (item.group) {
            ReviewGroup.SINGLE -> action(R.string.routine_review_turn_on) { ask(review, item) }
            ReviewGroup.UNREADABLE -> {
                action(R.string.retry) { review.load(retry = true) }
                view.setOnClickListener { open() }
            }
            ReviewGroup.PHRASE -> action(R.string.routine_review_open, open)
            else -> Unit
        }
        list.addView(view)
    }

    private fun body(review: RoutineReviewViewModel, item: ReviewItem): String {
        val routine = item.routine
        val lines = ArrayList<String>()
        RoutineReviewModel.starters(routine).forEach { (trigger, events) ->
            val name = review.triggerName(trigger.kind, trigger.source) ?: trigger.name.orEmpty()
            lines.add(RoutineTexts.whenLine(this, RoutineTriggerLine(trigger.kind, name, events)))
        }
        routine.actions.forEach { lines.add(RoutineTexts.action(this, it)) }
        lines.add(RoutineTexts.onlyIf(this, routine.checks))
        if (item.codeMissing) lines.add(getString(R.string.routine_review_code_missing))
        // why it is off, such as a tag another routine already starts on
        RoutineReason.of(routine, emptyList())?.let { lines.add(RoutineTexts.reason(this, it)) }
        if (item.group == ReviewGroup.PHRASE) lines.add(getString(R.string.routine_phrase_taken))
        return lines.joinToString("\n")
    }

    /** The same question as the switch of the hub. */
    private fun ask(review: RoutineReviewViewModel, item: ReviewItem) {
        val routine = item.routine
        val summary = GuardSummary.of(
            routine, routine.actions.filter { it.unconfirmed }.ifEmpty { routine.actions }, review::triggerName,
        ).copy(unchecked = !item.guarded)
        RoutineConfirmDialog.show(
            supportFragmentManager, ACTION_CONFIRM, routine.id + "\n" + item.baseline,
            getString(RoutineGuardTexts.title(summary)), RoutineGuardTexts.message(this, summary),
            getString(R.string.routine_guard_allow), freshOnly = true,
        )
    }

    private fun told(results: List<RoutineWrite>) {
        val failed = results.firstOrNull { it != RoutineWrite.OK } ?: return
        val why = if (failed == RoutineWrite.PHRASE_TAKEN) R.string.routine_phrase_taken
        else R.string.routine_not_saved
        Snackbar.make(findViewById(R.id.coordinatorLayout), why, Snackbar.LENGTH_LONG).show()
    }

    companion object {
        private const val STATE_CHECKING = "checking_premium"
        private const val ACTION_CONFIRM = "review_confirm"

        @JvmStatic
        fun intent(context: Context): Intent = Intent(context, RoutineReviewActivity::class.java)
    }
}
