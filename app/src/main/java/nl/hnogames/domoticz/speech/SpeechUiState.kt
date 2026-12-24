package nl.hnogames.domoticz.speech

import nl.hnogames.domoticz.containers.SpeechInfo
import nl.hnogames.domoticz.ui.device.DeviceFamily

sealed interface SpeechUiState {
    object Idle : SpeechUiState
    object Listening : SpeechUiState

    /** The end of speech was heard, the result is awaited. */
    object Processing : SpeechUiState

    /** [value] is the display text of a level or setpoint being set ("40 %"); the sheet shows it in place of the action. */
    data class Sending(val name: String, val action: SpeechAction, val value: String? = null) : SpeechUiState

    /** [undoUntil] is the end of the time an undo is offered, on the elapsed-realtime clock; null when there is no undo (or it ran out). */
    data class Sent(
        val name: String, val action: SpeechAction, val value: String? = null, val undoUntil: Long? = null,
        /** The command can be kept as a phrase. */
        val save: VoiceSaveOffer? = null,
        /** What became of saving it. */
        val note: String? = null,
        /** A phrase was confirmed and is being saved; the offer is gone meanwhile. */
        val saving: Boolean = false,
    ) : SpeechUiState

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
        /** The chosen room is being read again. */
        val checking: Boolean = false,
        /** The chosen room has other members than were offered, so it is asked about once more. */
        val changed: Boolean = false,
    ) : SpeechUiState

    /** A room is being switched, one device after another; [done] of [total] were tried. */
    data class SendingMany(
        val name: String,
        /** Null for several commands of one sentence; [name] and [action] are not used then. */
        val scope: VoiceRoomScope?,
        val action: SpeechAction,
        val done: Int,
        val total: Int,
        val skipped: Int,
        val stopping: Boolean = false,
    ) : SpeechUiState

    /** A room run is over. There is no undo. */
    data class SentMany(val name: String, val scope: VoiceRoomScope?, val action: SpeechAction, val result: VoiceRoomResult) : SpeechUiState

    /** Several commands were heard: they are shown, and run only on a tap. */
    data class Several(
        val heard: String, val lines: List<VoicePartLine>, val steps: List<VoiceMultiStep>, val skipped: Int,
        val serverId: String?, val serverName: String?,
    ) : SpeechUiState

    /** Several commands of which [part] cannot be run; nothing was sent. */
    data class NotAll(val part: String, val problem: VoiceSplitProblem) : SpeechUiState

    /** A room was named and nothing was sent; [count] is how many devices it has when that is too many. */
    data class RoomIssue(val name: String, val problem: RoomProblem, val count: Int = 0) : SpeechUiState

    /** The thing named cannot take the [value] heard; nothing was sent. */
    data class Rejected(val name: String, val value: VoiceValue, val problem: VoiceValueProblem) : SpeechUiState

    /** A built-in command named something voice never operates. */
    data class Refused(val name: String, val reason: VoiceRefusal) : SpeechUiState

    /** Capture mode: a new phrase was recorded; [exists] when a stored command has it already. */
    data class Captured(val text: String, val exists: Boolean) : SpeechUiState

    /** A saved phrase that a routine took over: [message] says what became of the routine. There is no undo. */
    data class Routine(val message: String, val tone: RoutineTone) : SpeechUiState
    data class Error(val kind: SpeechErrorKind) : SpeechUiState

    /** A question is being answered: the device is read from the server. */
    data class Reading(val heard: String) : SpeechUiState

    /** A question named more than one device. */
    data class Which(
        val heard: String, val subject: VoiceSubject, val choices: List<VoiceChoice>, val serverId: String?, val serverName: String?,
        /** Further devices fit than the [choices]. */
        val more: Boolean = false,
    ) : SpeechUiState

    /** What a question came to, or why it has no answer. [again] is what to read to ask once more. */
    data class Answer(val heard: String, val text: String, val age: String? = null, val again: VoiceAskAgain? = null) : SpeechUiState

    /** No recognizer on the device. */
    object Unavailable : SpeechUiState
    object NoPermission : SpeechUiState
}

/** The device an answer was read from, on the server of its catalog. */
data class VoiceAskAgain(
    val subject: VoiceSubject, val key: VoiceKey, val name: String, val family: DeviceFamily,
    val serverId: String?, val serverName: String?,
)

val SpeechUiState.question: Boolean
    get() = this is SpeechUiState.Reading || this is SpeechUiState.Which || this is SpeechUiState.Answer

enum class RoomProblem { EMPTY, NO_LIGHTS, TOO_MANY, NO_VALUE, UNCHECKED }

/** A command is on its way: nothing else is started. */
val SpeechUiState.busy: Boolean
    get() = this is SpeechUiState.Sending || this is SpeechUiState.UndoSending || this is SpeechUiState.SendingMany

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

    /** The command that was just sent can be saved as a phrase. */
    data class SaveOffer(val offer: VoiceSaveOffer) : SpeechEvent

    /** A phrase was confirmed: it cannot be offered a second time while it is saved. */
    object SaveStarted : SpeechEvent
    /** Saving was tried: [note] says what became of it; [offer] is kept when nothing was saved. */
    data class Saved(val offer: VoiceSaveOffer, val note: String, val saved: Boolean) : SpeechEvent

    /** The next state of a question: only a question state is taken. */
    data class Question(val next: SpeechUiState) : SpeechEvent
    data class RecognizerError(val kind: SpeechErrorKind) : SpeechEvent

    /** Capture mode: the phrase that was heard, for the settings to store. */
    data class Captured(val text: String, val exists: Boolean) : SpeechEvent

    /** The plan the built-in commands made of what was heard; [fallback] is what to show when there is nothing to run or ask. */
    data class Template(
        val plan: VoicePlan,
        val fallback: SpeechMatch.NotFound,
        val serverId: String?,
        val serverName: String?,
        /** For a [VoicePlan.Ask] with rooms: what switching each of them comes to, in the same order. */
        val roomPlans: List<VoiceRoomPlan> = emptyList(),
    ) : SpeechEvent

    /** The commands shown are confirmed. */
    object RunSeveral : SpeechEvent

    /** The commands shown can no longer be run as shown: none of them is. */
    data class SeveralRefused(val part: String, val problem: VoiceSplitProblem) : SpeechEvent

    /** A room was chosen from what was asked and is being read again. */
    object RoomChecking : SpeechEvent

    /** The room chosen from what was asked, planned again from the catalog; [plan] is null when it could not be. */
    data class RoomChosen(val name: String, val plan: VoiceRoomPlan?, val on: Boolean) : SpeechEvent

    /** [done] members of the running room were tried. */
    data class RoomProgress(val done: Int) : SpeechEvent
    object RoomStop : SpeechEvent
    data class RoomDone(val result: VoiceRoomResult) : SpeechEvent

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
        if (state is SpeechUiState.SendingMany) {
            return when (event) {
                is SpeechEvent.RoomProgress -> state.copy(done = event.done)
                SpeechEvent.RoomStop -> state.copy(stopping = true)
                is SpeechEvent.RoomDone -> SpeechUiState.SentMany(state.name, state.scope, state.action, event.result)
                else -> state
            }
        }
        return when (event) {
            SpeechEvent.Start -> SpeechUiState.Listening
            SpeechEvent.EndOfSpeech -> if (state is SpeechUiState.Listening) SpeechUiState.Processing else state
            SpeechEvent.Cancel -> when {
                state.recognizing() || state is SpeechUiState.Reading -> SpeechUiState.Idle
                // the wait for the room is dropped with it
                state is SpeechUiState.Asking && state.checking -> state.copy(checking = false)
                else -> state
            }
            SpeechEvent.RoomChecking ->
                if (state is SpeechUiState.Asking) state.copy(checking = true, changed = false) else state
            is SpeechEvent.SaveOffer -> if (state is SpeechUiState.Sent) state.copy(save = event.offer) else state
            SpeechEvent.SaveStarted -> if (state is SpeechUiState.Sent) state.copy(save = null, saving = true) else state
            is SpeechEvent.Saved -> {
                val keep = event.offer.takeUnless { event.saved }
                when (state) {
                    is SpeechUiState.Sent -> state.copy(save = keep, note = event.note, saving = false)
                    // the process died while the dialog was open
                    SpeechUiState.Idle -> SpeechUiState.Sent(event.offer.name, SpeechAction.TOGGLE, save = keep, note = event.note)
                    else -> state
                }
            }
            is SpeechEvent.Question ->
                if ((state.recognizing() || state.question) && event.next.question) event.next else state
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
            is SpeechEvent.RoomChosen -> when {
                state !is SpeechUiState.Asking -> state
                event.plan == null -> SpeechUiState.RoomIssue(event.name, RoomProblem.UNCHECKED)
                else -> offeredAgain(state, event.plan) ?: room(event.plan, event.on)
            }
            is SpeechEvent.RoomProgress, SpeechEvent.RoomStop, is SpeechEvent.RoomDone -> state
            is SpeechEvent.SeveralRefused ->
                if (state is SpeechUiState.Several) SpeechUiState.NotAll(event.part, event.problem) else state
            SpeechEvent.RunSeveral ->
                if (state is SpeechUiState.Several)
                    SpeechUiState.SendingMany("", null, SpeechAction.TOGGLE, 0, state.steps.size, state.skipped)
                else state
        }
    }

    /** [asking] with the room as it is now, when switching it would reach other members than the choice showed; else null. */
    private fun offeredAgain(asking: SpeechUiState.Asking, plan: VoiceRoomPlan): SpeechUiState? {
        if (plan !is VoiceRoomPlan.Ready) return null
        fun chosen(c: VoiceChoice) = c.key == VoiceKey(VoiceTargetKind.ROOM, plan.room.idx) && c.scope == plan.scope
        val choice = asking.choices.firstOrNull(::chosen) ?: return null
        val now = roomChoice(plan.room, plan.scope, plan)
        if (choice.members.toSet() == now.members.toSet()) return null
        return asking.copy(choices = asking.choices.map { if (chosen(it)) now else it }, checking = false, changed = true)
    }

    private fun roomChoice(room: VoiceRoom, scope: VoiceRoomScope, ready: VoiceRoomPlan.Ready?) = VoiceChoice(
        VoiceKey(VoiceTargetKind.ROOM, room.idx), room.name, scope, ready?.steps?.size ?: 0, ready?.skipped ?: 0,
        ready?.steps?.map { it.key.idx }.orEmpty(),
    )

    private fun room(plan: VoiceRoomPlan, on: Boolean): SpeechUiState = when (plan) {
        is VoiceRoomPlan.Ready -> SpeechUiState.SendingMany(
            plan.room.name, plan.scope, if (on) SpeechAction.ON else SpeechAction.OFF, 0, plan.steps.size, plan.skipped,
        )
        is VoiceRoomPlan.Refused -> SpeechUiState.Refused(plan.name, plan.reason)
        is VoiceRoomPlan.Empty -> SpeechUiState.RoomIssue(plan.name, if (plan.noLights) RoomProblem.NO_LIGHTS else RoomProblem.EMPTY)
        is VoiceRoomPlan.TooMany -> SpeechUiState.RoomIssue(plan.name, RoomProblem.TOO_MANY, plan.count)
        is VoiceRoomPlan.NoValue -> SpeechUiState.RoomIssue(plan.name, RoomProblem.NO_VALUE)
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
            is VoicePlan.Ask -> {
                val rooms = plan.rooms.mapIndexed { i, r ->
                    roomChoice(r.room, r.scope, event.roomPlans.getOrNull(i) as? VoiceRoomPlan.Ready)
                }
                val choices = rooms + plan.choices.map { VoiceChoice(it.key, it.name) }
                if (choices.isEmpty()) fallback
                else SpeechUiState.Asking(event.fallback.heard, plan.intent, choices, event.serverId, event.serverName, plan.value)
            }
            is VoicePlan.Refused -> SpeechUiState.Refused(plan.name, plan.reason)
            is VoicePlan.Rejected -> SpeechUiState.Rejected(plan.name, plan.value, plan.problem)
            is VoicePlan.Room -> room(plan.result, plan.on)
            is VoicePlan.None -> fallback
            is VoicePlan.Several -> SpeechUiState.Several(
                event.fallback.heard, plan.lines, plan.steps, plan.skipped, event.serverId, event.serverName,
            )
            is VoicePlan.NotAll -> SpeechUiState.NotAll(plan.part, plan.problem)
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
