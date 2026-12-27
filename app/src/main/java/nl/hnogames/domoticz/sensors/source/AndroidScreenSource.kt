package nl.hnogames.domoticz.sensors.source

import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.content.Context
import android.content.res.Resources
import android.hardware.display.DisplayManager
import android.nfc.NfcAdapter
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.view.Display

/** The screen, the lock and NFC. None of this needs a permission the app does not have. */
class AndroidScreenSource(context: Context) : ScreenSource {
    private val context = context.applicationContext

    private inline fun <reified T : Any> service(): T? = context.getSystemService(T::class.java)

    override fun screenOn(): Boolean? = service<PowerManager>()?.isInteractive

    override fun deviceLocked(): Boolean? = service<KeyguardManager>()?.isDeviceLocked

    override fun keyguardShowing(): Boolean? = service<KeyguardManager>()?.isKeyguardLocked

    override fun deviceSecure(): Boolean? = service<KeyguardManager>()?.isDeviceSecure

    override fun keyguardSecure(): Boolean? = service<KeyguardManager>()?.isKeyguardSecure

    override fun brightness(): Int = setting(Settings.System.SCREEN_BRIGHTNESS)

    // no public method tells these, and a wrong guess would give a wrong percentage
    override fun brightnessMax(): Int? = systemInteger("config_screenBrightnessSettingMaximum")

    override fun brightnessMin(): Int? = systemInteger("config_screenBrightnessSettingMinimum")

    @SuppressLint("DiscouragedApi")
    private fun systemInteger(name: String): Int? {
        val resources = Resources.getSystem()
        val id = resources.getIdentifier(name, "integer", "android")
        return if (id == 0) null else resources.getInteger(id)
    }

    override fun timeoutMillis(): Int = setting(Settings.System.SCREEN_OFF_TIMEOUT)

    private fun setting(name: String) = Settings.System.getInt(context.contentResolver, name, -1)

    override fun display(): DisplayRaw? {
        val display = service<DisplayManager>()?.getDisplay(Display.DEFAULT_DISPLAY) ?: return null
        // the Surface.ROTATION constants are the quarter turns
        return DisplayRaw(display.mode.physicalWidth, display.mode.physicalHeight, display.rotation)
    }

    override fun accentColor(): Int? =
        if (Build.VERSION.SDK_INT >= 31) context.getColor(android.R.color.system_accent1_500) else null

    override fun nfcOn(): Boolean? = NfcAdapter.getDefaultAdapter(context)?.isEnabled
}
