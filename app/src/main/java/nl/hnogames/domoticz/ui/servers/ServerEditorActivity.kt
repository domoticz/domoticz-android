package nl.hnogames.domoticz.ui.servers

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.MenuItem
import androidx.appcompat.widget.Toolbar
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.app.AppCompatAssistActivity
import nl.hnogames.domoticz.utils.InsetsUtil
import nl.hnogames.domoticz.utils.SharedPrefUtil
import nl.hnogames.domoticz.utils.UsefulBits
import nl.hnogames.domoticzapi.Containers.ServerInfo

/** Hosts [ServerEditorFragment]. With [intent] for a stored server it edits that one, otherwise it adds one. */
class ServerEditorActivity : AppCompatAssistActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        val prefs = SharedPrefUtil(this)
        if (!UsefulBits.isEmpty(prefs.displayLanguage)) UsefulBits.setDisplayLanguage(this, prefs.displayLanguage)
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_server_editor)
        setSupportActionBar(findViewById<Toolbar>(R.id.toolbar))
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.setHomeAsUpIndicator(R.drawable.ic_close)
        supportActionBar?.setHomeActionContentDescription(R.string.server_editor_close)
        setTitle(if (intent.hasExtra(EXTRA_ID)) R.string.server_editor_title_edit else R.string.server_editor_title_add)
        if (supportFragmentManager.findFragmentById(R.id.server_editor_container) == null) {
            supportFragmentManager.beginTransaction()
                .replace(
                    R.id.server_editor_container,
                    ServerEditorFragment.newInstance(intent.getStringExtra(EXTRA_ID), intent.getStringExtra(EXTRA_NAME)),
                )
                .commit()
        }
    }

    override fun applyWindowInsets() {
        super.applyWindowInsets()
        // the form also has to stay above the keyboard
        InsetsUtil.padFormForIme(findViewById(R.id.server_editor_container))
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
        private const val EXTRA_ID = "server_id"
        private const val EXTRA_NAME = "server_name"

        fun intent(context: Context, server: ServerInfo? = null): Intent =
            Intent(context, ServerEditorActivity::class.java).apply {
                if (server != null) {
                    putExtra(EXTRA_ID, server.serverUniqueId)
                    putExtra(EXTRA_NAME, server.serverName)
                }
            }
    }
}
