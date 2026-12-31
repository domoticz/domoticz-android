package nl.hnogames.domoticz.security

import android.app.KeyguardManager
import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.activity.addCallback
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.app.AppCompatAssistActivity
import nl.hnogames.domoticz.helpers.StaticHelper
import nl.hnogames.domoticz.ui.PasswordDialog
import nl.hnogames.domoticz.ui.message.AppMessage
import nl.hnogames.domoticz.ui.message.AppMessages
import nl.hnogames.domoticz.utils.InsetsUtil
import nl.hnogames.domoticzapi.Domoticz

/** The cover of a locked app. It names no server. */
class LockActivity : AppCompatAssistActivity() {

    private lateinit var biometricPrompt: BiometricPrompt

    /** The prompt opens by itself once per return. */
    private var prompted = false
    private var authenticating = false
    private var biometricsFailed = false
    private var asking = false
    private var wrongCode = false
    private var dialogShown = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        noAnimation()
        setContentView(R.layout.activity_lock)
        InsetsUtil.padFullScreenForm(findViewById(R.id.lockRoot))
        savedInstanceState?.let {
            prompted = it.getBoolean(KEY_PROMPTED)
            authenticating = it.getBoolean(KEY_AUTHENTICATING)
            biometricsFailed = it.getBoolean(KEY_FAILED)
            asking = it.getBoolean(KEY_ASKING)
            wrongCode = it.getBoolean(KEY_WRONG)
        }
        // made in onCreate, so that a prompt which is open over a rotation answers this instance
        biometricPrompt = BiometricPrompt(this, ContextCompat.getMainExecutor(this), Callback())
        findViewById<View>(R.id.lockUnlock).setOnClickListener { prompt(way()) }
        findViewById<View>(R.id.lockPassword).setOnClickListener { askPassword(false) }
        onBackPressedDispatcher.addCallback(this) { leave() }
    }

    override fun onPostResume() {
        super.onPostResume()
        if (!AppLock.isLocked(this)) {
            finish()
            return
        }
        val way = way()
        render(way)
        when {
            way.letIn -> {
                AppMessages.showNext(this, AppMessage(getString(R.string.app_lock_no_screen_lock), long = true))
                unlock()
            }
            asking -> askPassword(wrongCode)
            !prompted && (way.biometrics || way.screenLock) -> prompt(way)
        }
    }

    override fun onStop() {
        super.onStop()
        // the screen lock of the phone can be a screen of its own: coming back from it is no new return
        if (!isChangingConfigurations && !authenticating) {
            prompted = false
            biometricsFailed = false
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(KEY_PROMPTED, prompted)
        outState.putBoolean(KEY_AUTHENTICATING, authenticating)
        outState.putBoolean(KEY_FAILED, biometricsFailed)
        outState.putBoolean(KEY_ASKING, asking)
        outState.putBoolean(KEY_WRONG, wrongCode)
    }

    override fun finish() {
        super.finish()
        noAnimation()
    }

    @Suppress("DEPRECATION")
    private fun noAnimation() = overridePendingTransition(0, 0)

    private fun way() = UnlockWay.of(
        biometrics = !biometricsFailed &&
            BiometricManager.from(this).canAuthenticate(BIOMETRIC_WEAK) == BiometricManager.BIOMETRIC_SUCCESS,
        password = !serverPassword().isNullOrEmpty(),
        screenLock = getSystemService(KeyguardManager::class.java)?.isDeviceSecure == true,
    )

    /** Null also without an active server. */
    private fun serverPassword(): String? = runCatching {
        StaticHelper.getDomoticz(this).getUserCredentials(Domoticz.Authentication.PASSWORD)
    }.getOrNull()

    private fun render(way: UnlockWay) {
        findViewById<View>(R.id.lockUnlock).visibility = if (way.biometrics || way.screenLock) View.VISIBLE else View.GONE
        findViewById<View>(R.id.lockPassword).visibility = if (way.password) View.VISIBLE else View.GONE
    }

    private fun prompt(way: UnlockWay) {
        prompted = true
        authenticating = true
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(getString(R.string.app_name_domoticz))
            .setSubtitle(getString(R.string.fingerprint_make_sure))
            .setConfirmationRequired(false)
        if (way.screenLock) {
            // no negative button is allowed with the screen lock
            info.setAllowedAuthenticators(BIOMETRIC_WEAK or DEVICE_CREDENTIAL)
        } else {
            info.setAllowedAuthenticators(BIOMETRIC_WEAK)
                .setNegativeButtonText(
                    getString(if (way.password) R.string.app_lock_use_password else android.R.string.cancel)
                )
        }
        biometricPrompt.authenticate(info.build())
    }

    /** A wrong code is told in the dialog: no message shows over the app lock. */
    private fun askPassword(wrong: Boolean) {
        asking = true
        wrongCode = wrong
        if (dialogShown) return
        dialogShown = true
        val dialog = PasswordDialog(this, null)
        dialog.show(if (wrong) getString(R.string.security_wrong_code) else null)
        dialog.onDismissListener(object : PasswordDialog.DismissListener {
            override fun onDismiss(password: String?) {
                answered()
                if (UnlockWay.accepts(password, serverPassword())) unlock() else askPassword(true)
            }

            override fun onCancel() = answered()
        })
    }

    private fun answered() {
        asking = false
        dialogShown = false
    }

    private fun unlock() {
        AppLock.unlocked()
        AppMessages.unlocked()
        finish()
    }

    /** Back leaves the app, it never shows what is underneath. */
    private fun leave() {
        if (!moveTaskToBack(true)) {
            startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    private inner class Callback : BiometricPrompt.AuthenticationCallback() {
        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
            authenticating = false
            unlock()
        }

        override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
            authenticating = false
            when (errorCode) {
                BiometricPrompt.ERROR_NEGATIVE_BUTTON -> if (!serverPassword().isNullOrEmpty()) askPassword(false)
                // the system took the prompt away, such as when the app was left: ask again on the next return
                BiometricPrompt.ERROR_CANCELED -> prompted = false
                // the password or the screen lock takes over
                BiometricPrompt.ERROR_LOCKOUT, BiometricPrompt.ERROR_LOCKOUT_PERMANENT,
                BiometricPrompt.ERROR_HW_UNAVAILABLE, BiometricPrompt.ERROR_HW_NOT_PRESENT,
                BiometricPrompt.ERROR_NO_BIOMETRICS -> {
                    biometricsFailed = true
                    render(way())
                }
            }
        }
    }

    private companion object {
        const val KEY_PROMPTED = "lock_prompted"
        const val KEY_AUTHENTICATING = "lock_authenticating"
        const val KEY_FAILED = "lock_biometrics_failed"
        const val KEY_ASKING = "lock_asking"
        const val KEY_WRONG = "lock_wrong_code"
    }
}
