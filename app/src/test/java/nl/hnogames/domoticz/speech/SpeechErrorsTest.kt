package nl.hnogames.domoticz.speech

import android.speech.SpeechRecognizer
import org.junit.Assert.assertEquals
import org.junit.Test

class SpeechErrorsTest {
    private fun kind(code: Int) = SpeechErrors.classify(code)

    @Test fun noMatchAndTimeoutRetry() {
        assertEquals(SpeechErrorKind.RETRY, kind(SpeechRecognizer.ERROR_NO_MATCH))
        assertEquals(SpeechErrorKind.RETRY, kind(SpeechRecognizer.ERROR_SPEECH_TIMEOUT))
        assertEquals(SpeechErrorKind.RETRY, kind(SpeechRecognizer.ERROR_SERVER_DISCONNECTED))
    }

    @Test fun networkErrors() {
        assertEquals(SpeechErrorKind.NETWORK, kind(SpeechRecognizer.ERROR_NETWORK))
        assertEquals(SpeechErrorKind.NETWORK, kind(SpeechRecognizer.ERROR_NETWORK_TIMEOUT))
        assertEquals(SpeechErrorKind.NETWORK, kind(SpeechRecognizer.ERROR_SERVER))
    }

    @Test fun busyErrors() {
        assertEquals(SpeechErrorKind.BUSY, kind(SpeechRecognizer.ERROR_RECOGNIZER_BUSY))
        assertEquals(SpeechErrorKind.BUSY, kind(SpeechRecognizer.ERROR_AUDIO))
        assertEquals(SpeechErrorKind.BUSY, kind(SpeechRecognizer.ERROR_TOO_MANY_REQUESTS))
    }

    @Test fun permission() = assertEquals(SpeechErrorKind.PERMISSION, kind(SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS))

    @Test fun languageErrors() {
        assertEquals(SpeechErrorKind.LANGUAGE, kind(SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED))
        assertEquals(SpeechErrorKind.LANGUAGE, kind(SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE))
        assertEquals(SpeechErrorKind.LANGUAGE, kind(SpeechRecognizer.ERROR_CANNOT_CHECK_SUPPORT))
        assertEquals(SpeechErrorKind.LANGUAGE, kind(SpeechRecognizer.ERROR_CANNOT_LISTEN_TO_DOWNLOAD_EVENTS))
    }

    @Test fun clientErrorRetries() = assertEquals(SpeechErrorKind.RETRY, kind(SpeechRecognizer.ERROR_CLIENT))

    @Test fun everyKnownCodeHasAKindAndUnknownRetries() {
        for (code in 1..15) kind(code) // none throws
        assertEquals(SpeechErrorKind.RETRY, kind(99))
    }
}
