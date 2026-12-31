package nl.hnogames.domoticz.security

import android.app.KeyguardManager
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.view.View
import android.widget.TextView
import androidx.activity.addCallback
import androidx.appcompat.app.AlertDialog
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.app.AppCompatAssistActivity
import nl.hnogames.domoticz.helpers.StaticHelper
import nl.hnogames.domoticz.ui.PasswordDialog
import nl.hnogames.domoticz.ui.message.AppMessage
import nl.hnogames.domoticz.ui.message.AppMessages
import nl.hnogames.domoticz.utils.InsetsUtil

/** The cover of a locked app. It names no server. */
class LockActivity : AppCompatAssistActivity() {

    private lateinit var biometricPrompt: BiometricPrompt

    /** The prompt opens by itself once per return. */
    private var prompted = false
    private var authenticating = false
    private var biometricsFailed = false
    private var timeouts = 0
    private var asking = false
    private var wrongCode = false
    private var dialogShown = false
    private val tries by lazy { PasswordTries(PasswordTries.Prefs(this), SystemClock::elapsedRealtime) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        noAnimation()
        setContentView(R.layout.activity_lock)
        InsetsUtil.padFullScreenForm(findViewById(R.id.lockRoot))
        savedInstanceState?.let {
            prompted = it.getBoolean(KEY_PROMPTED)
            authenticating = it.getBoolean(KEY_AUTHENTICATING)
            biometricsFailed = it.getBoolean(KEY_FAILED)
            timeouts = it.getInt(KEY_TIMEOUTS)
            asking = it.getBoolean(KEY_ASKING)
            wrongCode = it.getBoolean(KEY_WRONG)
        }
        // made in onCreate, so that a prompt which is open over a rotation answers this instance
        biometricPrompt = BiometricPrompt(this, ContextCompat.getMainExecutor(this), Callback())
        findViewById<View>(R.id.lockUnlock).setOnClickListener {
            val way = way()
            // with nothing to ask the button is only there for a server list which cannot be read
            if (way.letIn) unlock() else prompt(way)
        }
        findViewById<View>(R.id.lockPassword).setOnClickListener { askPassword(false) }
        onBackPressedDispatcher.addCallback(this) { LockRules.back({ moveTaskToBack(true) }, ::goHome) }
    }

    override fun onPostResume() {
        super.onPostResume()
        val passwords = serverPasswords()
        val way = way(passwords)
        val next = LockRules.onReturn(AppLock.isLocked(this), way, passwords.unreadable, asking, prompted)
        if (next == LockRules.OnReturn.CLOSE) {
            finish()
            return
        }
        render(way, passwords.unreadable)
        when (next) {
            LockRules.OnReturn.LET_IN -> {
                AppMessages.showNext(this, AppMessage(getString(R.string.app_lock_no_screen_lock), long = true))
                unlock()
            }
            LockRules.OnReturn.ASK_PASSWORD -> askPassword(wrongCode)
            LockRules.OnReturn.PROMPT -> prompt(way)
            else -> Unit
        }
    }

    override fun onStop() {
        super.onStop()
        // the screen lock of the phone can be a screen of its own: coming back from it is no new return
        if (!isChangingConfigurations && !authenticating) {
            prompted = false
            biometricsFailed = false
            timeouts = 0
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(KEY_PROMPTED, prompted)
        outState.putBoolean(KEY_AUTHENTICATING, authenticating)
        outState.putBoolean(KEY_FAILED, biometricsFailed)
        outState.putInt(KEY_TIMEOUTS, timeouts)
        outState.putBoolean(KEY_ASKING, asking)
        outState.putBoolean(KEY_WRONG, wrongCode)
    }

    override fun finish() {
        super.finish()
        noAnimation()
    }

    @Suppress("DEPRECATION")
    private fun noAnimation() = overridePendingTransition(0, 0)

    private fun way(passwords: LockPasswords = serverPasswords()) = UnlockWay.of(
        biometrics = !biometricsFailed &&
            BiometricManager.from(this).canAuthenticate(BIOMETRIC_WEAK) == BiometricManager.BIOMETRIC_SUCCESS,
        password = passwords.isSet,
        screenLock = getSystemService(KeyguardManager::class.java)?.isDeviceSecure == true,
    )

    private fun serverPasswords(): LockPasswords {
        // a login which could not be read is tried again, so a passing failure does not stay
        val servers by lazy { StaticHelper.getServerUtil(this).apply { openActiveLogin() } }
        return LockPasswords.read(
            damaged = { servers.isServerListDamaged },
            hasUnreadable = { servers.hasUnreadableServers() },
            active = { servers.activeServer },
        )
    }

    private fun render(way: UnlockWay, unreadable: Boolean) {
        val tell = way.letIn && unreadable
        findViewById<View>(R.id.lockIcon).visibility = if (way.biometrics || way.screenLock) View.VISIBLE else View.GONE
        findViewById<View>(R.id.lockMessage).visibility = if (tell) View.VISIBLE else View.GONE
        findViewById<View>(R.id.lockUnlock).visibility =
            if (way.biometrics || way.screenLock || tell) View.VISIBLE else View.GONE
        findViewById<View>(R.id.lockPassword).visibility = if (way.password) View.VISIBLE else View.GONE
    }

    private fun prompt(way: UnlockWay) {
        prompted = true
        authenticating = true
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(getString(R.string.app_name_domoticz))
            .setSubtitle(getString(R.string.fingerprint_make_sure))
            .setConfirmationRequired(false)
        info.setAllowedAuthenticators(way.authenticators)
        if (!way.screenLock) {
            info.setNegativeButtonText(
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
        // OK and Done do nothing during a wait, so what is typed stays
        val shown = dialog.show(passwordMessage(wrong, tries.waitMs())) { tries.waitMs() <= 0 }
        countDown(shown, wrong)
        dialog.onDismissListener(object : PasswordDialog.DismissListener {
            private var taken = false

            override fun onDismiss(password: String?) {
                // a second tap on OK reaches the same dialog
                if (taken) return
                taken = true
                answered()
                when (tries.attempt(password) { serverPasswords().accepts(it) }) {
                    PasswordTries.Attempt.RIGHT -> unlock()
                    PasswordTries.Attempt.WRONG -> askPassword(true)
                    PasswordTries.Attempt.IGNORED -> askPassword(wrong)
                }
            }

            override fun onCancel() = answered()
        })
    }

    private fun passwordMessage(wrong: Boolean, waitMs: Long): String? {
        val code = if (wrong) getString(R.string.security_wrong_code) else null
        if (waitMs <= 0) return code
        val seconds = ((waitMs + 999) / 1000).toInt()
        val minutes = (seconds + 59) / 60
        val wait = if (seconds <= 60) resources.getQuantityString(R.plurals.app_lock_wait_seconds, seconds, seconds)
        else resources.getQuantityString(R.plurals.app_lock_wait_minutes, minutes, minutes)
        return listOfNotNull(code, wait).joinToString("\n")
    }

    /** OK stays off during a wait, and the dialog counts it down. TalkBack reads the text when the dialog opens. */
    private fun countDown(dialog: AlertDialog, wrong: Boolean) {
        if (tries.waitMs() <= 0) return
        val message = dialog.findViewById<TextView>(R.id.dialog_input_message) ?: return
        object : Runnable {
            override fun run() {
                if (!dialog.isShowing) return
                val left = tries.waitMs()
                dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.isEnabled = left <= 0
                val text = if (left > 0) passwordMessage(wrong, left) else getString(R.string.app_lock_wait_over)
                if (message.text.toString() != text) message.text = text
                if (left > 0) message.postDelayed(this, 1000)
            }
        }.run()
    }

    private fun answered() {
        asking = false
        dialogShown = false
    }

    private fun unlock() {
        tries.reset()
        AppLock.unlocked()
        AppMessages.unlocked()
        finish()
    }

    private fun goHome() =
        startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))

    private inner class Callback : BiometricPrompt.AuthenticationCallback() {
        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
            authenticating = false
            unlock()
        }

        override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
            authenticating = false
            if (errorCode == BiometricPrompt.ERROR_TIMEOUT) timeouts++
            when {
                errorCode == BiometricPrompt.ERROR_NEGATIVE_BUTTON -> if (serverPasswords().isSet) askPassword(false)
                // the system took the prompt away, such as when the app was left: ask again on the next return
                errorCode == BiometricPrompt.ERROR_CANCELED -> prompted = false
                // the password or the screen lock takes over
                LockRules.biometricsFailed(errorCode, timeouts) -> {
                    biometricsFailed = true
                    render(way(), serverPasswords().unreadable)
                }
            }
        }
    }

    private companion object {
        const val KEY_PROMPTED = "lock_prompted"
        const val KEY_AUTHENTICATING = "lock_authenticating"
        const val KEY_FAILED = "lock_biometrics_failed"
        const val KEY_TIMEOUTS = "lock_timeouts"
        const val KEY_ASKING = "lock_asking"
        const val KEY_WRONG = "lock_wrong_code"
    }
}
