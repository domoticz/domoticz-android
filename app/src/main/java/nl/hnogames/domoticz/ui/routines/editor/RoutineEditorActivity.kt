package nl.hnogames.domoticz.ui.routines.editor

import nl.hnogames.domoticz.ui.message.AppMessage
import nl.hnogames.domoticz.ui.message.AppMessages
import nl.hnogames.domoticz.ui.message.MessageKind
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.MenuItem
import android.view.View
import androidx.appcompat.widget.Toolbar
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.app.AppCompatAssistActivity
import nl.hnogames.domoticz.billing.EntitlementRepository
import nl.hnogames.domoticz.routines.StarterKind
import nl.hnogames.domoticz.ui.routines.RoutinesEntry
import nl.hnogames.domoticz.utils.SharedPrefUtil
import nl.hnogames.domoticz.utils.UsefulBits
import nl.hnogames.domoticz.widgets.WidgetEntitlement

/**
 * Hosts [RoutineEditorFragment]. The optional extra [EXTRA_ID] edits that routine; without it a new one is made.
 * Premium only, gated as the routine hub ([RoutinesEntry]).
 */
class RoutineEditorActivity : AppCompatAssistActivity() {
    /** The premium answer is awaited, so a recreated activity is not one that was already let in. */
    private var checking = false

    override fun onCreate(savedInstanceState: Bundle?) {
        val prefs = SharedPrefUtil(this)
        if (!UsefulBits.isEmpty(prefs.displayLanguage)) UsefulBits.setDisplayLanguage(this, prefs.displayLanguage)
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_routine_editor)
        setSupportActionBar(findViewById<Toolbar>(R.id.toolbar))
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.setHomeAsUpIndicator(R.drawable.ic_close)
        supportActionBar?.setHomeActionContentDescription(R.string.routine_close)
        setTitle(R.string.routine_edit_title)
        val loading = findViewById<View>(R.id.routine_editor_loading)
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
                showEditor()
            },
            reject = {
                AppMessages.show(this, AppMessage(getString(R.string.routines_title) + " " + getString(R.string.premium_feature),
                        MessageKind.INFO, true, fixed = true))
                finish()
            },
        )
    }

    /** Adds the editor unless the fragment manager already restored it. */
    private fun showEditor() {
        if (supportFragmentManager.findFragmentById(R.id.routine_editor_container) != null) return
        supportFragmentManager.beginTransaction()
            .replace(R.id.routine_editor_container, RoutineEditorFragment.newInstance(
                intent.getStringExtra(EXTRA_ID), intent.getStringExtra(EXTRA_SCANNED_KIND), intent.getStringExtra(EXTRA_SCANNED),
            ))
            // the answer may come while stopped; a recreated activity then asks again
            .commitAllowingStateLoss()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(STATE_CHECKING, checking)
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == android.R.id.home) {
            // the editor asks before unsaved changes are lost
            onBackPressedDispatcher.onBackPressed()
            return true
        }
        return super.onOptionsItemSelected(item)
    }

    companion object {
        private const val STATE_CHECKING = "checking_premium"
        private const val EXTRA_ID = "routine_id"

        private const val EXTRA_SCANNED_KIND = "scanned_kind"
        private const val EXTRA_SCANNED = "scanned"

        /** A new routine that starts on the QR code [hex], which no routine knows yet. */
        @JvmStatic
        fun intentAddQr(context: Context, hex: String): Intent = intentScanned(context, StarterKind.QR, hex)

        /** As [intentAddQr], for the NFC tag [tagId]. */
        @JvmStatic
        fun intentAddTag(context: Context, tagId: String): Intent = intentScanned(context, StarterKind.NFC, tagId)

        private fun intentScanned(context: Context, kind: StarterKind, source: String): Intent =
            intent(context).putExtra(EXTRA_SCANNED_KIND, kind.name).putExtra(EXTRA_SCANNED, source)

        fun intent(context: Context, routineId: String? = null): Intent =
            Intent(context, RoutineEditorActivity::class.java).apply { if (routineId != null) putExtra(EXTRA_ID, routineId) }
    }
}
