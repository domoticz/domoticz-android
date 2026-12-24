package nl.hnogames.domoticz.speech

import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.app.Dialog
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.widget.ImageView
import android.widget.TextView
import androidx.core.os.bundleOf
import androidx.core.view.forEach
import androidx.fragment.app.FragmentManager
import androidx.lifecycle.ViewModelProvider
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.android.material.button.MaterialButton
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.color.MaterialColors
import com.google.android.material.floatingactionbutton.FloatingActionButton
import com.google.android.material.progressindicator.CircularProgressIndicator
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.ui.triggers.TriggerMasterPrefs
import nl.hnogames.domoticz.ui.triggers.TriggerTexts
import nl.hnogames.domoticz.containers.SpeechInfo
import nl.hnogames.domoticz.permissions.PermissionManager
import nl.hnogames.domoticz.ui.dialog.TextInputDialogFragment
import nl.hnogames.domoticz.utils.SharedPrefUtil
import nl.hnogames.domoticz.utils.TalkBackUtil
import java.util.Locale
import nl.hnogames.domoticz.ui.device.detail.SheetShow

/**
 * Bottom sheet of the speech control: the mic with its level halo, what was heard, the command that runs and chips to
 * run a command by hand. Listening starts when the sheet opens. The recognizer lives in [SpeechViewModel], so a
 * rotation keeps listening. A sent command posts [RESULT_KEY] to the activity ([listen]) and closes the sheet.
 */
class SpeechSheet : BottomSheetDialogFragment() {
    private lateinit var model: SpeechViewModel
    private val handler = Handler(Looper.getMainLooper())
    private var pulse: ObjectAnimator? = null
    private var halo: View? = null
    private var levelSeen = false

    /** The state before the one shown had an undo on offer (it ran out, or was taken). */
    private var undoWasOffered = false
    private val startPulse = Runnable { pulseOn() }
    private val closeAfterSent = object : Runnable {
        override fun run() {
            // the dialog for a phrase is a child of this sheet: wait for it
            if (isAdded && childFragmentManager.findFragmentByTag(TAG_SAVE) != null) handler.postDelayed(this, VoiceUndoPlan.WINDOW_MS)
            else dismissAllowingStateLoss()
        }
    }

    override fun getTheme(): Int = R.style.AppTheme_BottomSheetDialog

    private var talkBack: TalkBackUtil? = null
    private var readout: SpeechReadout? = null

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val dialog = super.onCreateDialog(savedInstanceState)
        (dialog as? BottomSheetDialog)?.behavior?.apply {
            skipCollapsed = true
            state = BottomSheetBehavior.STATE_EXPANDED
        }
        return dialog
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View =
        inflater.inflate(R.layout.sheet_speech, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        model = ViewModelProvider(this)[SpeechViewModel::class.java]
        val capture = arguments?.getBoolean(ARG_CAPTURE) == true
        model.captureMode = capture
        val saveButton = view.findViewById<MaterialButton>(R.id.speech_save_as)
        saveButton.setOnClickListener { showSaveAs() }
        TextInputDialogFragment.listen(childFragmentManager, viewLifecycleOwner, KEY_SAVE) { model.saveAs(it) }
        // delivered through the view's lifecycle, so the model never holds an activity; a send that ends while
        // there is no view (rotation) is delivered by the next view
        model.sent.observe(viewLifecycleOwner) { pending ->
            if (pending == true) {
                model.consumeSent()
                parentFragmentManager.setFragmentResult(RESULT_KEY, Bundle())
            }
        }

        val haloView = view.findViewById<View>(R.id.speech_halo)
        halo = haloView
        val mic = view.findViewById<FloatingActionButton>(R.id.speech_mic)
        val status = view.findViewById<TextView>(R.id.speech_status)
        val partial = view.findViewById<TextView>(R.id.speech_partial)
        val resultRow = view.findViewById<View>(R.id.speech_result)
        val resultName = view.findViewById<TextView>(R.id.speech_result_name)
        val resultAction = view.findViewById<TextView>(R.id.speech_result_action)
        val progress = view.findViewById<CircularProgressIndicator>(R.id.speech_result_progress)
        val icon = view.findViewById<ImageView>(R.id.speech_result_icon)
        val tryAgain = view.findViewById<MaterialButton>(R.id.speech_try_again)
        val useButton = view.findViewById<MaterialButton>(R.id.speech_use)
        val askAgain = view.findViewById<MaterialButton>(R.id.speech_ask_again)
        val undoButton = view.findViewById<MaterialButton>(R.id.speech_undo)
        val commandsLabel = view.findViewById<View>(R.id.speech_commands_label)
        val openSettings = view.findViewById<MaterialButton>(R.id.speech_open_settings)
        val suggestionsLabel = view.findViewById<TextView>(R.id.speech_suggestions_label)
        val suggestions = view.findViewById<ChipGroup>(R.id.speech_suggestions)
        val commands = view.findViewById<ChipGroup>(R.id.speech_commands)
        val commandsEmpty = view.findViewById<TextView>(R.id.speech_commands_empty)

        mic.setOnClickListener { model.toggleListening() }
        tryAgain.setOnClickListener { model.start() }
        askAgain.setOnClickListener { model.askAgain() }
        val roomProgress = view.findViewById<TextView>(R.id.speech_room_progress)
        val stopRoom = view.findViewById<MaterialButton>(R.id.speech_room_stop)
        stopRoom.setOnClickListener { model.stopRoom() }
        val runAll = view.findViewById<MaterialButton>(R.id.speech_run_all)
        runAll.setOnClickListener { model.runSeveral() }
        undoButton.setOnClickListener {
            undoButton.isEnabled = false // a second tap must not undo twice
            model.undo()
        }
        useButton.setOnClickListener {
            val captured = model.current as? SpeechUiState.Captured ?: return@setOnClickListener
            useButton.isEnabled = false // a second tap must not deliver the result twice
            parentFragmentManager.setFragmentResult(CAPTURE_KEY, bundleOf(EXTRA_TEXT to captured.text))
            dismissAllowingStateLoss()
        }
        openSettings.setOnClickListener { PermissionManager.openAppSettings(requireContext()) }

        fun chip(info: SpeechInfo): Chip = Chip(requireContext()).apply {
            text = info.name
            setOnClickListener { model.run(info) }
        }

        val enabled = model.commands().take(MAX_COMMANDS)
        enabled.forEach { commands.addView(chip(it)) }
        commands.visibility = if (capture || enabled.isEmpty()) View.GONE else View.VISIBLE
        commandsEmpty.visibility = if (capture || enabled.isNotEmpty()) View.GONE else View.VISIBLE
        // without saved phrases the built-in commands are the hint, and there is no list of commands to label
        val templates = !capture && SharedPrefUtil(requireContext()).isSpeechTemplatesEnabled
        if (enabled.isEmpty() && templates) {
            commandsEmpty.setText(R.string.speech_tpl_hint)
            commandsLabel.visibility = View.GONE
        }
        if (capture) commandsLabel.visibility = View.GONE
        val routinesUnreadable = !capture && model.routinesUnreadable()
        if (routinesUnreadable) {
            commandsEmpty.setText(R.string.speech_routines_unreadable)
            commandsEmpty.visibility = View.VISIBLE
        }

        fun actionLabel(action: SpeechAction) = getString(
            when (action) {
                SpeechAction.ON -> R.string.button_state_on
                SpeechAction.OFF -> R.string.button_state_off
                SpeechAction.TOGGLE -> R.string.speech_toggle
            }
        )

        fun errorText(kind: SpeechErrorKind) = getString(
            when (kind) {
                SpeechErrorKind.NETWORK ->
                    if (capture) R.string.speech_network_error_capture else R.string.speech_network_error
                SpeechErrorKind.BUSY -> R.string.speech_busy
                SpeechErrorKind.LANGUAGE -> R.string.speech_not_available
                else -> R.string.speech_no_result
            }
        )

        model.state.observe(viewLifecycleOwner) { state ->
            val listening = state is SpeechUiState.Listening || state is SpeechUiState.Processing
            val routine = state as? SpeechUiState.Routine
            val sending = state.busy
            val many = state as? SpeechUiState.SendingMany
            val done = state as? SpeechUiState.SentMany
            val issue = state as? SpeechUiState.RoomIssue
            val undoOffered = state is SpeechUiState.Sent && state.undoUntil != null
            handler.removeCallbacks(closeAfterSent)
            handler.removeCallbacks(startPulse)
            if (listening) {
                // no level events within a moment: a slow pulse stands in for the level
                if (state is SpeechUiState.Processing) pulseOn() else if (!levelSeen) handler.postDelayed(startPulse, NO_LEVEL_MS)
            } else {
                pulseOff()
                haloRest()
                levelSeen = false
            }
            mic.setImageResource(if (listening) R.drawable.mic_24px else R.drawable.mic_none_24px)
            mic.contentDescription = getString(if (listening) R.string.speech_mic_stop_description else R.string.speech_mic_start_description)
            mic.isEnabled = !sending
            commands.forEach { it.isEnabled = !sending }
            suggestions.forEach { it.isEnabled = !sending }

            val statusText: CharSequence = when (state) {
                SpeechUiState.Idle -> getString(R.string.speech_tap_to_speak)
                SpeechUiState.Listening -> getString(R.string.speech_listening)
                SpeechUiState.Processing -> getString(R.string.speech_processing)
                is SpeechUiState.Sending -> ""
                is SpeechUiState.Routine -> state.message
                is SpeechUiState.Sent -> getString(R.string.speech_sent)
                is SpeechUiState.UndoSending -> ""
                is SpeechUiState.Undone -> getString(R.string.speech_undone)
                is SpeechUiState.UndoFailed -> getString(R.string.speech_undo_failed)
                is SpeechUiState.Failed -> getString(R.string.speech_send_failed)
                is SpeechUiState.NotUnderstood -> getString(R.string.speech_not_understood)
                is SpeechUiState.Disabled -> getString(R.string.Speech_disabled)
                is SpeechUiState.Asking -> getString(
                    when {
                        state.checking -> R.string.speech_room_checking
                        state.changed -> R.string.speech_room_changed
                        else -> R.string.speech_tpl_choose
                    }
                )
                is SpeechUiState.SendingMany -> when (state.scope) {
                    null -> getString(R.string.speech_multi_sending)
                    VoiceRoomScope.LIGHTS -> getString(R.string.speech_room_sending_lights, state.name)
                    VoiceRoomScope.ALL -> getString(R.string.speech_room_sending_all, state.name)
                }
                is SpeechUiState.SentMany -> getString(
                    when {
                        state.result.complete ->
                            if (state.scope == null) R.string.speech_multi_done else R.string.speech_room_done
                        state.result.stopped -> R.string.speech_room_stopped
                        else -> R.string.speech_room_partly
                    }
                )
                is SpeechUiState.RoomIssue -> roomIssueText(state)
                is SpeechUiState.Several -> getString(R.string.speech_multi_check)
                is SpeechUiState.NotAll -> notAllText(state)
                is SpeechUiState.Rejected -> SpeechValueTexts.of(model.textContext(), state.problem)
                is SpeechUiState.Refused -> getString(
                    if (state.reason == VoiceRefusal.PROTECTED) R.string.speech_refused_protected else R.string.speech_refused_lock
                )
                is SpeechUiState.Captured -> getString(if (state.exists) R.string.Speech_exists else nl.hnogames.domoticzapi.R.string.Speech_found)
                is SpeechUiState.Error -> errorText(state.kind)
                SpeechUiState.Unavailable -> getString(R.string.speech_not_available)
                SpeechUiState.NoPermission -> getString(R.string.speech_permission_needed)
                is SpeechUiState.Reading -> getString(R.string.speech_ask_reading)
                is SpeechUiState.Which -> whichText(state)
                is SpeechUiState.Answer -> state.text
            }
            // set only when it changes, so a room run is not announced again at every step
            if (status.text.toString() != statusText.toString()) status.text = statusText
            // a polite live region: the phrase is read out with the status
            status.contentDescription = when {
                state is SpeechUiState.Captured ->
                    getString(R.string.speech_heard, state.text).trimEnd('.', ' ') + ". " + status.text.toString().trim()
                state is SpeechUiState.Answer && state.age != null -> answerSpoken(state.text, state.age)
                else -> null
            }
            status.visibility = if (status.text.isEmpty()) View.GONE else View.VISIBLE

            val partialText = when (state) {
                is SpeechUiState.NotUnderstood -> listOfNotNull(
                    getString(R.string.speech_heard, state.heard),
                    // the phrase that was said may be one of the routines'
                    if (routinesUnreadable) getString(R.string.speech_routines_unreadable) else null,
                ).joinToString("\n")
                is SpeechUiState.Failed -> state.reason // only the server's own message, empty otherwise
                is SpeechUiState.UndoFailed -> state.reason
                is SpeechUiState.Disabled -> state.name
                is SpeechUiState.Asking -> getString(R.string.speech_heard, state.heard)
                is SpeechUiState.Refused -> state.name
                is SpeechUiState.Rejected -> state.name + " " + state.value.display()
                is SpeechUiState.Captured -> state.text
                is SpeechUiState.SentMany -> roomResultText(state.result)
                is SpeechUiState.Several -> severalText(state)
                is SpeechUiState.Reading -> getString(R.string.speech_heard, state.heard)
                is SpeechUiState.Which -> getString(R.string.speech_heard, state.heard)
                is SpeechUiState.Answer -> listOfNotNull(state.age, getString(R.string.speech_heard, state.heard)).joinToString("\n")
                is SpeechUiState.Sent -> state.note.orEmpty()
                else -> if (listening) model.partial.value.orEmpty() else ""
            }
            if (partial.text.toString() != partialText) partial.text = partialText
            partial.visibility = if (partialText.isEmpty()) View.GONE else View.VISIBLE
            // the status already says an answer's age, so a screen reader does not read it here again
            partial.contentDescription = if (state is SpeechUiState.Answer && state.age != null)
                getString(R.string.speech_heard, state.heard) else null

            val name: String?
            val action: SpeechAction?
            val value: String?
            when (state) {
                is SpeechUiState.Sending -> { name = state.name; action = state.action; value = state.value }
                is SpeechUiState.Sent -> { name = state.name; action = state.action; value = state.value }
                is SpeechUiState.Failed -> { name = state.name; action = state.action; value = state.value }
                is SpeechUiState.UndoSending -> { name = state.name; action = null; value = state.value }
                is SpeechUiState.Undone -> { name = state.name; action = null; value = null }
                is SpeechUiState.UndoFailed -> { name = state.name; action = null; value = null }
                is SpeechUiState.SendingMany -> { name = state.name; action = state.action.takeIf { state.scope != null }; value = null }
                is SpeechUiState.SentMany -> { name = state.name; action = state.action.takeIf { state.scope != null }; value = null }
                else -> { name = null; action = null; value = null }
            }
            val checking = (state as? SpeechUiState.Asking)?.checking == true
            val refused = state is SpeechUiState.Refused || state is SpeechUiState.Rejected || issue != null ||
                state is SpeechUiState.NotAll
            resultRow.visibility = if (name != null || refused || routine != null || checking) View.VISIBLE else View.GONE
            // a screen reader says the result in one phrase ("Kitchen light set to 40 %")
            resultRow.contentDescription = if (state is SpeechUiState.Sent && name != null && value != null)
                getString(R.string.speech_value_set_description, name, value) else null
            if (name != null) {
                resultName.text = name
                resultAction.text = value ?: action?.let { actionLabel(it) }.orEmpty()
            } else if (refused || routine != null || checking) {
                // the text is in the lines above; the row only carries the icon
                resultName.text = ""
                resultAction.text = ""
            }
            progress.visibility = if (sending || checking || routine?.tone == RoutineTone.BUSY) View.VISIBLE else View.GONE
            when (state) {
                is SpeechUiState.Sent, is SpeechUiState.Undone -> {
                    icon.setImageResource(R.drawable.check_24px)
                    icon.setColorFilter(MaterialColors.getColor(icon, androidx.appcompat.R.attr.colorPrimary))
                    icon.visibility = View.VISIBLE
                    // an offered undo keeps the sheet open until it runs out; the sheet closes as soon as it does
                    val sent = state as? SpeechUiState.Sent
                    val closeIn = VoiceUndoPlan.closeIn(
                        sent?.undoUntil?.let { it - SystemClock.elapsedRealtime() }, undoWasOffered,
                        sent?.save != null || sent?.saving == true || sent?.note != null, CLOSE_AFTER_SENT_MS,
                    )
                    handler.postDelayed(closeAfterSent, closeIn)
                }
                is SpeechUiState.SentMany -> {
                    val ok = state.result.complete
                    if (!ok) {
                        icon.contentDescription = getString(R.string.speech_result_error_description)
                        icon.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
                    }
                    icon.setImageResource(if (ok) R.drawable.check_24px else R.drawable.error_outline_24px)
                    icon.setColorFilter(
                        MaterialColors.getColor(icon, if (ok) androidx.appcompat.R.attr.colorPrimary else androidx.appcompat.R.attr.colorError)
                    )
                    icon.visibility = View.VISIBLE
                    // anything that was not switched stays on screen to be read
                    // nor is a result that is being read out cut off by closing
                    if (ok && !SharedPrefUtil(requireContext()).isTalkBackEnabled) handler.postDelayed(closeAfterSent, CLOSE_AFTER_SENT_MS)
                }
                is SpeechUiState.Failed, is SpeechUiState.UndoFailed, is SpeechUiState.Refused, is SpeechUiState.Rejected,
                is SpeechUiState.RoomIssue, is SpeechUiState.NotAll -> {
                    icon.setImageResource(R.drawable.error_outline_24px)
                    icon.setColorFilter(MaterialColors.getColor(icon, androidx.appcompat.R.attr.colorError))
                    icon.visibility = View.VISIBLE
                    // the row has no text of its own for a refusal: the icon says it is an error
                    icon.contentDescription = getString(R.string.speech_result_error_description)
                    icon.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
                }
                is SpeechUiState.Routine -> if (state.tone == RoutineTone.BUSY) icon.visibility = View.GONE else {
                    val ok = state.tone == RoutineTone.DONE
                    icon.setImageResource(if (ok) R.drawable.check_24px else R.drawable.error_outline_24px)
                    icon.setColorFilter(
                        MaterialColors.getColor(icon, if (ok) androidx.appcompat.R.attr.colorPrimary else androidx.appcompat.R.attr.colorError)
                    )
                    icon.visibility = View.VISIBLE
                }
                else -> icon.visibility = View.GONE
            }
            if (routine != null) speak(routine.message)
            if (done != null) speak("$statusText. $partialText")
            if (issue != null || state is SpeechUiState.NotAll) speak(statusText.toString())
            if (state is SpeechUiState.Several) speak("$statusText $partialText")
            runAll.visibility = if (state is SpeechUiState.Several) View.VISIBLE else View.GONE
            (state as? SpeechUiState.Sent)?.note?.let { if (partial.tag != it) speak(it) }
            partial.tag = (state as? SpeechUiState.Sent)?.note
            saveButton.visibility = if ((state as? SpeechUiState.Sent)?.save != null) View.VISIBLE else View.GONE
            roomProgress.text = many?.let { getString(R.string.speech_room_progress, it.done, it.total) }.orEmpty()
            roomProgress.visibility = if (many != null) View.VISIBLE else View.GONE
            stopRoom.visibility = if (many != null) View.VISIBLE else View.GONE
            stopRoom.isEnabled = many?.stopping == false
            undoWasOffered = undoOffered
            undoButton.visibility = if (undoOffered) View.VISIBLE else View.GONE
            if (undoOffered) undoButton.isEnabled = true
            if (state !is SpeechUiState.Failed && state !is SpeechUiState.UndoFailed && state !is SpeechUiState.Refused &&
                state !is SpeechUiState.Rejected && state !is SpeechUiState.NotAll && issue == null && done?.result?.complete != false
            ) {
                icon.contentDescription = null
                icon.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }

            tryAgain.visibility = if (state is SpeechUiState.Error || state is SpeechUiState.NotUnderstood || state is SpeechUiState.Failed ||
                state is SpeechUiState.UndoFailed ||
                state is SpeechUiState.Captured || state is SpeechUiState.Asking || state.question && state !is SpeechUiState.Reading ||
                state is SpeechUiState.Refused || state is SpeechUiState.Rejected ||
                issue != null || done?.result?.complete == false || state is SpeechUiState.Several || state is SpeechUiState.NotAll)
                View.VISIBLE else View.GONE
            askAgain.visibility = if ((state as? SpeechUiState.Answer)?.again != null) View.VISIBLE else View.GONE
            when (state) {
                is SpeechUiState.Listening -> stopSpeaking()
                is SpeechUiState.Answer -> speak(answerSpoken(state.text, state.age))
                is SpeechUiState.Which -> speak(
                    (listOf(whichText(state)) + state.choices.map { it.name }).joinToString(", ")
                )
                else -> {}
            }
            useButton.visibility = if (state is SpeechUiState.Captured && !state.exists) View.VISIBLE else View.GONE
            openSettings.visibility = if (state is SpeechUiState.NoPermission) View.VISIBLE else View.GONE

            suggestions.removeAllViews()
            if (!capture && state is SpeechUiState.NotUnderstood && state.suggestions.isNotEmpty()) {
                state.suggestions.forEach { suggestions.addView(chip(it)) }
                suggestions.visibility = View.VISIBLE
                suggestionsLabel.visibility = View.VISIBLE
                suggestionsLabel.setText(R.string.speech_did_you_mean)
            } else if (!capture && state is SpeechUiState.Asking) {
                val labels = VoiceSend.choiceLabels(state.choices)
                labels.forEachIndexed { i, label ->
                    suggestions.addView(Chip(requireContext()).apply {
                        text = state.choices[i].scope?.let { roomChipText(label, it, state.choices[i]) } ?: label
                        isEnabled = !sending && !state.checking
                        setOnClickListener { model.choose(i) }
                    })
                }
                suggestions.visibility = View.VISIBLE
                suggestionsLabel.setText(R.string.speech_tpl_choose)
                suggestionsLabel.visibility = View.VISIBLE
            } else if (state is SpeechUiState.Which) {
                VoiceSend.choiceLabels(state.choices).forEachIndexed { i, label ->
                    suggestions.addView(Chip(requireContext()).apply {
                        text = label
                        setOnClickListener { model.choose(i) }
                    })
                }
                suggestions.visibility = View.VISIBLE
                suggestionsLabel.visibility = View.GONE
            } else {
                suggestions.visibility = View.GONE
                suggestionsLabel.visibility = View.GONE
            }
        }
        model.partial.observe(viewLifecycleOwner) { text ->
            val s = model.current
            if (s is SpeechUiState.Listening || s is SpeechUiState.Processing) {
                partial.text = text
                partial.visibility = if (text.isEmpty()) View.GONE else View.VISIBLE
            }
        }
        model.level.observe(viewLifecycleOwner) { level ->
            if (model.current !is SpeechUiState.Listening || level <= 0f) return@observe
            levelSeen = true
            handler.removeCallbacks(startPulse)
            handler.postDelayed(startPulse, NO_LEVEL_MS)
            pulseOff()
            val scale = 1f + HALO_GROWTH * level.coerceIn(0f, 1f)
            // ignore tiny jitter so the halo stays calm
            if (kotlin.math.abs(scale - haloView.scaleX) < MIN_SCALE_STEP && haloView.alpha == HALO_ALPHA) return@observe
            haloView.animate().alpha(HALO_ALPHA).scaleX(scale).scaleY(scale)
                .setDuration(LEVEL_ANIM_MS).setInterpolator(DecelerateInterpolator()).start()
        }

        // a rotation keeps the recognizer that runs; a sheet that is restored without it starts idle
        if (savedInstanceState == null) model.start()
    }

    private fun whichText(state: SpeechUiState.Which): String = listOfNotNull(
        getString(R.string.speech_tpl_choose),
        if (state.more) getString(R.string.speech_ask_more) else null,
    ).joinToString("\n")

    private fun showSaveAs() {
        val offer = model.saving() ?: return
        var explain = getString(R.string.speech_save_as_explain, offer.name, offer.word)
        // as the add flow of the hub says
        if (!TriggerMasterPrefs.isOn(requireContext(), TriggerKind.SPEECH)) explain += "\n\n" +
            getString(R.string.trigger_add_master_off, TriggerTexts.kindName(requireContext(), TriggerKind.SPEECH))
        TextInputDialogFragment.show(
            childFragmentManager, TAG_SAVE, KEY_SAVE, getString(R.string.speech_save_as),
            explain, getString(R.string.speech_save_as_hint),
            offer.phrase, requireNonBlank = true, phraseRule = true,
        )
    }

    /** One line for each part, then what was heard. */
    private fun severalText(state: SpeechUiState.Several): String {
        val lines = state.lines.map { line ->
            val action = when (val a = line.action) {
                VoiceAction.On -> getString(R.string.button_state_on)
                VoiceAction.Off -> getString(R.string.button_state_off)
                is VoiceAction.Value -> a.value.display()
            }
            val name = if (line.room) getString(
                R.string.speech_room_chip_count, getString(R.string.speech_room_chip_lights, line.name), line.count,
            ) else line.name
            getString(R.string.speech_multi_line, name, action)
        }
        val skipped = if (state.skipped > 0) getString(R.string.speech_room_skipped, state.skipped) else null
        return (lines + listOfNotNull(skipped, getString(R.string.speech_heard, state.heard))).joinToString("\n")
    }

    private fun notAllText(state: SpeechUiState.NotAll): String {
        val reason = when (state.problem) {
            VoiceSplitProblem.UNCLEAR -> R.string.speech_multi_unclear
            VoiceSplitProblem.QUESTION -> R.string.speech_multi_question
            VoiceSplitProblem.EVERYTHING -> R.string.speech_multi_everything
            VoiceSplitProblem.PHRASE -> R.string.speech_multi_phrase
            VoiceSplitProblem.LOCK -> R.string.speech_refused_lock
            VoiceSplitProblem.PROTECTED -> R.string.speech_refused_protected
            VoiceSplitProblem.CONFLICT -> R.string.speech_multi_conflict
            VoiceSplitProblem.SCENE_OR_GROUP -> R.string.speech_multi_scene_group
            VoiceSplitProblem.NUMBER -> R.string.speech_multi_number
            VoiceSplitProblem.CHANGED -> R.string.speech_multi_changed
            VoiceSplitProblem.TOO_MANY_PARTS -> return getString(R.string.speech_multi_too_many_parts, VoiceSplit.MAX_PARTS)
            VoiceSplitProblem.TOO_MANY -> return getString(R.string.speech_multi_too_many, VoiceRooms.MAX_STEPS)
        }
        return getString(R.string.speech_multi_refused, state.part, getString(reason))
    }

    private fun roomChipText(label: String, scope: VoiceRoomScope, choice: VoiceChoice): String {
        var text = getString(if (scope == VoiceRoomScope.LIGHTS) R.string.speech_room_chip_lights else R.string.speech_room_chip_all, label)
        if (choice.count > 0) text = getString(R.string.speech_room_chip_count, text, choice.count)
        if (choice.skipped > 0) text = getString(R.string.speech_room_chip_skipped, text, choice.skipped)
        return text
    }

    private fun roomIssueText(issue: SpeechUiState.RoomIssue): String = when (issue.problem) {
        RoomProblem.EMPTY -> getString(R.string.speech_room_empty, issue.name)
        RoomProblem.NO_LIGHTS -> getString(R.string.speech_room_no_lights, issue.name)
        RoomProblem.TOO_MANY -> getString(R.string.speech_room_too_many, issue.name, issue.count, VoiceRooms.MAX_STEPS)
        RoomProblem.NO_VALUE -> getString(R.string.speech_room_no_value, issue.name)
        RoomProblem.UNCHECKED -> getString(R.string.speech_room_unchecked, issue.name)
    }

    private fun roomResultText(result: VoiceRoomResult): String = listOfNotNull(
        getString(R.string.speech_room_switched, result.switched),
        if (result.already > 0) getString(R.string.speech_room_already, result.already) else null,
        if (result.skipped > 0) getString(R.string.speech_room_skipped, result.skipped) else null,
        *skippedLines(result).toTypedArray(),
        if (result.failed > 0) getString(R.string.speech_room_failed, result.failed, result.failedNames.joinToString(", ")) else null,
        if (result.notSent > 0) getString(R.string.speech_room_not_sent, result.notSent) else null,
    ).joinToString("\n")

    /** The first few of what was skipped during the run, each with why, and how many the rooms left out. */
    private fun skippedLines(result: VoiceRoomResult): List<String> {
        val named = result.skippedNames
        val lines = named.take(MAX_SKIPPED_NAMES).map {
            val why = when (it.why) {
                VoiceSkip.LOCK -> R.string.speech_skip_lock
                VoiceSkip.PROTECTED -> R.string.speech_skip_protected
                VoiceSkip.SCENE_MEMBER -> R.string.speech_skip_scene
                VoiceSkip.VALUE -> R.string.speech_skip_value
                VoiceSkip.OTHER -> R.string.speech_skip_other
            }
            getString(R.string.speech_skip_line, it.name, getString(why))
        }.toMutableList()
        if (named.size > MAX_SKIPPED_NAMES) lines.add(getString(R.string.speech_skip_more, named.size - MAX_SKIPPED_NAMES))
        val before = result.skipped - named.size
        if (before > 0) lines.add(getString(R.string.speech_skip_planned, before))
        return lines
    }

    private fun pulseOn() {
        val h = halo ?: return
        if (pulse?.isRunning == true) return
        h.animate().cancel()
        pulse = ObjectAnimator.ofPropertyValuesHolder(
            h,
            PropertyValuesHolder.ofFloat(View.SCALE_X, 1f, PULSE_MAX_SCALE),
            PropertyValuesHolder.ofFloat(View.SCALE_Y, 1f, PULSE_MAX_SCALE),
            PropertyValuesHolder.ofFloat(View.ALPHA, HALO_ALPHA, 0.12f)
        ).apply {
            duration = PULSE_MS
            repeatCount = ObjectAnimator.INFINITE
            repeatMode = ObjectAnimator.REVERSE
            interpolator = AccelerateDecelerateInterpolator()
            start()
        }
    }

    private fun pulseOff() {
        pulse?.cancel()
        pulse = null
    }

    private fun haloRest() {
        halo?.animate()?.alpha(0f)?.scaleX(1f)?.scaleY(1f)?.setDuration(LEVEL_ANIM_MS)?.setInterpolator(DecelerateInterpolator())?.start()
    }

    override fun onResume() {
        super.onResume()
        // back from the settings (permission) or after the recognizer got installed
        if (::model.isInitialized) model.recheck()
    }

    override fun onStop() {
        super.onStop()
        // the app went to the background: no microphone there
        if (::model.isInitialized && activity?.isChangingConfigurations != true) model.cancel()
    }

    override fun onDismiss(dialog: android.content.DialogInterface) {
        // DialogFragment calls this by hand when the view is destroyed by a rotation: listening goes on then
        if (::model.isInitialized && activity?.isChangingConfigurations != true) {
            model.cancel()
            // nothing is shown of a room run any more: the device being switched is finished, no other one is started
            model.stopRoom()
        }
        super.onDismiss(dialog)
    }

    /** Nothing is read out while the microphone listens. */
    private fun stopSpeaking() {
        talkBack?.Stop()
        talkBack = null
        readout = null
    }

    /** Reads [message] out when the app is set to speak; nothing otherwise. */
    private fun speak(message: String) {
        val prefs = SharedPrefUtil(requireContext())
        if (!prefs.isTalkBackEnabled) return
        val current = readout ?: SpeechReadout({ model.spoken }, { model.spoken = it }).also { readout = it }
        current.offer(message)
        if (talkBack != null) return
        val created = TalkBackUtil()
        talkBack = created
        // a speaker that is ready after this view went away must not count the message as read
        val ready = TalkBackUtil.InitListener { if (talkBack === created) current.ready(created::Talk) }
        val context = requireContext().applicationContext
        val language = prefs.displayLanguage
        if (language.isNullOrEmpty()) created.Init(context, ready) else created.Init(context, Locale(language), ready)
    }

    override fun onDestroyView() {
        stopSpeaking()
        handler.removeCallbacks(startPulse)
        handler.removeCallbacks(closeAfterSent)
        pulseOff()
        halo?.animate()?.cancel()
        halo = null
        super.onDestroyView()
        if (activity?.isChangingConfigurations != true) dismissAllowingStateLoss()
    }

    companion object {
        const val TAG = "SpeechSheet"
        const val RESULT_KEY = "speech_sent"
        const val CAPTURE_KEY = "speech_captured"
        const val EXTRA_TEXT = "text"
        private const val ARG_CAPTURE = "capture"
        private const val TAG_SAVE = "speech_save_dialog"
        private const val MAX_SKIPPED_NAMES = 3
        private const val KEY_SAVE = "speech:saveas"
        private const val MAX_COMMANDS = 8
        private const val NO_LEVEL_MS = 600L
        private const val CLOSE_AFTER_SENT_MS = 1500L
        private const val LEVEL_ANIM_MS = 120L
        private const val PULSE_MS = 1600L
        private const val HALO_ALPHA = 0.28f
        private const val HALO_GROWTH = 0.5f // 96dp * 1.5 = 144dp, inside the 160dp frame
        private const val PULSE_MAX_SCALE = 1.25f
        private const val MIN_SCALE_STEP = 0.03f

        /** Opens the sheet on [fm] (the activity's); does nothing while one is open. */
        @JvmStatic
        fun show(fm: FragmentManager) {
            if (fm.isStateSaved || fm.isDestroyed) return
            SheetShow.show(fm, SpeechSheet(), TAG)
        }

        /** Opens the sheet in capture mode: the phrase that was heard goes to [listenCapture], nothing is sent. */
        @JvmStatic
        fun showCapture(fm: FragmentManager) {
            if (fm.isStateSaved || fm.isDestroyed) return
            SheetShow.show(fm, SpeechSheet().apply { arguments = bundleOf(ARG_CAPTURE to true) }, TAG)
        }

        /** Calls [onText] on [fm] with the phrase the user chose in the capture sheet; [owner] bounds the listener. */
        @JvmStatic
        fun listenCapture(fm: FragmentManager, owner: androidx.lifecycle.LifecycleOwner, onText: androidx.core.util.Consumer<String>) {
            fm.setFragmentResultListener(CAPTURE_KEY, owner) { _, bundle ->
                bundle.getString(EXTRA_TEXT)?.let { onText.accept(it) }
            }
        }

        /** Calls [onDone] on [fm] when a command was sent by the sheet; [owner] bounds the listener. */
        @JvmStatic
        fun listen(fm: FragmentManager, owner: androidx.lifecycle.LifecycleOwner, onDone: Runnable) {
            fm.setFragmentResultListener(RESULT_KEY, owner) { _, _ -> onDone.run() }
        }
    }
}
