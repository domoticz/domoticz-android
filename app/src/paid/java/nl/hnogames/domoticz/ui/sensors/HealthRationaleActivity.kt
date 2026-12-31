package nl.hnogames.domoticz.ui.sensors

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import androidx.appcompat.widget.Toolbar
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.app.AppCompatAssistActivity
import nl.hnogames.domoticz.security.NotTheApp
import nl.hnogames.domoticz.utils.SharedPrefUtil
import nl.hnogames.domoticz.utils.UsefulBits

/**
 * Why the app reads health data, as Health Connect asks for. It is open to the system, so it shows fixed text only,
 * reads nothing from its intent and leads nowhere into the app, which may be locked.
 */
class HealthRationaleActivity : AppCompatAssistActivity(), NotTheApp {
    override fun onCreate(savedInstanceState: Bundle?) {
        val prefs = SharedPrefUtil(this)
        if (!UsefulBits.isEmpty(prefs.displayLanguage)) UsefulBits.setDisplayLanguage(this, prefs.displayLanguage)
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_health_rationale)
        setSupportActionBar(findViewById<Toolbar>(R.id.toolbar))
        setTitle(R.string.health_rationale_title)
        findViewById<View>(R.id.policy).setOnClickListener {
            try {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(POLICY)))
            } catch (e: ActivityNotFoundException) {
                // a device without a browser
            }
        }
    }

    private companion object {
        const val POLICY = "https://hnogames.nl/domoticz_policy.html"
    }
}
