package nl.hnogames.domoticz.service.tiles

import nl.hnogames.domoticz.ui.message.AppMessages
import nl.hnogames.domoticz.ui.message.MessageKind
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import nl.hnogames.domoticz.routines.engine.TodaysStarts
import nl.hnogames.domoticz.BuildConfig
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.billing.EntitlementRepository
import nl.hnogames.domoticz.speech.SpeechLaunch
import nl.hnogames.domoticz.speech.SpeechLaunch.Ready
import nl.hnogames.domoticz.speech.SpeechShortcut
import nl.hnogames.domoticz.utils.SharedPrefUtil
import nl.hnogames.domoticz.utils.UsefulBits
import nl.hnogames.domoticz.widgets.WidgetEntitlement
import nl.hnogames.domoticz.widgets.WidgetPremium

/** Tile that opens the app and starts voice listening. The other speech tile (on/off) is a separate service. */
class SpeechListenTileService : TileService() {
    private var listening = false
    private var knownPremium: Boolean? = null

    override fun onStartListening() {
        super.onStartListening()
        listening = true
        draw()
        if (premium() == null) {
            WidgetEntitlement.resolve { status ->
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    if (listening && qsTile != null) {
                        if (status == WidgetPremium.PREMIUM) knownPremium = true
                        else if (status == WidgetPremium.FREE) knownPremium = false
                        draw()
                    }
                }
            }
        }
    }

    override fun onStopListening() {
        listening = false
        super.onStopListening()
    }

    override fun onClick() {
        super.onClick()
        when (readiness()) {
            Ready.NOT_PREMIUM -> UsefulBits.showPremiumToast(this, getString(R.string.category_Speech))
            Ready.SPEECH_OFF, Ready.NOTHING_TO_SAY ->
                AppMessages.show(this, R.string.speech_listen_off, MessageKind.ERROR, true)
            // READY, or premium still unknown: the app decides and says why
            else -> if (isLocked) unlockAndRun { open() } else open()
        }
    }

    private fun premium(): Boolean? =
        if (!BuildConfig.NEW_VERSION || EntitlementRepository.isPremium()) true else knownPremium

    private fun readiness(): Ready {
        val prefs = SharedPrefUtil(this)
        return SpeechLaunch.readiness(premium(), prefs.isSpeechEnabled, TodaysStarts.index(this).readyCount(), prefs.isSpeechTemplatesEnabled)
    }

    private fun draw() {
        val tile = qsTile ?: return
        tile.state = if (readiness() == Ready.READY) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.updateTile()
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    private fun open() {
        val intent = SpeechShortcut.listenIntent(this)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(
                PendingIntent.getActivity(this, REQ_LISTEN, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            )
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }

    private companion object {
        const val REQ_LISTEN = 0x5EA
    }
}
