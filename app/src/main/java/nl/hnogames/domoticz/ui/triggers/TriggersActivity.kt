package nl.hnogames.domoticz.ui.triggers

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.MenuItem
import android.widget.Toast
import androidx.appcompat.widget.Toolbar
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.app.AppCompatAssistActivity
import nl.hnogames.domoticz.billing.EntitlementRepository
import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.utils.SharedPrefUtil
import nl.hnogames.domoticz.utils.UsefulBits

/** Who may open the hub. */
object TriggerHubEntry {
    /**
     * [restored]: the activity is recreated (rotation, process death). The premium flag lives in memory and stays false until the store
     * answers, so a recreated hub is never thrown out; only a fresh start is gated.
     */
    fun allowed(premium: Boolean, restored: Boolean): Boolean = premium || restored
}

/**
 * Hosts [TriggerHubFragment]. The optional extra [EXTRA_FILTER] (a [TriggerKind] name) opens the hub filtered to that kind.
 * The extra [EXTRA_ADD_QR] (a scanned QR code as hex) opens the hub on the QR kind with the add flow at the action step.
 * Premium only: a fresh start without premium shows a message and closes.
 */
class TriggersActivity : AppCompatAssistActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        val prefs = SharedPrefUtil(this)
        if (!UsefulBits.isEmpty(prefs.displayLanguage)) UsefulBits.setDisplayLanguage(this, prefs.displayLanguage)
        super.onCreate(savedInstanceState)
        if (!TriggerHubEntry.allowed(EntitlementRepository.isPremium(), savedInstanceState != null)) {
            Toast.makeText(this, getString(R.string.triggers_title) + " " + getString(R.string.premium_feature), Toast.LENGTH_LONG).show()
            finish()
            return
        }
        setContentView(R.layout.activity_triggers)
        setSupportActionBar(findViewById<Toolbar>(R.id.toolbar))
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        setTitle(R.string.triggers_title)
        if (savedInstanceState == null) {
            supportFragmentManager.beginTransaction()
                .replace(
                    R.id.trigger_container,
                    intent.getStringExtra(EXTRA_ADD_QR)?.let { TriggerHubFragment.newInstance(TriggerKind.QR.name, it) }
                        ?: TriggerHubFragment.newInstance(intent.getStringExtra(EXTRA_FILTER)),
                )
                .commit()
        }
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == android.R.id.home) {
            finish()
            return true
        }
        return super.onOptionsItemSelected(item)
    }

    companion object {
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
