package nl.hnogames.domoticz.permissions

import nl.hnogames.domoticz.ui.message.AppMessage
import nl.hnogames.domoticz.ui.message.AppMessages
import nl.hnogames.domoticz.ui.message.MessageKind
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.theme.ThemeManager

/**
 * Transparent screen that only runs the permission flow (rationale sheet, system dialog, ...) for one
 * [Feature]. Used where there is no screen of our own to host it, e.g. Quick Settings tiles.
 */
class PermissionRequestActivity : AppCompatActivity() {
    private lateinit var manager: PermissionManager

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeManager.apply(this)
        theme.applyStyle(R.style.AppTheme_TranslucentOverlay, true)
        super.onCreate(savedInstanceState)
        manager = PermissionManager.forActivity(this) { feature, granted ->
            if (granted && intent.getBooleanExtra(EXTRA_FROM_TILE, false)) {
                AppMessages.show(this, AppMessage(getString(R.string.perm_granted_tap_tile, getString(PermissionGate.spec(feature).title)),
                    MessageKind.SUCCESS, true, fixed = true))
            }
            finish()
        }
        if (savedInstanceState == null) {
            val feature = intent.getStringExtra(EXTRA_FEATURE)?.let { runCatching { Feature.valueOf(it) }.getOrNull() }
            if (feature == null) finish() else manager.request(feature)
        }
    }

    companion object {
        private const val EXTRA_FEATURE = "feature"
        private const val EXTRA_FROM_TILE = "from_tile"

        @JvmStatic
        @JvmOverloads
        fun intent(context: Context, feature: Feature, fromTile: Boolean = false): Intent =
            Intent(context, PermissionRequestActivity::class.java)
                .putExtra(EXTRA_FEATURE, feature.name)
                .putExtra(EXTRA_FROM_TILE, fromTile)
    }
}
