package nl.hnogames.domoticz.ui.triggers

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.MenuItem
import androidx.appcompat.widget.Toolbar
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.app.AppCompatAssistActivity
import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.utils.SharedPrefUtil
import nl.hnogames.domoticz.utils.UsefulBits

/**
 * Hosts [TriggerHubFragment]. The optional extra [EXTRA_FILTER] (a [TriggerKind] name) opens the hub filtered to that kind.
 */
class TriggersActivity : AppCompatAssistActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        val prefs = SharedPrefUtil(this)
        if (!UsefulBits.isEmpty(prefs.displayLanguage)) UsefulBits.setDisplayLanguage(this, prefs.displayLanguage)
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_triggers)
        setSupportActionBar(findViewById<Toolbar>(R.id.toolbar))
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        setTitle(R.string.triggers_title)
        if (savedInstanceState == null) {
            supportFragmentManager.beginTransaction()
                .replace(R.id.trigger_container, TriggerHubFragment.newInstance(intent.getStringExtra(EXTRA_FILTER)))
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

        /** An intent that opens the hub, filtered to [filter] when given. */
        @JvmStatic
        @JvmOverloads
        fun intent(context: Context, filter: TriggerKind? = null): Intent =
            Intent(context, TriggersActivity::class.java).apply { if (filter != null) putExtra(EXTRA_FILTER, filter.name) }
    }
}
