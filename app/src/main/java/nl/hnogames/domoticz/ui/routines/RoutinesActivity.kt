package nl.hnogames.domoticz.ui.routines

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
import com.google.android.material.button.MaterialButton
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.ui.servers.ServersActivity
import nl.hnogames.domoticz.app.AppCompatAssistActivity
import nl.hnogames.domoticz.billing.EntitlementRepository
import nl.hnogames.domoticz.routines.StarterKind
import nl.hnogames.domoticz.routines.engine.RoutineLapsed
import nl.hnogames.domoticz.routines.engine.RoutineList
import nl.hnogames.domoticz.routines.engine.RoutineSideEffects
import nl.hnogames.domoticz.routines.engine.RoutineStore
import nl.hnogames.domoticz.routines.engine.RoutineUpgrade
import nl.hnogames.domoticz.routines.engine.RoutineWrite
import nl.hnogames.domoticz.routines.engine.UpgradeDiscard
import nl.hnogames.domoticz.routines.engine.text
import nl.hnogames.domoticz.utils.SharedPrefUtil
import nl.hnogames.domoticz.utils.UsefulBits
import nl.hnogames.domoticz.widgets.WidgetEntitlement

/** When a tap on a routine notification may open the Routines screen: once, and never past the app lock. */
object RoutinesOpenGate {
    /** [asked] by the notification's intent; one that is started again from the recents does not count. */
    @JvmStatic
    fun fromIntent(asked: Boolean, flags: Int): Boolean = asked && flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0

    @JvmStatic
    fun open(pending: Boolean, finishing: Boolean, destroyed: Boolean, authPending: Boolean): Boolean =
        pending && !finishing && !destroyed && !authPending
}

/** Who may open the hub. */
object RoutinesEntry {
    /**
     * [restored]: the activity is recreated (rotation, process death). The premium flag lives in memory and stays false until the store
     * answers, so a recreated hub is never thrown out; only a fresh start is gated.
     */
    fun allowed(premium: Boolean, restored: Boolean): Boolean = premium || restored

    /** While routines are paused the hub also opens without premium when there is something in it. */
    fun pausedHub(paused: Boolean, list: RoutineList): Boolean =
        paused && (list is RoutineList.Unreadable || (list as? RoutineList.Ok)?.entries?.isNotEmpty() == true)

    @JvmStatic
    fun pausedHub(context: Context): Boolean =
        pausedHub(EntitlementRepository.isPaused(), RoutineStore.of(context).list())

    /**
     * Whether a rejected screen tells how the conversion went instead: it was opened by a notification about that (the
     * triggers may be converted by now), it showed it before, or the lists are not converted.
     */
    fun statusInstead(fromNotice: Boolean, wasStatus: Boolean, stuck: () -> Boolean): Boolean =
        fromNotice || wasStatus || stuck()

    /**
     * Applies [allowed], but only rejects after the store has had its say: a process that was just started does not
     * know yet. [ask] calls its argument once, when there is an answer or the wait is over; [waiting] runs before it.
     */
    fun open(
        premium: () -> Boolean, restored: Boolean, ask: (() -> Unit) -> Unit,
        waiting: () -> Unit, show: () -> Unit, reject: () -> Unit,
    ) {
        if (allowed(premium(), restored)) {
            show()
            return
        }
        waiting()
        ask { if (allowed(premium(), restored)) show() else reject() }
    }
}

/**
 * Hosts [RoutineHubFragment]. The optional extra [EXTRA_FILTER] (a [StarterKind] name) opens the hub filtered to that kind.
 * Premium only, or paused routines to look at: else a fresh start without premium shows a message and closes. While the trigger lists cannot be moved to
 * routines it shows only why, and the way out, instead.
 */
class RoutinesActivity : AppCompatAssistActivity() {
    /** The premium answer is awaited, so a recreated activity is not one that was already let in. */
    private var checking = false

    /** Without premium: the screen only says why the triggers are not moved yet. */
    private var status = false
    private var wasStatus = false

    override fun onCreate(savedInstanceState: Bundle?) {
        val prefs = SharedPrefUtil(this)
        if (!UsefulBits.isEmpty(prefs.displayLanguage)) UsefulBits.setDisplayLanguage(this, prefs.displayLanguage)
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_routines)
        setSupportActionBar(findViewById<Toolbar>(R.id.toolbar))
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        setTitle(R.string.routines_title)
        wasStatus = savedInstanceState?.getBoolean(STATE_STATUS) == true
        RoutineConfirmDialog.listen(supportFragmentManager, this) { action, _ ->
            when (action) {
                ACTION_DISCARD -> discard()
                ACTION_DISCARD_OLD -> discardOld()
            }
        }
        val loading = findViewById<View>(R.id.routines_loading)
        RoutinesEntry.open(
            premium = { EntitlementRepository.isPremium() || RoutinesEntry.pausedHub(this) },
            restored = savedInstanceState != null && !savedInstanceState.getBoolean(STATE_CHECKING),
            ask = { answered -> WidgetEntitlement.resolveRepository { runOnUiThread { if (!isDestroyed && !isFinishing) answered() } } },
            waiting = {
                checking = true
                loading.visibility = View.VISIBLE
            },
            show = {
                checking = false
                loading.visibility = View.GONE
                showHub()
            },
            reject = {
                val fromNotice = intent.getBooleanExtra(EXTRA_FROM_NOTICE, false)
                if (RoutinesEntry.statusInstead(fromNotice, wasStatus) { upgradeNotice() != null }) {
                    // [checking] stays set, so a recreated screen asks about premium again
                    loading.visibility = View.GONE
                    status = true
                    showStatus()
                } else {
                    AppMessages.show(this, AppMessage(getString(R.string.routines_title) + " " + getString(R.string.premium_feature),
                        MessageKind.INFO, true, fixed = true))
                    finish()
                }
            },
        )
    }

    override fun onResume() {
        super.onResume()
        // back from the server settings
        if (status) showStatus()
    }

    /** Tries the conversion; null when the lists are converted, or are not to be. */
    private fun upgradeNotice(): RoutineNotice? =
        RoutineNotice.of(emptyList(), emptyList(), RoutineUpgrade.ensure(applicationContext)).firstOrNull()

    private fun showStatus() {
        val notice = upgradeNotice()
        val routines = RoutineStore.of(this)
        val area = findViewById<LinearLayout>(R.id.routines_status_area)
        findViewById<View>(R.id.routines_status).visibility = View.VISIBLE
        area.removeAllViews()
        fun add(message: CharSequence, label: Int? = null, run: () -> Unit = {}) {
            val item = layoutInflater.inflate(R.layout.item_starter_banner, area, false)
            item.findViewById<TextView>(R.id.banner_text).text = message
            item.findViewById<MaterialButton>(R.id.banner_fix).apply {
                if (label == null) visibility = View.GONE
                else {
                    setText(label)
                    setOnClickListener { run() }
                }
            }
            area.addView(item)
        }
        val text = getString(
            when (notice) {
                is RoutineNotice.Waiting -> notice.reason.text
                RoutineNotice.Failed -> R.string.routine_upgrade_failed
                else -> R.string.routine_upgrade_done
            }
        )
        when (RoutineNotice.statusAction(notice, routines.list() is RoutineList.Unreadable)) {
            StatusAction.NONE -> add(text)
            StatusAction.SERVER_SETTINGS -> add(text, R.string.perm_sys_open_settings) {
                startActivity(Intent(this, ServersActivity::class.java))
            }
            StatusAction.RETRY -> add(text, R.string.routine_upgrade_retry) {
                RoutineUpgrade.retry(applicationContext)
                showStatus()
            }
            StatusAction.REMOVE_DAMAGED -> add(text, R.string.routine_repair_remove) {
                RoutineConfirmDialog.show(
                    supportFragmentManager, ACTION_DISCARD, "", getString(R.string.routine_repair_remove),
                    getString(R.string.routine_repair_remove_message), getString(R.string.routine_repair_remove),
                )
            }
        }
        if (notice == RoutineNotice.Failed && RoutineUpgrade.canDiscard()) {
            add(getString(R.string.routine_upgrade_discard_offer), R.string.routine_upgrade_discard) {
                RoutineConfirmDialog.show(
                    supportFragmentManager, ACTION_DISCARD_OLD, "", getString(R.string.routine_upgrade_discard),
                    getString(R.string.routine_upgrade_discard_message), getString(R.string.routine_upgrade_discard),
                    freshOnly = true,
                )
            }
        }
        // a screen without premium shows nothing else, so what waits there is said here
        val waiting = if (notice == null) RoutineLapsed.count(routines.ready(), routines.repairs()) else 0
        if (waiting > 0) add(resources.getQuantityString(R.plurals.routine_lapsed, waiting, waiting))
    }

    private fun discardOld() {
        val result = RoutineSideEffects.of(this).around { RoutineUpgrade.discard(this) }
        // the screen itself tells that they are converted, or what the conversion waits for
        showStatus()
        if (result == UpgradeDiscard.NOT_SAVED) {
            tellNotSaved()
        }
    }

    private fun discard() {
        val result = RoutineSideEffects.of(this).around { RoutineStore.of(this).discardUnreadable() }
        showStatus()
        if (result != RoutineWrite.OK) {
            tellNotSaved()
        }
    }

    private fun tellNotSaved() = AppMessages.show(
        this, AppMessage(getString(R.string.routine_not_saved), MessageKind.ERROR, true),
        findViewById(R.id.coordinatorLayout),
    )

    /** Adds the hub unless the fragment manager already restored it. */
    private fun showHub() {
        if (supportFragmentManager.findFragmentById(R.id.routines_container) != null) return
        supportFragmentManager.beginTransaction()
            .replace(
                R.id.routines_container,
                RoutineHubFragment.newInstance(intent.getStringExtra(EXTRA_FILTER)),
            )
            // the answer may come while stopped; a recreated activity then asks again
            .commitAllowingStateLoss()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(STATE_CHECKING, checking)
        outState.putBoolean(STATE_STATUS, status || wasStatus)
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == android.R.id.home) {
            finish()
            return true
        }
        return super.onOptionsItemSelected(item)
    }

    companion object {
        private const val STATE_CHECKING = "checking_premium"
        private const val STATE_STATUS = "upgrade_status"
        private const val ACTION_DISCARD = "status_discard"
        private const val ACTION_DISCARD_OLD = "status_discard_old"

        /** Set when a notification about the conversion opened the screen. */
        const val EXTRA_FROM_NOTICE = "from_conversion_notice"
        const val EXTRA_FILTER = "filter"

        /** An intent that opens the hub, filtered to [filter] when given. */
        @JvmStatic
        @JvmOverloads
        fun intent(context: Context, filter: StarterKind? = null): Intent =
            Intent(context, RoutinesActivity::class.java).apply { if (filter != null) putExtra(EXTRA_FILTER, filter.name) }
    }
}
