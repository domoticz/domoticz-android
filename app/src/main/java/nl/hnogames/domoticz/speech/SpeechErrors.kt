package nl.hnogames.domoticz.speech

import android.annotation.SuppressLint
import android.speech.SpeechRecognizer

/** What the sheet does with a recognizer error. */
enum class SpeechErrorKind {
    /** Nothing was heard or understood: ask to try again. */
    RETRY,
    /** The recognizer needs the network and has none: the chips still work. */
    NETWORK,
    /** The recognizer or the microphone is in use. */
    BUSY,
    PERMISSION,
    /** The language is not supported or its pack is missing: retried once without the language. */
    LANGUAGE
}

object SpeechErrors {
    @JvmStatic
    @SuppressLint("InlinedApi")
    fun classify(code: Int): SpeechErrorKind = when (code) {
        SpeechRecognizer.ERROR_NO_MATCH,
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT,
        SpeechRecognizer.ERROR_SERVER_DISCONNECTED,
        // our own cancel never reports (the listener is gone); one that does is a real failure: try again
        SpeechRecognizer.ERROR_CLIENT -> SpeechErrorKind.RETRY

        SpeechRecognizer.ERROR_NETWORK,
        SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
        SpeechRecognizer.ERROR_SERVER -> SpeechErrorKind.NETWORK

        SpeechRecognizer.ERROR_RECOGNIZER_BUSY,
        SpeechRecognizer.ERROR_AUDIO,
        SpeechRecognizer.ERROR_TOO_MANY_REQUESTS -> SpeechErrorKind.BUSY

        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> SpeechErrorKind.PERMISSION

        SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
        SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE,
        SpeechRecognizer.ERROR_CANNOT_CHECK_SUPPORT,
        SpeechRecognizer.ERROR_CANNOT_LISTEN_TO_DOWNLOAD_EVENTS -> SpeechErrorKind.LANGUAGE

        else -> SpeechErrorKind.RETRY
    }
}
