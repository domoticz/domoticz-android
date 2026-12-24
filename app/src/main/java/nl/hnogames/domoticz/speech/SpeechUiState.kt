package nl.hnogames.domoticz.speech

import nl.hnogames.domoticz.containers.SpeechInfo

sealed interface SpeechUiState {
    object Idle : SpeechUiState
    object Listening : SpeechUiState

    /** The end of speech was heard, the result is awaited. */
    object Processing : SpeechUiState

    /** [value] is the display text of a level or setpoint being set ("40 %"); the sheet shows it in place of the action. */
    data class Sending(val name: String, val action: SpeechAction, val value: String? = null) : SpeechUiState

    /** [undoUntil] is the end of the time an undo is offered, on the elapsed-realtime clock; null when there is no undo (or it ran out). */
    data class Sent(val name: String, val action: SpeechAction, val value: String? = null, val undoUntil: Long? = null) : SpeechUiState

    /** The command is being taken back. */
    data class UndoSending(val name: String, val value: String? = null) : SpeechUiState
    data class Undone(val name: String) : SpeechUiState
    data class UndoFailed(val name: String, val reason: String) : SpeechUiState
    data class Failed(val name: String, val action: SpeechAction, val reason: String, val value: String? = null) : SpeechUiState
    data class NotUnderstood(val heard: String, val suggestions: List<SpeechInfo>) : SpeechUiState
    data class Disabled(val name: String) : SpeechUiState

    /** A built-in command named more than one thing: [choices] are offered, the one picked is sent to the server they came from. */
    data class Asking(
        val heard: String,
        val intent: VoiceIntent,
        val choices: List<VoiceChoice>,
        val serverId: String?,
        val serverName: String?,
        /** The value that was heard for a level or setpoint command; null for on and off. */
        val value: VoiceValue? = null,
    ) : SpeechUiState

    /** The thing named cannot take the [value] heard; nothing was sent. */
    data class Rejected(val name: String, val value: VoiceValue, val problem: VoiceValueProblem) : SpeechUiState

    /** A built-in command named something voice never operates. */
    data class Refused(val name: String, val reason: VoiceRefusal) : SpeechUiState

    /** Capture mode: a new phrase was recorded; [exists] when a stored command has it already. */
    data class Captured(val text: String, val exists: Boolean) : SpeechUiState

    /** A saved phrase that a routine took over: [message] says what became of the routine. There is no undo. */
    data class Routine(val message: String, val tone: RoutineTone) : SpeechUiState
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

    /** As [SendOk], and the command can be taken back until [until] (elapsed realtime). */
    data class SendOkUndo(val until: Long) : SpeechEvent
    object UndoStart : SpeechEvent
    object UndoExpired : SpeechEvent
    data class SendFailed(val reason: String) : SpeechEvent

    /** The phrase being sent belongs to a routine, or more is known about the one shown. */
    data class Routine(val message: String, val tone: RoutineTone) : SpeechEvent
    data class Heard(val match: SpeechMatch) : SpeechEvent
    data class RecognizerError(val kind: SpeechErrorKind) : SpeechEvent

    /** Capture mode: the phrase that was heard, for the settings to store. */
    data class Captured(val text: String, val exists: Boolean) : SpeechEvent

    /** The plan the built-in commands made of what was heard; [fallback] is what to show when there is nothing to run or ask. */
    data class Template(
        val plan: VoicePlan,
        val fallback: SpeechMatch.NotFound,
        val serverId: String?,
        val serverName: String?,
    ) : SpeechEvent

    /** A command chosen by hand (a chip or a choice). */
    data class Run(val name: String, val action: SpeechAction, val value: String? = null) : SpeechEvent
}

object SpeechReducer {
    private fun SpeechUiState.recognizing() = this is SpeechUiState.Listening || this is SpeechUiState.Processing

    @JvmStatic
    fun reduce(state: SpeechUiState, event: SpeechEvent): SpeechUiState {
        // a command in flight is not interrupted by anything but its own answer
        if (state is SpeechUiState.Sending) {
            return when (event) {
                SpeechEvent.SendOk -> SpeechUiState.Sent(state.name, state.action, state.value)
                is SpeechEvent.SendOkUndo -> SpeechUiState.Sent(state.name, state.action, state.value, event.until)
                is SpeechEvent.SendFailed -> SpeechUiState.Failed(state.name, state.action, event.reason, state.value)
                is SpeechEvent.Routine -> SpeechUiState.Routine(event.message, event.tone)
                else -> state
            }
        }
        if (state is SpeechUiState.UndoSending) {
            return when (event) {
                SpeechEvent.SendOk -> SpeechUiState.Undone(state.name)
                is SpeechEvent.SendFailed -> SpeechUiState.UndoFailed(state.name, event.reason)
                else -> state
            }
        }
        return when (event) {
            SpeechEvent.Start -> SpeechUiState.Listening
            SpeechEvent.EndOfSpeech -> if (state is SpeechUiState.Listening) SpeechUiState.Processing else state
            SpeechEvent.Cancel -> if (state.recognizing()) SpeechUiState.Idle else state
            SpeechEvent.NoRecognizer -> SpeechUiState.Unavailable
            SpeechEvent.NoPermission -> SpeechUiState.NoPermission
            SpeechEvent.SendOk, is SpeechEvent.SendOkUndo, is SpeechEvent.SendFailed -> state
            is SpeechEvent.Routine ->
                if (state is SpeechUiState.Routine) SpeechUiState.Routine(event.message, event.tone) else state
            SpeechEvent.UndoStart ->
                if (state is SpeechUiState.Sent && state.undoUntil != null) SpeechUiState.UndoSending(state.name, state.value) else state
            SpeechEvent.UndoExpired ->
                if (state is SpeechUiState.Sent && state.undoUntil != null) state.copy(undoUntil = null) else state
            is SpeechEvent.Captured -> when {
                !state.recognizing() -> state
                event.text.isEmpty() -> SpeechUiState.Error(SpeechErrorKind.RETRY)
                else -> SpeechUiState.Captured(event.text, event.exists)
            }
            is SpeechEvent.Run -> SpeechUiState.Sending(event.name, event.action, event.value)
            is SpeechEvent.Template -> if (state.recognizing()) template(event) else state
            is SpeechEvent.RecognizerError -> when {
                !state.recognizing() -> state
                event.kind == SpeechErrorKind.PERMISSION -> SpeechUiState.NoPermission
                else -> SpeechUiState.Error(event.kind)
            }
            is SpeechEvent.Heard -> if (!state.recognizing()) state else heard(event.match)
        }
    }

    private fun template(event: SpeechEvent.Template): SpeechUiState {
        val fallback = heard(event.fallback)
        return when (val plan = event.plan) {
            is VoicePlan.Run -> {
                val step = plan.steps.firstOrNull() ?: return fallback
                when (step.action) {
                    VoiceAction.On -> SpeechUiState.Sending(step.name, SpeechAction.ON)
                    VoiceAction.Off -> SpeechUiState.Sending(step.name, SpeechAction.OFF)
                    is VoiceAction.Value -> SpeechUiState.Sending(step.name, SpeechAction.ON, step.action.value.display())
                }
            }
            is VoicePlan.Ask ->
                if (plan.choices.isEmpty()) fallback
                else SpeechUiState.Asking(
                    event.fallback.heard, plan.intent, plan.choices.map { VoiceChoice(it.key, it.name) }, event.serverId, event.serverName, plan.value,
                )
            is VoicePlan.Refused -> SpeechUiState.Refused(plan.name, plan.reason)
            is VoicePlan.Rejected -> SpeechUiState.Rejected(plan.name, plan.value, plan.problem)
            // rooms cannot be switched from the sheet yet: no room patterns are in use, and one would change nothing here
            is VoicePlan.Room -> fallback
            is VoicePlan.None -> fallback
        }
    }

    private fun heard(match: SpeechMatch): SpeechUiState {
        return when (val m = match) {
            is SpeechMatch.Matched -> SpeechUiState.Sending(m.info.name.orEmpty(), m.action)
            is SpeechMatch.Disabled -> SpeechUiState.Disabled(m.info.name.orEmpty())
            // nothing heard at all is the same as a no match
            is SpeechMatch.NotFound ->
                if (m.heard.isEmpty()) SpeechUiState.Error(SpeechErrorKind.RETRY)
                else SpeechUiState.NotUnderstood(m.heard, m.suggestions)
        }
    }
}
