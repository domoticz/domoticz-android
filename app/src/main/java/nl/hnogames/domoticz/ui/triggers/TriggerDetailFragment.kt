package nl.hnogames.domoticz.ui.triggers

import android.os.Bundle
import android.view.View
import android.widget.TextView
import androidx.core.os.bundleOf
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.Fragment
import com.google.android.material.button.MaterialButton
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.snackbar.Snackbar
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.triggers.TriggerOutcome
import nl.hnogames.domoticz.triggers.routine.RoutineStore
import nl.hnogames.domoticz.ui.dialog.TextInputDialogFragment
import java.util.Locale

/**
 * The edit screen of one stored trigger: name, device (with level and password), what happens, enabled, server, Test and
 * Delete. Every row saves at once through [TriggerEntryEditor] and so [TriggerRepository]; nothing is held back until a
 * "Save". The entry is found again by kind and [TriggerKey] on every refresh, so the screen never holds an old copy.
 * It has no sheet code, so a two-pane layout can host it too; what it needs from its host is [TriggerHubHost].
 */
class TriggerDetailFragment : Fragment(R.layout.fragment_trigger_detail) {
    private val kind: TriggerKind get() = TriggerKind.valueOf(requireArguments().getString(ARG_KIND)!!)
    private val key: TriggerKey get() = TriggerKey(requireArguments().getString(ARG_ID), requireArguments().getInt(ARG_OCC))

    private lateinit var repo: TriggerRepository
    private lateinit var editor: TriggerEntryEditor
    private lateinit var chain: TriggerLinkChainController

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        repo = TriggerRepository.create(requireContext())
        editor = TriggerEntryEditor(repo, RoutineStore.claimedBy(requireContext()))
        chain = TriggerLinkChainController(this, "detail") { result -> handle(editor.link(kind, key, result)) }
        chain.restore(savedInstanceState)
        RoutineConfirmDialog.listen(childFragmentManager, this) { _, _ -> deleteNow() }
        TextInputDialogFragment.listen(childFragmentManager, this, KEY_NAME) { handle(editor.apply(kind, key, TriggerEdit.Rename(it))) }
        TextInputDialogFragment.listen(childFragmentManager, this, KEY_PASSWORD) { handle(editor.apply(kind, key, TriggerEdit.SetPassword(it))) }
        // the place sheet saves by itself; this only shows what it changed
        childFragmentManager.setFragmentResultListener(TriggerPlaceSheet.RESULT_KEY, this) { _, _ -> refresh() }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        chain.save(outState)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        view.findViewById<View>(R.id.row_name).setOnClickListener { showRename() }
        view.findViewById<View>(R.id.row_location).setOnClickListener { TriggerPlaceSheet.show(childFragmentManager, key) }
        view.findViewById<View>(R.id.row_radius).setOnClickListener { TriggerPlaceSheet.show(childFragmentManager, key) }
        view.findViewById<View>(R.id.row_device).setOnClickListener { startChain() }
        view.findViewById<View>(R.id.row_level).setOnClickListener { startChain() }
        view.findViewById<View>(R.id.row_password).setOnClickListener { showPassword() }
        view.findViewById<MaterialButton>(R.id.detail_move_server).setOnClickListener { moveToActive() }
        view.findViewById<MaterialButton>(R.id.detail_test).setOnClickListener { test() }
        view.findViewById<MaterialButton>(R.id.detail_delete).setOnClickListener { delete() }
        view.findViewById<MaterialButton>(R.id.detail_make_routine).setOnClickListener { makeRoutine() }
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun row(): TriggerRow? = repo.rows(kind).firstOrNull { it.draft.key == key }

    private fun refresh() {
        val view = view ?: return
        val row = row()
        if (row == null) {
            message(getString(R.string.trigger_gone))
            hubHostOf(this)?.onTriggerChanged()
            (parentFragment as? DialogFragment)?.dismissAllowingStateLoss()
            return
        }
        val d = row.draft
        val ctx = requireContext()
        view.findViewById<TextView>(R.id.detail_title).text = TriggerKindUi.shownName(kind, d.name).ifBlank { TriggerTexts.kindName(ctx, kind) }
        val source = if (kind == TriggerKind.QR) TriggerDisplayText.of(TriggerQr.text(d.detail), 40) else d.detail
        view.findViewById<TextView>(R.id.detail_source).apply {
            text = source
            visibility = if (source.isBlank()) View.GONE else View.VISIBLE
        }
        view.findViewById<TextView>(R.id.value_name).text = d.name
        val place = kind == TriggerKind.GEOFENCE
        view.findViewById<View>(R.id.row_location).visibility = if (place) View.VISIBLE else View.GONE
        view.findViewById<View>(R.id.row_radius).visibility = if (place) View.VISIBLE else View.GONE
        if (place) {
            val p = d.latLng
            view.findViewById<TextView>(R.id.value_location).text =
                if (p == null) getString(R.string.trigger_place_none)
                else getString(R.string.trigger_place_coordinates, String.format(Locale.ROOT, "%.5f", p.latitude), String.format(Locale.ROOT, "%.5f", p.longitude))
            view.findViewById<TextView>(R.id.value_radius).text = getString(R.string.trigger_place_metres, d.radius ?: TriggerRadius.DEFAULT)
        }
        view.findViewById<TextView>(R.id.value_device).text = TriggerTexts.deviceLine(ctx, TriggerHubSections.deviceLine(d.copy(value = null)))
        view.findViewById<View>(R.id.row_level).visibility = if (d.hasDevice && !d.value.isNullOrEmpty()) View.VISIBLE else View.GONE
        view.findViewById<TextView>(R.id.value_level).text = d.value.orEmpty()
        view.findViewById<View>(R.id.row_password).visibility = if (d.hasDevice && d.password.isNotEmpty()) View.VISIBLE else View.GONE
        view.findViewById<TextView>(R.id.value_password).setText(if (d.password.isNotEmpty()) R.string.trigger_detail_password_set else R.string.trigger_detail_password_unset)

        val usedBy = usedBy(d)
        view.findViewById<TextView>(R.id.value_what).text =
            if (usedBy != null) RoutineTexts.usedBy(ctx, usedBy)
            else if (!d.hasDevice) getString(R.string.trigger_summary_none)
            else TriggerTexts.summary(
                ctx, TriggerActionSummary.of(kind, null, d.isSceneOrGroup, false, d.value),
                d.deviceName.ifBlank { getString(R.string.trigger_device_unnamed, d.deviceIdx) },
            )

        view.findViewById<MaterialSwitch>(R.id.detail_enabled).apply {
            contentDescription = d.name.ifBlank { TriggerTexts.kindName(ctx, kind) }
            setOnCheckedChangeListener(null)
            isChecked = d.enabled
            setOnCheckedChangeListener { _, on -> handle(editor.apply(kind, key, TriggerEdit.SetEnabled(on))) }
        }

        val serverText = if (row.serverMissing) getString(R.string.trigger_server_missing) else d.serverName.orEmpty()
        view.findViewById<View>(R.id.row_server).visibility = if (serverText.isBlank()) View.GONE else View.VISIBLE
        view.findViewById<TextView>(R.id.value_server).text = serverText
        view.findViewById<View>(R.id.detail_move_server).visibility = if (row.serverMissing) View.VISIBLE else View.GONE
        view.findViewById<View>(R.id.detail_test).isEnabled = row.canEnable
        // the test runs the trigger's own action, without the checks of a routine that holds it
        view.findViewById<View>(R.id.detail_test).visibility = if (usedBy == null) View.VISIBLE else View.GONE
        view.findViewById<View>(R.id.detail_make_routine).visibility =
            if (usedBy == null && kind != TriggerKind.SPEECH) View.VISIBLE else View.GONE
    }

    private fun usedBy(d: TriggerDraft): UsedBy? {
        val store = RoutineStore.of(requireContext())
        return RoutineHubSection.usedBy(RoutineHubInput(store.list(), store::isClaimed, { null }, { false }), kind, d.runId)
    }

    private fun makeRoutine() {
        hubHostOf(this)?.onMakeRoutine(kind, key)
        (parentFragment as? DialogFragment)?.dismissAllowingStateLoss()
    }

    /** Shows what [outcome] of an edit means, and reloads. */
    private fun handle(outcome: TriggerEntryEditor.Outcome) {
        when (outcome) {
            is TriggerEntryEditor.Outcome.Saved -> hubHostOf(this)?.onTriggerChanged()
            is TriggerEntryEditor.Outcome.Unchanged -> Unit
            TriggerEntryEditor.Outcome.NeedsLink -> startChain()
            is TriggerEntryEditor.Outcome.Refused -> message(TriggerTexts.refusal(requireContext(), outcome.reason))
            TriggerEntryEditor.Outcome.Gone -> message(getString(R.string.trigger_gone))
        }
        refresh()
    }

    private fun startChain() {
        val d = row()?.draft ?: return
        chain.start(TriggerLinkTarget.encode(kind, key), d.serverId, d.serverName, kind == TriggerKind.SPEECH)
    }

    private fun showRename() {
        val d = row()?.draft ?: return
        TextInputDialogFragment.show(
            childFragmentManager, "detail:rename", KEY_NAME, getString(R.string.trigger_rename_title), null,
            getString(R.string.trigger_name_hint), d.name, requireNonBlank = true,
        )
    }

    private fun showPassword() {
        TextInputDialogFragment.show(
            childFragmentManager, "detail:password", KEY_PASSWORD, getString(R.string.trigger_password_title), null,
            getString(R.string.trigger_password_title), null, password = true, requireNonBlank = true,
        )
    }

    private fun moveToActive() {
        val active = repo.activeServer()
        handle(editor.apply(kind, key, TriggerEdit.MoveToActiveServer(active?.serverUniqueId, active?.serverName)))
    }

    private fun test() {
        val d = row()?.draft ?: return
        val name = d.name.ifBlank { TriggerTexts.kindName(requireContext(), kind) }
        // a routine may have taken the trigger over since the sheet was drawn
        usedBy(d)?.let {
            refresh()
            message(RoutineTexts.usedBy(requireContext(), it))
            return
        }
        TriggerTestRunner.run(requireContext(), kind, d) { outcome ->
            if (view == null) return@run
            hubHostOf(this)?.onTriggerChanged()
            val text = getString(R.string.trigger_test_result, name, TriggerTexts.outcome(requireContext(), outcome))
            if (outcome == TriggerOutcome.WRONG_CODE) message(text, getString(R.string.trigger_update_password)) { showPassword() }
            else message(text)
        }
    }

    private fun delete() {
        val d = row()?.draft ?: return
        val using = d.runId?.let { RoutineHubSection.using(RoutineStore.of(requireContext()).list(), kind, it) }.orEmpty()
        if (using.isEmpty()) {
            deleteNow()
            return
        }
        RoutineConfirmDialog.show(
            childFragmentManager, "delete_trigger", "", getString(R.string.routine_delete_trigger_title),
            getString(R.string.routine_delete_trigger_message, RoutineTexts.names(requireContext(), using)), getString(R.string.delete),
        )
    }

    private fun deleteNow() {
        val d = row()?.draft ?: return
        val removed = repo.remove(kind, key)
        if (removed == null) {
            message(getString(R.string.trigger_gone))
            return
        }
        val host = hubHostOf(this)
        host?.onTriggerDeleted(removed, d.name.ifBlank { TriggerTexts.kindName(requireContext(), kind) })
        (parentFragment as? DialogFragment)?.dismissAllowingStateLoss()
    }

    private fun message(text: String, actionLabel: String? = null, action: (() -> Unit)? = null) {
        val v = view ?: return
        Snackbar.make(v, text, Snackbar.LENGTH_LONG).apply {
            if (actionLabel != null && action != null) setAction(actionLabel) { action() }
        }.show()
    }

    companion object {
        private const val ARG_KIND = "kind"
        private const val ARG_ID = "id"
        private const val ARG_OCC = "occurrence"
        private const val KEY_NAME = "detail:name"
        private const val KEY_PASSWORD = "detail:password_result"

        fun newInstance(kind: TriggerKind, key: TriggerKey) = TriggerDetailFragment().apply {
            arguments = bundleOf(ARG_KIND to kind.name, ARG_ID to key.id, ARG_OCC to key.occurrence)
        }
    }
}
