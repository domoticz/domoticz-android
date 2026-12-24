package nl.hnogames.domoticz.ui.triggers

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.MenuItem
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.widget.Toolbar
import com.google.android.material.button.MaterialButton
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.ServerListSettingsActivity
import nl.hnogames.domoticz.app.AppCompatAssistActivity
import nl.hnogames.domoticz.billing.EntitlementRepository
import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.triggers.routine.RoutineList
import nl.hnogames.domoticz.triggers.routine.RoutineSideEffects
import nl.hnogames.domoticz.triggers.routine.RoutineStore
import nl.hnogames.domoticz.triggers.routine.RoutineUpgrade
import nl.hnogames.domoticz.triggers.routine.UpgradeWait
import nl.hnogames.domoticz.triggers.routine.text
import nl.hnogames.domoticz.ui.triggers.routine.RoutineStarters
import nl.hnogames.domoticz.utils.SharedPrefUtil
import nl.hnogames.domoticz.utils.UsefulBits
import nl.hnogames.domoticz.widgets.WidgetEntitlement

/** Who may open the hub. */
object TriggerHubEntry {
    /**
     * [restored]: the activity is recreated (rotation, process death). The premium flag lives in memory and stays false until the store
     * answers, so a recreated hub is never thrown out; only a fresh start is gated.
     */
    fun allowed(premium: Boolean, restored: Boolean): Boolean = premium || restored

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
 * Hosts [TriggerHubFragment]. The optional extra [EXTRA_FILTER] (a [TriggerKind] name) opens the hub filtered to that kind.
 * The extra [EXTRA_ADD_QR] (a scanned QR code as hex) opens the hub on the QR kind with the add flow at the action step.
 * Premium only: a fresh start without premium shows a message and closes. While the trigger lists cannot be moved to
 * routines it shows only why, and the way out, instead.
 */
class TriggersActivity : AppCompatAssistActivity() {
    /** The premium answer is awaited, so a recreated activity is not one that was already let in. */
    private var checking = false

    /** Without premium: the screen only says why the triggers are not moved yet. */
    private var status = false
    private var wasStatus = false

    override fun onCreate(savedInstanceState: Bundle?) {
        val prefs = SharedPrefUtil(this)
        if (!UsefulBits.isEmpty(prefs.displayLanguage)) UsefulBits.setDisplayLanguage(this, prefs.displayLanguage)
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_triggers)
        setSupportActionBar(findViewById<Toolbar>(R.id.toolbar))
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        setTitle(R.string.triggers_title)
        wasStatus = savedInstanceState?.getBoolean(STATE_STATUS) == true
        RoutineConfirmDialog.listen(supportFragmentManager, this) { action, _ -> if (action == ACTION_DISCARD) discard() }
        val loading = findViewById<View>(R.id.trigger_loading)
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
                showHub()
            },
            reject = {
                if (wasStatus || upgradeNotice() != null) {
                    // [checking] stays set, so a recreated screen asks about premium again
                    loading.visibility = View.GONE
                    status = true
                    showStatus()
                } else {
                    Toast.makeText(this, getString(R.string.triggers_title) + " " + getString(R.string.premium_feature), Toast.LENGTH_LONG).show()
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
        if (!RoutineStarters.OWN_STARTERS) null
        else RoutineNotice.of(emptyList(), emptyList(), RoutineUpgrade.ensure(applicationContext)).firstOrNull()

    private fun showStatus() {
        val notice = upgradeNotice()
        val area = findViewById<LinearLayout>(R.id.trigger_status_area)
        findViewById<View>(R.id.trigger_status).visibility = View.VISIBLE
        area.removeAllViews()
        val item = layoutInflater.inflate(R.layout.item_trigger_banner, area, false)
        val text = item.findViewById<TextView>(R.id.banner_text)
        val button = item.findViewById<MaterialButton>(R.id.banner_fix)
        button.visibility = View.GONE
        fun action(label: Int, run: () -> Unit) {
            button.visibility = View.VISIBLE
            button.setText(label)
            button.setOnClickListener { run() }
        }
        val retry = { action(R.string.routine_upgrade_retry) { showStatus() } }
        when (notice) {
            is RoutineNotice.Waiting -> {
                text.setText(notice.reason.text)
                when (notice.reason) {
                    UpgradeWait.NO_SERVER, UpgradeWait.SERVERS_UNREADABLE -> action(R.string.perm_sys_open_settings) {
                        startActivity(Intent(this, ServerListSettingsActivity::class.java))
                    }
                    UpgradeWait.ROUTINES_UNREADABLE ->
                        if (RoutineStore.of(this).list() !is RoutineList.Unreadable) retry()
                        else action(R.string.routine_repair_remove) {
                            RoutineConfirmDialog.show(
                                supportFragmentManager, ACTION_DISCARD, "", getString(R.string.routine_repair_remove),
                                getString(R.string.routine_repair_remove_message), getString(R.string.routine_repair_remove),
                            )
                        }
                    UpgradeWait.NEWER -> Unit
                }
            }
            RoutineNotice.Failed -> {
                text.setText(R.string.routine_upgrade_failed)
                retry()
            }
            else -> text.setText(R.string.routine_upgrade_done)
        }
        area.addView(item)
    }

    private fun discard() {
        RoutineSideEffects.of(this).around { RoutineStore.of(this).discardUnreadable() }
        showStatus()
    }

    /** Adds the hub unless the fragment manager already restored it. */
    private fun showHub() {
        if (supportFragmentManager.findFragmentById(R.id.trigger_container) != null) return
        supportFragmentManager.beginTransaction()
            .replace(
                R.id.trigger_container,
                intent.getStringExtra(EXTRA_ADD_QR)?.let { TriggerHubFragment.newInstance(TriggerKind.QR.name, it) }
                    ?: TriggerHubFragment.newInstance(intent.getStringExtra(EXTRA_FILTER)),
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
        const val EXTRA_FILTER = "filter"
        const val EXTRA_ADD_QR = "add_qr"

        /** An intent that opens the hub on the QR kind and starts adding the scanned code [hex]. */
        @JvmStatic
        fun intentAddQr(context: Context, hex: String): Intent =
            Intent(context, TriggersActivity::class.java).putExtra(EXTRA_ADD_QR, hex)

        /** An intent that opens the hub, filtered to [filter] when given. */
        @JvmStatic
        @JvmOverloads
        fun intent(context: Context, filter: TriggerKind? = null): Intent =
            Intent(context, TriggersActivity::class.java).apply { if (filter != null) putExtra(EXTRA_FILTER, filter.name) }
    }
}
