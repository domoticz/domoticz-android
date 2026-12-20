package nl.hnogames.domoticz.speech

import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.containers.SpeechInfo
import nl.hnogames.domoticz.permissions.Feature
import nl.hnogames.domoticz.permissions.PermissionGate
import nl.hnogames.domoticz.triggers.TriggerEvent
import nl.hnogames.domoticz.triggers.TriggerExecutor
import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.utils.SharedPrefUtil
import nl.hnogames.domoticz.utils.UsefulBits
import nl.hnogames.domoticz.widgets.WidgetDeadline

/**
 * Owns the recognizer of the speech sheet, so listening survives a rotation, and runs the command that was heard
 * (or chosen). Main thread only. A sent command raises [sent] once; the sheet turns it into the page refresh.
 */
class SpeechViewModel(private val app: Application) : AndroidViewModel(app) {
    private val _state = MutableLiveData<SpeechUiState>(SpeechUiState.Idle)
    private val _level = MutableLiveData(0f)
    private val _partial = MutableLiveData("")
    private var recognizer: SpeechRecognizer? = null
    private var languageDropped = false

    /** Capture mode (the settings record a new command): results are not matched but handed over as a phrase. */
    var captureMode = false

    val state: LiveData<SpeechUiState> = _state
    val level: LiveData<Float> = _level
    val partial: LiveData<String> = _partial

    private val _sent = MutableLiveData(false)

    /** True from the moment a command was sent until the sheet has taken it with [consumeSent]. */
    val sent: LiveData<Boolean> = _sent

    fun consumeSent() {
        _sent.value = false
    }

    val current: SpeechUiState get() = _state.value ?: SpeechUiState.Idle

    /** The enabled commands, in the order of the settings. */
    fun commands(): List<SpeechInfo> = SharedPrefUtil(app).speechList.orEmpty().filter { it.isEnabled }

    private fun post(event: SpeechEvent) {
        _state.value = SpeechReducer.reduce(current, event)
    }

    private fun localized(): Context {
        val conf = Configuration(app.resources.configuration)
        conf.setLocale(UsefulBits.getDisplayLocale(app))
        return app.createConfigurationContext(conf)
    }

    /** Starts listening, unless a command is being sent or listening is on already. */
    fun start() {
        val s = current
        if (s is SpeechUiState.Sending || s is SpeechUiState.Listening || s is SpeechUiState.Processing) return
        languageDropped = false
        listen()
    }

    private fun listen() {
        if (!SpeechRecognizer.isRecognitionAvailable(app)) {
            destroy()
            post(SpeechEvent.NoRecognizer)
            return
        }
        if (!PermissionGate.isUsable(app, Feature.SPEECH)) {
            destroy()
            post(SpeechEvent.NoPermission)
            return
        }
        destroy()
        _partial.value = ""
        _level.value = 0f
        val rec = SpeechRecognizer.createSpeechRecognizer(app)
        recognizer = rec
        rec.setRecognitionListener(Listener(rec))
        post(SpeechEvent.Start)
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        intent.putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, app.packageName)
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        if (!languageDropped)
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, UsefulBits.getDisplayLocale(app).toLanguageTag())
        intent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
        intent.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        intent.putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
        rec.startListening(intent)
    }

    /** The mic button: stops a running recognition, starts one otherwise. */
    fun toggleListening() {
        val s = current
        if (s is SpeechUiState.Listening || s is SpeechUiState.Processing) cancel() else start()
    }

    /** Ends a running recognition (also on its way to a result) and goes to Idle. A command in flight goes on. */
    fun cancel() {
        destroy()
        _level.value = 0f
        _partial.value = ""
        post(SpeechEvent.Cancel)
    }

    /** Back from the settings: listens again when the permission or the recognizer is there now. */
    fun recheck() {
        val ready = when (current) {
            is SpeechUiState.NoPermission -> PermissionGate.isUsable(app, Feature.SPEECH)
            is SpeechUiState.Unavailable -> SpeechRecognizer.isRecognitionAvailable(app)
            else -> false
        }
        if (ready) {
            _state.value = SpeechUiState.Idle
            start()
        }
    }

    private fun destroy() {
        val rec = recognizer ?: return
        recognizer = null
        try {
            rec.setRecognitionListener(null)
            rec.cancel()
            rec.destroy()
        } catch (e: Exception) {
            // already gone
        }
    }

    /** Runs a command chosen by hand: the chips. */
    fun run(info: SpeechInfo, action: SpeechAction = SpeechAction.TOGGLE) {
        if (current is SpeechUiState.Sending) return
        destroy()
        _level.value = 0f
        _partial.value = ""
        post(SpeechEvent.Run(info.name.orEmpty(), action))
        send(info, action)
    }

    private fun send(info: SpeechInfo, action: SpeechAction) {
        val ctx = localized()
        val texts = SpeechSendTexts(ctx.getString(R.string.speech_refused_lock), ctx.getString(R.string.trigger_server_missing))
        TriggerExecutor.runPlanned(
            app, TriggerKind.SPEECH, TriggerEvent.FIRE, SpeechSend.target(info), WidgetDeadline.TOTAL_MS,
            { device -> SpeechSend.plan(device, action, info.value, info.isSceneOrGroup) }
        ) { outcome, reason ->
            val event = SpeechSend.event(outcome, reason, texts)
            post(event)
            if (event == SpeechEvent.SendOk) _sent.value = true
        }
    }

    private fun onResults(results: Bundle?) {
        destroy()
        val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
        val ctx = localized()
        val matcher = SpeechMatcher(
            ctx.getString(R.string.button_state_on),
            ctx.getString(R.string.button_state_off),
            UsefulBits.getDisplayLocale(app)
        )
        if (captureMode) {
            val phrase = SpeechCapture.phrase(matches, matcher::normalize)
            post(SpeechEvent.Captured(phrase, SpeechCapture.exists(phrase, SharedPrefUtil(app).speechList, matcher::normalize)))
            return
        }
        val match = matcher.match(matches, SharedPrefUtil(app).speechList)
        post(SpeechEvent.Heard(match))
        (current as? SpeechUiState.Sending)?.let {
            val m = match as SpeechMatch.Matched
            send(m.info, m.action)
        }
    }

    private fun onError(code: Int) {
        val kind = SpeechErrors.classify(code)
        if (kind == SpeechErrorKind.LANGUAGE && !languageDropped) {
            languageDropped = true
            listen()
            return
        }
        destroy()
        post(SpeechEvent.RecognizerError(kind))
    }

    override fun onCleared() {
        destroy()
    }

    /** Events of one recognizer; those of an older one (replaced or cancelled) are dropped. */
    private inner class Listener(private val owner: SpeechRecognizer) : RecognitionListener {
        private fun live() = owner === recognizer

        override fun onReadyForSpeech(params: Bundle?) {}
        override fun onBeginningOfSpeech() {}
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEvent(eventType: Int, params: Bundle?) {}

        override fun onRmsChanged(rmsdB: Float) {
            if (live()) _level.value = SpeechLevel.normalize(rmsdB)
        }

        override fun onEndOfSpeech() {
            if (live()) post(SpeechEvent.EndOfSpeech)
        }

        override fun onPartialResults(partialResults: Bundle?) {
            if (!live()) return
            _partial.value = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
        }

        override fun onResults(results: Bundle?) {
            if (live()) this@SpeechViewModel.onResults(results)
        }

        override fun onError(error: Int) {
            if (live()) this@SpeechViewModel.onError(error)
        }
    }
}
