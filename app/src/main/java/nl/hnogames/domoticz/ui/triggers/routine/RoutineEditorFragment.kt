package nl.hnogames.domoticz.ui.triggers.routine

import android.graphics.Rect
import android.os.Bundle
import android.text.format.DateFormat
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AlertDialog
import androidx.core.os.bundleOf
import androidx.core.view.MenuProvider
import androidx.core.view.doOnPreDraw
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.ViewModelProvider
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.lifecycle.Lifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import com.google.android.material.timepicker.MaterialTimePicker
import com.google.android.material.timepicker.TimeFormat
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.triggers.routine.RoutineCheck
import nl.hnogames.domoticz.triggers.routine.RoutineCommand
import nl.hnogames.domoticz.ui.dialog.ChoiceDialogFragment
import nl.hnogames.domoticz.ui.dialog.DevicePickerSingleFragment
import nl.hnogames.domoticz.ui.dialog.TextInputDialogFragment
import nl.hnogames.domoticz.ui.triggers.AddTriggerFlowFragment
import nl.hnogames.domoticz.ui.triggers.AddTriggerState
import nl.hnogames.domoticz.ui.triggers.RoutineConversion
import nl.hnogames.domoticz.ui.triggers.RoutineTexts
import nl.hnogames.domoticz.ui.triggers.TriggerAddHost
import nl.hnogames.domoticz.ui.triggers.TriggerKey
import nl.hnogames.domoticz.ui.triggers.TriggerMasterController
import nl.hnogames.domoticz.ui.triggers.TriggersActivity
import nl.hnogames.domoticz.ui.triggers.TriggerRepository
import nl.hnogames.domoticz.ui.triggers.TriggerTexts
import nl.hnogames.domoticz.utils.UsefulBits
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.util.Locale

/** The routine editor: draws [RoutineEditorController] and asks the dialogs it needs. */
class RoutineEditorFragment : Fragment(), TriggerAddHost {
    private val model: RoutineEditorViewModel by viewModels()
    private val editor get() = model.editor
    private val adapter = RoutineEditorAdapter()
    private var list: RecyclerView? = null
    private var dialog: AlertDialog? = null
    private var masterDialog: AlertDialog? = null
    private var dialogStep = EditorStep.NONE

    private val locale: Locale get() = UsefulBits.getDisplayLocale(requireContext())

    private lateinit var master: TriggerMasterController

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // registers for a permission answer, so it is made here
        master = TriggerMasterController(this, TriggerRepository.create(requireContext()), ::message) {}
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View =
        inflater.inflate(R.layout.fragment_routine_editor, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        list = view.findViewById<RecyclerView>(R.id.routine_editor_list).also {
            it.layoutManager = LinearLayoutManager(requireContext())
            it.itemAnimator = null
            it.adapter = adapter
        }
        val drag = ItemTouchHelper(RoutineDragCallback(adapter) { key, by -> editor.move(key, by) })
        drag.attachToRecyclerView(list)
        adapter.onHandle = { drag.startDrag(it) }
        adapter.dragging = false
        editor.start(requireArguments().getString(ARG_ID))
        val scanned = requireArguments().getString(ARG_SCANNED)
        TriggerKind.values().firstOrNull { it.name == requireArguments().getString(ARG_SCANNED_KIND) }
            ?.let { kind -> scanned?.let { editor.captureScanned(kind, it) } }
        listen()
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = editor.back()
        })
        requireActivity().addMenuProvider(object : MenuProvider {
            override fun onCreateMenu(menu: Menu, menuInflater: MenuInflater) {
                if (editor.closed != null) return
                menu.add(Menu.NONE, MENU_SAVE, Menu.NONE, R.string.routine_save).setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS)
            }

            override fun onMenuItemSelected(menuItem: MenuItem): Boolean {
                if (menuItem.itemId != MENU_SAVE) return false
                editor.save()
                return true
            }
        }, viewLifecycleOwner, Lifecycle.State.STARTED)
        model.changes.observe(viewLifecycleOwner) { render() }
    }

    override fun onResume() {
        super.onResume()
        // the first resume follows the load; later ones may find other triggers or a server that answers again
        editor.refresh()
    }

    override fun onDestroyView() {
        dialog?.setOnDismissListener(null)
        dialog?.dismiss()
        dialog = null
        dialogStep = EditorStep.NONE
        masterDialog?.dismiss()
        masterDialog = null
        list?.adapter = null
        adapter.onHandle = {}
        list = null
        super.onDestroyView()
    }

    // ---- a new trigger -------------------------------------------------------------------------------------------

    /** The add flow of the trigger screen, without the device step. */
    fun newTrigger() {
        AddTriggerFlowFragment.show(
            childFragmentManager, AddTriggerState(forRoutine = true, returnEntry = editor.ownStarters),
        )
    }

    override fun onTriggerAdded(kind: TriggerKind, source: String?, name: String, turnMasterOn: Boolean) {
        // first, so that a reason the editor has for not using it stays on screen
        message(getString(R.string.trigger_added, name), null, null)
        editor.triggerAdded(kind, source)
        if (turnMasterOn && !master.isOn(kind)) master.toggle(kind, true)
    }

    override fun onStarterCaptured(kind: TriggerKind, entry: Any) = editor.starterCaptured(kind, entry)

    override fun onOpenExisting(kind: TriggerKind, key: TriggerKey) {
        val row = TriggerRepository.create(requireContext()).rows(kind).firstOrNull { it.draft.key == key } ?: return
        editor.openExisting(kind, row.draft.runId)
    }

    private fun message(text: String, actionLabel: String?, action: (() -> Unit)?) {
        val view = view ?: return
        val bar = Snackbar.make(view, text, Snackbar.LENGTH_LONG)
        if (actionLabel != null && action != null) bar.setAction(actionLabel) { action() }
        bar.show()
    }

    // ---- results -------------------------------------------------------------------------------------------------

    private fun listen() {
        val fm = childFragmentManager
        TextInputDialogFragment.listen(fm, viewLifecycleOwner, NAME_KEY) { editor.rename(it) }
        DevicePickerSingleFragment.listen(fm, viewLifecycleOwner, DEVICE_KEY) {
            editor.picked(it.idx, it.name, it.isSceneOrGroup)
        }
        DevicePickerSingleFragment.listen(fm, viewLifecycleOwner, SENSOR_KEY) { editor.sensorPicked(it.idx, it.name) }
        TextInputDialogFragment.listenTagged(fm, viewLifecycleOwner, STARTER_NAME_KEY) { tag, text ->
            tag.substringAfter('|').toIntOrNull()?.let { editor.renameStarter(it, text) }
        }
        TextInputDialogFragment.listenTagged(fm, viewLifecycleOwner, VALUE_KEY) { tag, text ->
            tag.substringAfter('|').toIntOrNull()?.let { editor.valueEntered(it, text) }
        }
        ChoiceDialogFragment.listen(fm, viewLifecycleOwner) { tag, indices -> chosen(tag, indices) }
        fm.setFragmentResultListener(RoutineValueSheet.REQUEST_KEY, viewLifecycleOwner) { _, b ->
            val command = RoutineCommand.values().firstOrNull { it.name == b.getString(RoutineValueSheet.RESULT_COMMAND) }
                ?: return@setFragmentResultListener
            editor.setValue(b.getInt(RoutineValueSheet.RESULT_KEY), command, b.getDouble(RoutineValueSheet.RESULT_VALUE))
        }
        fm.setFragmentResultListener(RoutineColorSheet.REQUEST_KEY, viewLifecycleOwner) { _, b ->
            val color = b.getString(RoutineColorSheet.RESULT_COLOR) ?: return@setFragmentResultListener
            editor.setColor(
                b.getInt(RoutineColorSheet.RESULT_KEY), color, b.getInt(RoutineColorSheet.RESULT_BRIGHTNESS),
            )
        }
        // a picker shown before a rotation lost its listeners
        fm.fragments.filterIsInstance<MaterialTimePicker>().forEach { attach(it) }
    }

    private fun chosen(tag: String, indices: IntArray) {
        // what|key, followed by what the choices stand for when that has to be read from the server
        val parts = tag.split('|')
        val what = parts[0]
        val key = parts.getOrNull(1)?.toIntOrNull()
        val listed = parts.getOrNull(2)?.split(',').orEmpty()
        val first = indices.firstOrNull()
        when (what) {
            CHOOSE_SERVER -> first?.let { editor.setServer(it) }
            CHOOSE_EVENTS -> {
                val row = editor.draft?.sources?.firstOrNull { it.key == key } ?: return
                val events = RoutineConversion.events(row.kind)
                editor.setEvents(row.key, indices.toList().mapNotNull { events.getOrNull(it) }.toSet())
            }
            CHOOSE_DAYS -> {
                val days = weekOrder()
                editor.setWeekdays(key ?: return, indices.toList().mapNotNull { days.getOrNull(it)?.value }.toSet())
            }
            CHOOSE_COMMAND -> {
                val name = listed.getOrNull(first ?: return)
                RoutineCommand.values().firstOrNull { it.name == name }?.let { editor.commandPicked(key ?: return, it) }
            }
            CHOOSE_FIELD -> {
                // tag: what, an unused key, the fields
                listed.getOrNull(first ?: return)?.let { editor.fieldPicked(it) }
            }
            CHOOSE_LEVEL -> {
                val level = listed.getOrNull(first ?: return)?.toIntOrNull() ?: return
                editor.levelPicked(key ?: return, level)
            }
        }
    }

    // ---- dialogs -------------------------------------------------------------------------------------------------

    private fun chooseCommand(key: Int) {
        val choice = editor.commandChoice(key) ?: return
        val only = choice.commands.singleOrNull()
        if (only != null) {
            command(key, only, choice)
            return
        }
        val current = editor.draft?.actions?.firstOrNull { it.key == key }?.action?.command
        ChoiceDialogFragment.show(
            childFragmentManager, "$CHOOSE_COMMAND|$key|${choice.commands.joinToString(",") { it.name }}", getString(R.string.routine_change_command),
            choice.commands.map { RoutineEditorStrings.command(requireContext(), it) },
            intArrayOf(choice.commands.indexOf(current)), false,
        )
    }

    private fun command(key: Int, command: RoutineCommand, choice: CommandChoice) {
        val action = editor.draft?.actions?.firstOrNull { it.key == key }?.action ?: return
        val title = action.name
        when (command) {
            RoutineCommand.LEVEL -> RoutineValueSheet.show(
                childFragmentManager, key, command, title, 0.0, 100.0, 1.0, editor.startValue(key, command),
            )
            RoutineCommand.SETPOINT -> {
                val spec = editor.setpointSpec(key) ?: return
                RoutineValueSheet.show(
                    childFragmentManager, key, command, title, spec.min, spec.maxValue, spec.step,
                    editor.startValue(key, command),
                )
            }
            RoutineCommand.SELECTOR_LEVEL -> ChoiceDialogFragment.show(
                childFragmentManager, "$CHOOSE_LEVEL|$key|${choice.levels.joinToString(",") { it.level.toString() }}", title, choice.levels.map { it.label },
                intArrayOf(choice.levels.indexOfFirst { it.level.toDouble() == action.value }), false,
            )
            RoutineCommand.COLOR -> RoutineColorSheet.show(
                childFragmentManager, key, title, choice.colour ?: return, editor.draft?.serverId.orEmpty(),
                action.color, action.value,
            )
            else -> editor.setCommand(key, command)
        }
    }

    private fun pickDevice(key: Int?) {
        val d = editor.draft ?: return
        if (!editor.beginPick(key)) return
        // locks and protected devices can be chosen once saving asks to confirm them
        DevicePickerSingleFragment.show(
            childFragmentManager, DEVICE_TAG, DEVICE_KEY, d.serverId, d.serverName, voice = !editor.ownStarters,
        )
    }

    private fun pickSensor() {
        val d = editor.draft ?: return
        if (!editor.beginPick(null)) return
        DevicePickerSingleFragment.show(
            childFragmentManager, DEVICE_TAG, SENSOR_KEY, d.serverId, d.serverName, sensors = true,
        )
    }

    private fun chooseField(fields: List<String>) {
        ChoiceDialogFragment.show(
            childFragmentManager, "$CHOOSE_FIELD||${fields.joinToString(",")}", getString(R.string.routine_field_title),
            fields.map { RoutineEditorStrings.field(requireContext(), it) }, intArrayOf(), false,
        )
    }

    private fun askValue(prompt: CheckPrompt) {
        val c = requireContext()
        val unit = prompt.unit.ifEmpty { null }
        val title = when (prompt.step) {
            CheckStep.MIN -> getString(R.string.routine_input_min_title, prompt.name)
            CheckStep.MAX -> getString(R.string.routine_input_max_title, prompt.name)
            CheckStep.AGE -> getString(R.string.routine_input_age_title)
            CheckStep.NIGHT_START -> getString(R.string.routine_night_start)
            CheckStep.NIGHT_END -> getString(R.string.routine_night_end)
            CheckStep.FIELD -> return
        }
        val help = when (prompt.step) {
            CheckStep.MIN, CheckStep.MAX -> listOfNotNull(
                getString(R.string.routine_input_bound_help),
                prompt.current?.let {
                    getString(R.string.routine_sensor_now, RoutineEditorStrings.texts(c, locale).amount(it, unit))
                },
            ).joinToString(" ")
            CheckStep.AGE -> getString(R.string.routine_input_age_help)
            else -> getString(R.string.routine_input_offset_help)
        }
        val message = listOfNotNull(prompt.error?.let { RoutineEditorStrings.inputError(c, it) }, help).joinToString("\n\n")
        // a tag of its own: the dialog of the question before may not be gone yet
        TextInputDialogFragment.show(
            childFragmentManager, "$VALUE_TAG|${prompt.seq}", VALUE_KEY, title, message, unit, prompt.prefill,
        )
    }

    private fun chooseServer() {
        val d = editor.draft ?: return
        val servers = editor.chooseServer() ?: return
        ChoiceDialogFragment.show(
            childFragmentManager, CHOOSE_SERVER, getString(R.string.routine_server), servers.map { it.name.orEmpty() },
            intArrayOf(servers.indexOfFirst { it.id == d.serverId && it.name == d.serverName }), false,
        )
    }

    private fun weekOrder(): List<DayOfWeek> = RoutineEditorStrings.weekOrder(locale)

    private fun chooseDays(key: Int, days: Set<Int>) {
        val order = weekOrder()
        ChoiceDialogFragment.show(
            childFragmentManager, "$CHOOSE_DAYS|$key", getString(R.string.routine_change_days),
            order.map { it.getDisplayName(TextStyle.FULL, locale) },
            order.indices.filter { order[it].value in days }.toIntArray(), true, 1,
        )
    }

    private fun askStarterName(key: Int, name: String) {
        TextInputDialogFragment.show(
            childFragmentManager, "$STARTER_NAME_KEY|$key", STARTER_NAME_KEY, getString(R.string.trigger_action_rename), null,
            getString(R.string.routine_name), name, requireNonBlank = true,
        )
    }

    private fun chooseEvents(key: Int) {
        val row = editor.draft?.sources?.firstOrNull { it.key == key } ?: return
        val events = RoutineConversion.events(row.kind)
        ChoiceDialogFragment.show(
            childFragmentManager, "$CHOOSE_EVENTS|$key", getString(R.string.routine_events),
            events.map { RoutineEditorStrings.event(requireContext(), row.kind, it) },
            events.indices.filter { i -> row.events.any { it.event == events[i] } }.toIntArray(), true, 1,
        )
    }

    private fun chooseTime(key: Int, start: Boolean, minute: Int) {
        if (childFragmentManager.isStateSaved) return
        if (childFragmentManager.fragments.any { it is MaterialTimePicker }) return
        val picker = MaterialTimePicker.Builder()
            .setTimeFormat(if (DateFormat.is24HourFormat(requireContext())) TimeFormat.CLOCK_24H else TimeFormat.CLOCK_12H)
            .setHour(minute / 60)
            .setMinute(minute % 60)
            .setTitleText(if (start) R.string.routine_time_start else R.string.routine_time_end)
            .build()
        attach(picker, "$TIME_TAG|$key|$start")
        picker.show(childFragmentManager, "$TIME_TAG|$key|$start")
    }

    private fun attach(picker: MaterialTimePicker, tag: String? = picker.tag) {
        val parts = tag?.split('|') ?: return
        val key = parts.getOrNull(1)?.toIntOrNull() ?: return
        val start = parts.getOrNull(2).toBoolean()
        picker.clearOnPositiveButtonClickListeners()
        picker.addOnPositiveButtonClickListener { editor.setTime(key, start, picker.hour * 60 + picker.minute) }
    }

    private fun showStep() {
        val step = editor.step
        if (step == dialogStep && (step == EditorStep.NONE || dialog?.isShowing == true)) return
        dialog?.setOnDismissListener(null)
        dialog?.dismiss()
        dialog = null
        dialogStep = step
        val builder = MaterialAlertDialogBuilder(requireContext())
            .setOnCancelListener { editor.keepEditing() }
        when (step) {
            EditorStep.NONE -> return
            EditorStep.GUARD -> {
                val summary = editor.guardSummary() ?: return
                builder.setTitle(RoutineGuardTexts.title(summary))
                    .setMessage(RoutineGuardTexts.message(requireContext(), summary))
                    .setPositiveButton(R.string.routine_guard_allow) { _, _ -> editor.confirmGuard() }
                    .setNegativeButton(android.R.string.cancel) { _, _ -> editor.keepEditing() }
            }
            EditorStep.CODE_LOST -> builder.setTitle(R.string.routine_code_lost_title)
                .setMessage(getString(R.string.routine_code_lost_message, editor.lostCodeNames().joinToString(", ")))
                .setPositiveButton(R.string.routine_code_lost_save) { _, _ -> editor.confirmCodeLost() }
                .setNegativeButton(R.string.routine_keep_editing) { _, _ -> editor.keepEditing() }
            EditorStep.CLAIM -> {
                val summary = editor.claimSummary() ?: return
                builder.setTitle(R.string.routine_claim_title).setMessage(claimText(summary))
                    .setPositiveButton(R.string.routine_save) { _, _ -> editor.confirmClaim() }
                    .setNegativeButton(R.string.routine_keep_editing) { _, _ -> editor.keepEditing() }
            }
            EditorStep.CHANGED -> builder.setTitle(R.string.routine_changed_title).setMessage(R.string.routine_changed_message)
                .setPositiveButton(R.string.routine_overwrite) { _, _ -> editor.overwrite() }
                .setNeutralButton(R.string.routine_reload) { _, _ -> editor.reload() }
                .setNegativeButton(R.string.routine_keep_editing) { _, _ -> editor.keepEditing() }
            EditorStep.GONE -> builder.setTitle(R.string.routine_gone_title).setMessage(
                listOfNotNull(
                    getString(R.string.routine_gone_message), getString(R.string.routine_new_trigger_stays).takeIf { editor.madeTrigger },
                ).joinToString("\n\n")
            )
                .setPositiveButton(R.string.routine_save_new) { _, _ -> editor.saveAsNew() }
                .setNeutralButton(R.string.routine_discard) { _, _ -> editor.discard() }
                .setNegativeButton(R.string.routine_keep_editing) { _, _ -> editor.keepEditing() }
            // without changes there is nothing to discard, only the new trigger to tell about
            EditorStep.DISCARD -> builder
                .setTitle(if (editor.unsaved) R.string.routine_discard_title else R.string.routine_leave_title)
                .setMessage(if (editor.madeTrigger) getString(R.string.routine_new_trigger_stays) else null)
                .setPositiveButton(if (editor.unsaved) R.string.routine_discard else R.string.routine_close) { _, _ -> editor.discard() }
                .setNegativeButton(R.string.routine_keep_editing) { _, _ -> editor.keepEditing() }
        }
        dialog = builder.show()
        // the answer a key press gives is "cancel"
        if (step == EditorStep.GUARD) {
            dialog?.getButton(AlertDialog.BUTTON_NEGATIVE)?.apply {
                isFocusableInTouchMode = true
                requestFocus()
            }
        }
    }

    private fun claimText(summary: ClaimSummary): String {
        fun names(lines: List<ClaimLine>) = lines.joinToString(", ") {
            RoutineTexts.claim(requireContext(), it.kind, it.name ?: getString(R.string.routine_trigger_missing))
        }
        val parts = ArrayList<String>()
        if (summary.stops.isNotEmpty()) parts.add(getString(R.string.routine_claim_stops, names(summary.stops)))
        if (summary.returns.isNotEmpty()) parts.add(getString(R.string.routine_claim_returns, names(summary.returns)))
        if (summary.held.isNotEmpty()) parts.add(getString(R.string.routine_claim_held, names(summary.held)))
        if (summary.disabled && summary.stops.isNotEmpty()) parts.add(getString(R.string.routine_claim_disabled))
        return parts.joinToString("\n\n")
    }

    /**
     * Closes the saved editor. The master switches of the starters the save added are switched on; where that would also
     * start other routines again, it is asked first.
     */
    private fun finishSaved() {
        if (masterDialog?.isShowing == true) return
        val plan = editor.masterPlan(master::isOn)
        turnMastersOn(plan.turnOn)
        if (plan.ask.isEmpty()) return requireActivity().finish()
        val done = { on: Boolean ->
            if (on) turnMastersOn(plan.ask)
            requireActivity().finish()
        }
        masterDialog = MaterialAlertDialogBuilder(requireContext())
            .setTitle(getString(R.string.routine_master_ask_title, kindNames(plan.ask)))
            .setMessage(resources.getQuantityString(R.plurals.routine_master_ask, plan.others, plan.others))
            .setPositiveButton(R.string.routine_master_ask_yes) { _, _ -> done(true) }
            .setNegativeButton(R.string.routine_master_ask_no) { _, _ -> done(false) }
            .setOnCancelListener { done(false) }
            .show()
    }

    private fun kindNames(kinds: List<TriggerKind>) =
        kinds.joinToString(", ") { TriggerTexts.kindName(requireContext(), it) }

    /** One that needs a permission or is refused stays off and is named, as the screen closes and could not follow up. */
    private fun turnMastersOn(kinds: List<TriggerKind>) {
        val (on, off) = kinds.partition { master.permissionUsable(it) && master.toggle(it, true) }
        val context = requireContext().applicationContext
        if (on.isNotEmpty()) {
            Toast.makeText(context, getString(R.string.routine_master_turned_on, kindNames(on)), Toast.LENGTH_LONG).show()
        }
        if (off.isNotEmpty()) {
            Toast.makeText(context, getString(R.string.routine_master_needed, kindNames(off)), Toast.LENGTH_LONG).show()
        }
    }

    // ---- drawing -------------------------------------------------------------------------------------------------

    private fun render() {
        if (editor.finished) {
            if (editor.leftTrigger) {
                Toast.makeText(requireContext().applicationContext, R.string.routine_new_trigger_stays, Toast.LENGTH_LONG).show()
            }
            finishSaved()
            return
        }
        val closed = editor.closed
        if (closed != null) {
            requireActivity().setTitle(R.string.routine_edit_title)
            requireActivity().invalidateOptionsMenu()
            val why = when (closed) {
                EditorClosed.GONE -> R.string.routine_closed_gone
                EditorClosed.DAMAGED -> R.string.routine_note_damaged
                EditorClosed.NEWER -> R.string.routine_note_newer
            }
            adapter.submit(
                listOf(
                    EditorCard(
                        0, hint = getString(why),
                        buttons = listOf(EditorButton(getString(R.string.routine_close)) { requireActivity().finish() }),
                    )
                )
            )
            return
        }
        val view = editor.view() ?: return
        requireActivity().setTitle(if (view.isNew) R.string.routine_new else R.string.routine_edit_title)
        val cards = listOf(head(view), whenCard(view), onlyIfCard(view)) + doCards(view) + testCard()
        adapter.submit(cards)
        if (editor.pointAtError) {
            editor.errorShown()
            cards.firstWrong()?.let { (card, row) -> pointAt(card, row) }
        }
        showStep()
        notice()
        editor.fieldChoice?.takeIf { !childFragmentManager.isStateSaved }?.let {
            editor.fieldChoiceShown()
            chooseField(it)
        }
        editor.prompt?.takeIf { !childFragmentManager.isStateSaved }?.let {
            editor.promptShown()
            askValue(it)
        }
        editor.open?.takeIf { !childFragmentManager.isStateSaved }?.let {
            editor.openShown()
            val command = it.command
            if (command == null) chooseCommand(it.key)
            else editor.commandChoice(it.key)?.let { choice -> command(it.key, command, choice) }
        }
    }

    /** Scrolls to a wrong row and moves the accessibility focus there, so it is read out. */
    private fun pointAt(card: Int, row: Int?) {
        val list = list ?: return
        list.scrollToPosition(card)
        list.doOnPreDraw {
            val holder = list.findViewHolderForAdapterPosition(card) as? RoutineEditorAdapter.Holder ?: return@doOnPreDraw
            val target = holder.errorView(row) ?: return@doOnPreDraw
            target.requestRectangleOnScreen(Rect(0, 0, target.width, target.height), true)
            target.performAccessibilityAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null)
        }
    }

    private fun issues(problems: List<RoutineIssue.Problem>): String? = problems.distinct()
        .joinToString("\n") { RoutineEditorStrings.issue(requireContext(), it) }.ifEmpty { null }

    /** A refused target is told as the error, in the words of its note. */
    private fun actionError(item: ActionItem): String? {
        if (item.unread && RoutineIssue.Problem.NEEDS_CONFIRMATION in item.issues) {
            val others = issues(item.issues - RoutineIssue.Problem.NEEDS_CONFIRMATION)
            return listOfNotNull(getString(R.string.routine_needs_confirmation_unread), others).joinToString("\n")
        }
        val reason = (item.note as? ActionNote.Refused)?.reason
        val refused = reason?.takeIf { RoutineIssue.Problem.REFUSED_TARGET in item.issues }
            ?: return issues(item.issues)
        val others = issues(item.issues - RoutineIssue.Problem.REFUSED_TARGET)
        return listOfNotNull(RoutineEditorStrings.refusal(requireContext(), refused), others).joinToString("\n")
    }

    private fun head(view: EditorView): EditorCard {
        val rows = ArrayList<EditorRow>()
        rows.add(
            EditorRow(
                null, getString(R.string.routine_name), view.name.ifEmpty { getString(R.string.routine_name_empty) },
                onClick = {
                    TextInputDialogFragment.show(
                        childFragmentManager, NAME_TAG, NAME_KEY, getString(R.string.routine_name), null,
                        getString(R.string.routine_name), view.name,
                    )
                },
            )
        )
        view.server?.let { server ->
            rows.add(
                EditorRow(
                    null, getString(R.string.routine_server),
                    if (server.active) getString(R.string.routine_server_active) else server.name,
                    note = if (server.missing) getString(R.string.routine_server_missing) else null,
                    error = if (server.error) getString(R.string.routine_server_needed) else null,
                    onClick = ::chooseServer,
                )
            )
        }
        return EditorCard(1, rows = rows)
    }

    private fun whenCard(view: EditorView): EditorCard {
        val c = requireContext()
        val rows = view.sources.map { s ->
            val name = s.name ?: getString(R.string.routine_trigger_missing)
            val menu = ArrayList<EditorMenu>()
            if (s.name != null && RoutineConversion.events(s.kind).size > 1) {
                menu.add(EditorMenu(getString(R.string.routine_events)) { chooseEvents(s.key) })
            }
            if (s.own) {
                menu.add(EditorMenu(getString(R.string.trigger_action_rename)) { askStarterName(s.key, s.name.orEmpty()) })
                val toggle = if (s.enabled) R.string.routine_starter_turn_off else R.string.routine_starter_turn_on
                menu.add(EditorMenu(getString(toggle)) { editor.setStarterEnabled(s.key, !s.enabled) })
            }
            if (s.note == SourceNote.Missing) {
                menu.add(EditorMenu(getString(R.string.routine_replace_trigger)) { chooseSource(s.key) })
            }
            menu.add(EditorMenu(getString(R.string.routine_remove)) { editor.removeSource(s.key) })
            val note = when (val n = s.note) {
                null -> null
                SourceNote.Missing -> getString(R.string.routine_note_missing_trigger)
                SourceNote.Lost -> getString(R.string.routine_note_starter_lost)
                SourceNote.Checking -> getString(R.string.routine_reading_device)
                is SourceNote.Refused -> RoutineEditorStrings.source(c, n.reason)
            }
            val off = when (s.off) {
                null -> null
                SourceOff.TRIGGER -> getString(R.string.routine_note_trigger_off)
                SourceOff.KIND -> getString(R.string.routine_note_master_off)
            }
            EditorRow(
                s.key, RoutineTexts.claim(c, s.kind, name),
                s.events.joinToString(", ") { RoutineEditorStrings.event(c, s.kind, it) },
                note = listOfNotNull(
                    note.takeUnless { s.blocked }, off,
                    s.alsoUsedBy.takeIf { it.isNotEmpty() }
                        ?.let { getString(R.string.routine_also_used_by, it.joinToString(", ")) },
                ).joinToString("\n").ifEmpty { null },
                error = listOfNotNull(note.takeIf { s.blocked }, issues(s.issues)).joinToString("\n").ifEmpty { null },
                menu = menu,
            )
        }
        return EditorCard(
            2, getString(R.string.routine_card_when),
            view.reason?.let { RoutineTexts.reason(c, it) }
                ?: if (rows.isEmpty()) getString(R.string.routine_when_hint) else null,
            issues(view.sourceIssues), rows,
            listOf(
                EditorButton(
                    getString(if (editor.ownStarters) R.string.routine_add_starter else R.string.routine_add_trigger),
                ) { chooseSource(null) },
            ),
        )
    }

    private fun chooseSource(replacing: Int?) {
        if (childFragmentManager.isStateSaved || childFragmentManager.findFragmentByTag(RoutineSourceSheet.TAG) != null) return
        editor.chooseSource(replacing)
        RoutineSourceSheet().show(childFragmentManager, RoutineSourceSheet.TAG)
    }

    private fun onlyIfCard(view: EditorView): EditorCard {
        val c = requireContext()
        val texts = RoutineEditorStrings.texts(c, locale)
        val rows = view.checks.map { item ->
            val remove = EditorMenu(getString(R.string.routine_remove)) { editor.removeCheck(item.key) }
            val title = RoutineEditorStrings.check(c, item.check, texts, locale)
            when (val check = item.check) {
                is RoutineCheck.TimeWindow -> EditorRow(
                    item.key, title, error = issues(item.issues),
                    menu = listOf(
                        EditorMenu(getString(R.string.routine_time_start)) { chooseTime(item.key, true, check.startMinute) },
                        EditorMenu(getString(R.string.routine_time_end)) { chooseTime(item.key, false, check.endMinute) },
                        remove,
                    ),
                )
                is RoutineCheck.Weekdays -> EditorRow(
                    item.key, title, error = issues(item.issues),
                    onClick = { chooseDays(item.key, check.days) },
                    menu = listOf(EditorMenu(getString(R.string.routine_change_days)) { chooseDays(item.key, check.days) }, remove),
                )
                is RoutineCheck.Night -> EditorRow(
                    item.key, title,
                    getString(R.string.routine_night_detail, check.sunsetOffsetMin, check.sunriseOffsetMin),
                    note = item.note?.let(::noteText),
                    error = issues(item.issues),
                    menu = listOf(
                        EditorMenu(getString(R.string.routine_night_start)) { editor.startOffset(item.key, true) },
                        EditorMenu(getString(R.string.routine_night_end)) { editor.startOffset(item.key, false) },
                        remove,
                    ),
                )
                is RoutineCheck.SensorRange -> {
                    val unit = item.current?.unit
                    val detail = listOfNotNull(
                        RoutineEditorStrings.field(c, check.field),
                        RoutineEditorStrings.range(c, check, texts, unit),
                        getString(R.string.routine_sensor_age, texts.amount(check.maxAgeSeconds / 3600.0, null)),
                        item.current?.let { getString(R.string.routine_sensor_now, texts.amount(it.value, it.unit)) },
                    ).joinToString(" · ")
                    EditorRow(
                        item.key, title, detail,
                        note = item.note?.let(::noteText),
                        error = issues(item.issues),
                        menu = listOf(
                            EditorMenu(getString(R.string.routine_sensor_change_range)) { editor.startRange(item.key) },
                            EditorMenu(getString(R.string.routine_sensor_change_age)) { editor.startAge(item.key) },
                            remove,
                        ),
                    )
                }
            }
        }
        val buttons = ArrayList<EditorButton>()
        if (view.canAddWindow) buttons.add(EditorButton(getString(R.string.routine_add_time)) { editor.addWindow() })
        if (view.canAddWeekdays) buttons.add(EditorButton(getString(R.string.routine_add_days)) { editor.addWeekdays() })
        if (view.canAddNight) buttons.add(EditorButton(getString(R.string.routine_add_night)) { editor.addNight() })
        if (view.canAddSensor) buttons.add(EditorButton(getString(R.string.routine_add_sensor)) { pickSensor() })
        val hint = when {
            rows.isEmpty() -> getString(R.string.routine_only_if_hint)
            rows.size > 1 -> getString(R.string.routine_all_must_match)
            else -> null
        }
        return EditorCard(
            3, getString(R.string.routine_card_only_if), hint,
            rows = rows, buttons = buttons,
        )
    }

    private fun noteText(note: ActionNote, unread: Boolean = false): String = when (note) {
        ActionNote.Checking -> getString(R.string.routine_reading_device)
        ActionNote.NotChecked -> getString(R.string.routine_note_not_checked)
        ActionNote.Missing -> getString(R.string.routine_note_device_missing)
        ActionNote.ServerMissing -> getString(R.string.routine_server_missing)
        is ActionNote.Renamed -> getString(R.string.routine_note_device_renamed, note.now)
        is ActionNote.Refused -> RoutineEditorStrings.refusal(requireContext(), note.reason)
        ActionNote.NoValue -> getString(R.string.routine_note_no_value)
        ActionNote.LongOffsets -> getString(R.string.routine_note_long_offsets)
        ActionNote.NeedsConfirmation -> getString(
            when {
                unread && editor.ownStarters -> R.string.routine_confirm_on_save_unread
                unread -> R.string.routine_needs_confirmation_unread
                editor.ownStarters -> R.string.routine_confirm_on_save
                else -> R.string.routine_needs_confirmation
            }
        )
    }

    /** The heading, one card per action so that it can be dragged, and the button. */
    private fun doCards(view: EditorView): List<EditorCard> {
        val c = requireContext()
        val texts = RoutineEditorStrings.texts(c, locale)
        val actions = view.actions.map { item ->
            val menu = item.ops.map { op ->
                when (op) {
                    ActionOp.COMMAND -> EditorMenu(getString(R.string.routine_change_command)) { chooseCommand(item.key) }
                    ActionOp.REPLACE -> EditorMenu(getString(R.string.routine_replace_device)) { pickDevice(item.key) }
                    ActionOp.CODE -> EditorMenu(
                        getString(
                            if (item.code == CodeStatus.SAVED || item.code == CodeStatus.ENTERED) R.string.routine_code_replace
                            else R.string.routine_code_enter
                        )
                    ) { askCode(item) }
                    ActionOp.UP -> EditorMenu(getString(R.string.routine_move_up), true) { editor.move(item.key, -1) }
                    ActionOp.DOWN -> EditorMenu(getString(R.string.routine_move_down), true) { editor.move(item.key, 1) }
                    ActionOp.REMOVE -> EditorMenu(getString(R.string.routine_remove)) { editor.removeAction(item.key) }
                }
            }
            val row = EditorRow(
                item.key, texts.action(item.action),
                note = listOfNotNull(
                    item.note.takeUnless {
                        // told as the error
                        RoutineIssue.Problem.REFUSED_TARGET in item.issues ||
                            it == ActionNote.NeedsConfirmation && RoutineIssue.Problem.NEEDS_CONFIRMATION in item.issues
                    }?.let { noteText(it, item.unread) },
                    when (item.code) {
                        CodeStatus.SAVED -> item.codeServer?.let { getString(R.string.routine_code_saved_other, it) }
                            ?: getString(R.string.routine_code_saved)
                        CodeStatus.LOST -> getString(R.string.routine_code_lost)
                        CodeStatus.ENTERED -> getString(R.string.routine_code_entered)
                        CodeStatus.REMOVING -> getString(R.string.routine_code_removing)
                        CodeStatus.NONE, null -> null
                    },
                ).joinToString("\n").ifEmpty { null },
                error = actionError(item),
                onClick = if (item.readOnly) null else ({ chooseCommand(item.key) }),
                menu = menu,
                draggable = item.canUp || item.canDown,
                swatch = item.action.swatch,
            )
            // the other cards have small ids
            EditorCard(ACTION_IDS + item.key, rows = listOf(row), dragKey = item.key)
        }
        val hint = when {
            view.reading -> getString(R.string.routine_reading_device)
            actions.isEmpty() -> getString(R.string.routine_do_hint)
            else -> null
        }
        val heading = EditorCard(4, getString(R.string.routine_card_do), hint, issues(view.actionIssues))
        if (!view.canAddAction) return listOf(heading) + actions
        val add = EditorButton(getString(R.string.routine_add_action)) { pickDevice(null) }
        return listOf(heading) + actions + EditorCard(6, buttons = listOf(add))
    }

    private fun askCode(item: ActionItem) {
        if (childFragmentManager.isStateSaved) return
        editor.codeTyping = ""
        RoutineCodeDialog.show(
            childFragmentManager, item.key, item.action.name,
            // after a lost change a code may still be stored, which can then be removed
            item.code == CodeStatus.SAVED || item.code == CodeStatus.ENTERED || item.code == CodeStatus.LOST,
        )
    }

    private fun testCard() = EditorCard(
        5, buttons = listOf(EditorButton(getString(R.string.routine_test_now)) { test() }),
    )

    private fun test() {
        if (childFragmentManager.isStateSaved || childFragmentManager.findFragmentByTag(RoutineTestSheet.TAG) != null) return
        val draft = editor.testRoutine() ?: return
        ViewModelProvider(this)[RoutineTestViewModel::class.java].test.open(draft)
        RoutineTestSheet().show(childFragmentManager, RoutineTestSheet.TAG)
    }

    private fun notice() {
        val notice = editor.notice ?: return
        val view = view ?: return
        editor.noticeShown()
        val text = when (notice) {
            is EditorNotice.Refused -> RoutineEditorStrings.refusal(requireContext(), notice.reason)
            EditorNotice.Unreadable -> getString(R.string.routine_device_unread)
            EditorNotice.ServerMissing -> getString(R.string.routine_server_missing)
            EditorNotice.ServerLocked -> getString(R.string.routine_server_locked)
            EditorNotice.SensorServerLocked -> getString(R.string.routine_server_locked_sensor)
            EditorNotice.StillReading -> getString(R.string.routine_still_reading)
            EditorNotice.NoTest -> getString(R.string.routine_no_test_guarded)
            EditorNotice.ServerWaitsForDevice -> getString(R.string.routine_server_still_reading)
            EditorNotice.SourceUsed -> getString(R.string.routine_source_used)
            EditorNotice.OldTrigger -> getString(R.string.routine_old_trigger)
            is EditorNotice.PhraseTaken -> getString(R.string.routine_phrase_used_by, notice.routine)
            is EditorNotice.SourceRefused -> RoutineEditorStrings.source(requireContext(), notice.reason)
            EditorNotice.StoreUnreadable -> getString(R.string.routine_no_list)
            EditorNotice.StoreNewer -> getString(R.string.routine_repair_newer)
            EditorNotice.NotSaved -> getString(R.string.routine_not_saved)
            EditorNotice.Removed -> getString(R.string.routine_removed)
            EditorNotice.CheckFirst -> getString(R.string.routine_check_first)
            EditorNotice.NoSensorValue -> getString(R.string.routine_no_sensor_value)
        }
        // stays until answered: the hub shows what the conversion waits for, and what is typed stays here
        val old = notice == EditorNotice.OldTrigger
        val bar = Snackbar.make(view, text, if (old) Snackbar.LENGTH_INDEFINITE else Snackbar.LENGTH_LONG)
        if (notice == EditorNotice.Removed) bar.setAction(R.string.undo) { editor.undo() }
        if (old) bar.setAction(R.string.routine_import_open_triggers) { startActivity(TriggersActivity.intent(requireContext())) }
        bar.show()
    }

    companion object {
        private const val ARG_ID = "id"
        private const val ARG_SCANNED_KIND = "scanned_kind"
        private const val ARG_SCANNED = "scanned"
        private const val MENU_SAVE = 1
        private const val ACTION_IDS = 100L
        private const val NAME_KEY = "routine_name"
        private const val NAME_TAG = "routine_name_dialog"
        private const val DEVICE_KEY = "routine_device"
        private const val DEVICE_TAG = "routine_device_picker"
        private const val TIME_TAG = "routine_time"
        private const val SENSOR_KEY = "routine_sensor"
        private const val VALUE_KEY = "routine_check_value"
        private const val STARTER_NAME_KEY = "routine_starter_name"
        private const val VALUE_TAG = "routine_check_value_dialog"
        private const val CHOOSE_FIELD = "field"
        private const val CHOOSE_SERVER = "server"
        private const val CHOOSE_EVENTS = "events"
        private const val CHOOSE_DAYS = "days"
        private const val CHOOSE_COMMAND = "command"
        private const val CHOOSE_LEVEL = "level"

        fun newInstance(routineId: String?, scannedKind: String? = null, scanned: String? = null) = RoutineEditorFragment().apply {
            arguments = bundleOf(ARG_ID to routineId, ARG_SCANNED_KIND to scannedKind, ARG_SCANNED to scanned)
        }
    }
}
