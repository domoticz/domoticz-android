package nl.hnogames.domoticz.speech

import nl.hnogames.domoticz.containers.SpeechInfo

sealed interface SpeechUiState {
    object Idle : SpeechUiState
    object Listening : SpeechUiState

    /** The end of speech was heard, the result is awaited. */
    object Processing : SpeechUiState
    data class Sending(val name: String, val action: SpeechAction) : SpeechUiState
    data class Sent(val name: String, val action: SpeechAction) : SpeechUiState
    data class Failed(val name: String, val action: SpeechAction, val reason: String) : SpeechUiState
    data class NotUnderstood(val heard: String, val suggestions: List<SpeechInfo>) : SpeechUiState
    data class Disabled(val name: String) : SpeechUiState

    /** Capture mode: a new phrase was recorded; [exists] when a stored command has it already. */
    data class Captured(val text: String, val exists: Boolean) : SpeechUiState
    data class Error(val kind: SpeechErrorKind) : SpeechUiState

    /** No recognizer on the device. */
    object Unavailable : SpeechUiState
    object NoPermission : SpeechUiState
}

sealed interface SpeechEvent {
    object Start : SpeechEvent
    object EndOfSpeech : SpeechEvent
    object Cancel : SpeechEvent
    object NoRecognizer : SpeechEvent
    object NoPermission : SpeechEvent
    object SendOk : SpeechEvent
    data class SendFailed(val reason: String) : SpeechEvent
    data class Heard(val match: SpeechMatch) : SpeechEvent
    data class RecognizerError(val kind: SpeechErrorKind) : SpeechEvent

    /** Capture mode: the phrase that was heard, for the settings to store. */
    data class Captured(val text: String, val exists: Boolean) : SpeechEvent

    /** A command chosen by hand (a chip). */
    data class Run(val name: String, val action: SpeechAction) : SpeechEvent
}

object SpeechReducer {
    private fun SpeechUiState.recognizing() = this is SpeechUiState.Listening || this is SpeechUiState.Processing

    @JvmStatic
    fun reduce(state: SpeechUiState, event: SpeechEvent): SpeechUiState {
        // a command in flight is not interrupted by anything but its own answer
        if (state is SpeechUiState.Sending) {
            return when (event) {
                SpeechEvent.SendOk -> SpeechUiState.Sent(state.name, state.action)
                is SpeechEvent.SendFailed -> SpeechUiState.Failed(state.name, state.action, event.reason)
                else -> state
            }
        }
        return when (event) {
            SpeechEvent.Start -> SpeechUiState.Listening
            SpeechEvent.EndOfSpeech -> if (state is SpeechUiState.Listening) SpeechUiState.Processing else state
            SpeechEvent.Cancel -> if (state.recognizing()) SpeechUiState.Idle else state
            SpeechEvent.NoRecognizer -> SpeechUiState.Unavailable
            SpeechEvent.NoPermission -> SpeechUiState.NoPermission
            SpeechEvent.SendOk, is SpeechEvent.SendFailed -> state
            is SpeechEvent.Captured -> when {
                !state.recognizing() -> state
                event.text.isEmpty() -> SpeechUiState.Error(SpeechErrorKind.RETRY)
                else -> SpeechUiState.Captured(event.text, event.exists)
            }
            is SpeechEvent.Run -> SpeechUiState.Sending(event.name, event.action)
            is SpeechEvent.RecognizerError -> when {
                !state.recognizing() -> state
                event.kind == SpeechErrorKind.PERMISSION -> SpeechUiState.NoPermission
                else -> SpeechUiState.Error(event.kind)
            }
            is SpeechEvent.Heard -> if (!state.recognizing()) state else when (val m = event.match) {
                is SpeechMatch.Matched -> SpeechUiState.Sending(m.info.name.orEmpty(), m.action)
                is SpeechMatch.Disabled -> SpeechUiState.Disabled(m.info.name.orEmpty())
                // nothing heard at all is the same as a no match
                is SpeechMatch.NotFound ->
                    if (m.heard.isEmpty()) SpeechUiState.Error(SpeechErrorKind.RETRY)
                    else SpeechUiState.NotUnderstood(m.heard, m.suggestions)
            }
        }
    }
}
