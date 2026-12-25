package nl.hnogames.domoticz.ui.servers

import android.os.Bundle
import android.view.MenuItem
import androidx.appcompat.widget.Toolbar
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.app.AppCompatAssistActivity
import nl.hnogames.domoticz.utils.SharedPrefUtil
import nl.hnogames.domoticz.utils.UsefulBits

/** Hosts [ServersFragment], the server list. */
class ServersActivity : AppCompatAssistActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        val prefs = SharedPrefUtil(this)
        if (!UsefulBits.isEmpty(prefs.displayLanguage)) UsefulBits.setDisplayLanguage(this, prefs.displayLanguage)
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_servers)
        setSupportActionBar(findViewById<Toolbar>(R.id.toolbar))
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        setTitle(R.string.server_list_title)
        if (supportFragmentManager.findFragmentById(R.id.servers_container) == null) {
            supportFragmentManager.beginTransaction()
                .replace(R.id.servers_container, ServersFragment())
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
}
