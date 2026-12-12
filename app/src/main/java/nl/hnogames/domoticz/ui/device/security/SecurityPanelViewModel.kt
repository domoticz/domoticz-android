package nl.hnogames.domoticz.ui.device.security

import android.app.Application
import android.os.CountDownTimer
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import nl.hnogames.domoticz.helpers.StaticHelper
import nl.hnogames.domoticz.utils.UsefulBits
import nl.hnogames.domoticzapi.Containers.SettingsInfo
import nl.hnogames.domoticzapi.Domoticz
import nl.hnogames.domoticzapi.Interfaces.SettingsReceiver
import nl.hnogames.domoticzapi.Interfaces.setCommandReceiver

/** How a press ended; handed to the sheet once ([SecurityPanelViewModel.consumeOutcome]). */
enum class SecurityOutcome { WRONG_PIN, FAILED, DONE, LOAD_FAILED }

/** Holds the settings of the server, the countdown and the running request of one security sheet over a rotation. */
class SecurityPanelViewModel(app: Application) : AndroidViewModel(app) {
    private val _settings = MutableLiveData<SettingsInfo?>()
    private val _countdown = MutableLiveData("")
    private val _busy = MutableLiveData(false)
    private val _outcome = MutableLiveData<SecurityOutcome?>()
    private var timer: CountDownTimer? = null
    private var loading = false

    /** The device name, kept for the title when the page cannot give the device again (after a rotation). */
    var title: String? = null

    val settings: LiveData<SettingsInfo?> = _settings
    val countdown: LiveData<String> = _countdown
    val busy: LiveData<Boolean> = _busy
    val outcome: LiveData<SecurityOutcome?> = _outcome

    private fun domoticz(): Domoticz = StaticHelper.getDomoticz(getApplication())

    /** Fetches the settings once; a second call, also after a rotation, does nothing. */
    fun load() {
        if (loading || _settings.value != null) return
        loading = true
        val domoticz = domoticz()
        domoticz.getSettings(object : SettingsReceiver {
            override fun onReceiveSettings(settings: SettingsInfo?) {
                loading = false
                _settings.value = settings
                if (settings == null) _outcome.value = SecurityOutcome.LOAD_FAILED
            }

            override fun onError(error: Exception?) {
                loading = false
                Log.e(TAG, domoticz.getErrorMessage(error))
                _outcome.value = SecurityOutcome.LOAD_FAILED
            }
        })
    }

    fun consumeOutcome() {
        _outcome.value = null
    }

    fun submit(status: Int, pin: String) {
        val settings = _settings.value ?: return
        if (_busy.value == true) return
        _busy.value = true
        when (val plan = SecurityPanelLogic.plan(status, pin, settings.secPassword, settings.secOnDelay, UsefulBits::getMd5String)) {
            SecurityPlan.WrongPin -> {
                _outcome.value = SecurityOutcome.WRONG_PIN
                _busy.value = false
            }
            is SecurityPlan.Send ->
                if (plan.delayMs <= 0) send(plan)
                else timer = object : CountDownTimer(plan.delayMs, 1000) {
                    override fun onTick(millisUntilFinished: Long) {
                        _countdown.value = SecurityPanelLogic.countdownText(millisUntilFinished)
                    }

                    override fun onFinish() {
                        timer = null
                        _countdown.value = ""
                        send(plan)
                    }
                }.start()
        }
    }

    private fun send(plan: SecurityPlan.Send) {
        val domoticz = domoticz()
        domoticz.setSecurityPanelAction(plan.status, plan.hash, object : setCommandReceiver {
            override fun onReceiveResult(result: String?) {
                _outcome.value = SecurityOutcome.DONE
            }

            override fun onError(error: Exception?) {
                Log.e(TAG, domoticz.getErrorMessage(error))
                _outcome.value = SecurityOutcome.FAILED
                _busy.value = false
            }
        })
    }

    /** The sheet was dismissed: a countdown that still runs ends and nothing is sent. */
    fun cancelCountdown() {
        timer?.cancel()
        timer = null
        _countdown.value = ""
    }

    override fun onCleared() {
        timer?.cancel()
        timer = null
    }

    private companion object {
        const val TAG = "SecurityPanelVM"
    }
}
