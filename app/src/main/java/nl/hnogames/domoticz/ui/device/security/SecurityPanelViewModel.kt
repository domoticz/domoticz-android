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
    private var loading = false

    /**
     * Called when the server accepted an arm or disarm, also when the sheet was dismissed while the send was in flight
     * (a dismiss ends the countdown, not a send already out). The sheet registers it in every onViewCreated; it posts the
     * fragment result of the page from here, because the observer of [outcome] is gone after a dismiss and the page would
     * otherwise never refresh. Chosen over setting the result before the send: the page must not refresh before the server
     * has the change. Cleared in onCleared.
     */
    var onSent: Runnable? = null

    private val runner = SecurityPanelRunner(
        timers = { total, onTick, onFinish ->
            val t = object : CountDownTimer(total, 1000) {
                override fun onTick(millisUntilFinished: Long) = onTick(millisUntilFinished)
                override fun onFinish() = onFinish()
            }.start()
            CountdownHandle { t.cancel() }
        },
        sender = { plan, onResult -> send(plan, onResult) },
        listener = object : SecurityPanelRunner.Listener {
            override fun onBusy(busy: Boolean) { _busy.value = busy }
            override fun onCountdown(text: String) { _countdown.value = text }
            override fun onOutcome(outcome: SecurityOutcome) { _outcome.value = outcome }
        },
    )

    /** The code of the last press was wrong and has not been changed since: told at its field, also after a rotation. */
    var wrongPin = false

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
        if (runner.busy) return
        runner.run(SecurityPanelLogic.plan(status, pin, settings.secPassword, settings.secOnDelay, UsefulBits::getMd5String))
    }

    private fun send(plan: SecurityPlan.Send, onResult: (Boolean) -> Unit) {
        val domoticz = domoticz()
        // a dismiss clears onSent; the callback captured when the send started still refreshes the page
        val late = onSent
        domoticz.setSecurityPanelAction(plan.status, plan.hash, object : setCommandReceiver {
            override fun onReceiveResult(result: String?) {
                // also when the sheet is gone by now: the page still has to refresh
                (onSent ?: late)?.run()
                onResult(true)
            }

            override fun onError(error: Exception?) {
                Log.e(TAG, domoticz.getErrorMessage(error))
                onResult(false)
            }
        })
    }

    override fun onCleared() {
        onSent = null
        runner.cancelCountdown()
    }

    private companion object {
        const val TAG = "SecurityPanelVM"
    }
}
