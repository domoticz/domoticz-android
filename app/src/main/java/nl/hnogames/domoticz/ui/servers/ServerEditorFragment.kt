package nl.hnogames.domoticz.ui.servers

import android.app.Activity
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AlertDialog
import androidx.core.os.bundleOf
import androidx.core.view.MenuProvider
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.snackbar.Snackbar
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.permissions.Feature
import nl.hnogames.domoticz.permissions.PermissionManager
import nl.hnogames.domoticz.ui.servers.ServerDraftValidator.Code
import nl.hnogames.domoticz.ui.servers.ServerDraftValidator.Field

/**
 * The server form: address, login and a connection test. What it shows and does is decided by [ServerEditorController].
 * A separate address for home use is only shown here; it is kept as it is.
 *
 * No field saves its view state: the controller holds the text, and keeps passwords out of the saved state.
 */
class ServerEditorFragment : Fragment() {
    private val model: ServerEditorViewModel by viewModels()
    private val editor get() = model.editor
    private val side = TestedAddress.REMOTE

    private lateinit var permissions: PermissionManager
    private var views: Views? = null
    private var dialog: AlertDialog? = null
    private var rendering = false
    private var moreOpen = false

    private class Views(root: View) {
        val name: TextInputLayout = root.findViewById(R.id.server_name)
        val address: TextInputLayout = root.findViewById(R.id.server_address)
        val port: TextInputLayout = root.findViewById(R.id.server_port)
        val secure: MaterialSwitch = root.findViewById(R.id.server_secure)
        val httpWarning: TextView = root.findViewById(R.id.server_http_warning)
        val more: View = root.findViewById(R.id.server_more)
        val folder: TextInputLayout = root.findViewById(R.id.server_folder)
        val loginPassword: View = root.findViewById(R.id.server_login_password)
        val username: TextInputLayout = root.findViewById(R.id.server_username)
        val passwordStatus: TextView = root.findViewById(R.id.server_password_status)
        val password: TextInputLayout = root.findViewById(R.id.server_password)
        val passwordMoves: TextView = root.findViewById(R.id.server_password_moves)
        val passwordChange: View = root.findViewById(R.id.server_password_change)
        val passwordKeep: View = root.findViewById(R.id.server_password_keep)
        val passwordRemove: View = root.findViewById(R.id.server_password_remove)
        val homeCard: View = root.findViewById(R.id.server_home_card)
        val home: View = root.findViewById(R.id.server_home)
        val homeAddress: TextView = root.findViewById(R.id.server_home_address)
        val homeError: TextView = root.findViewById(R.id.server_home_error)
        val homePasswordRemove: View = root.findViewById(R.id.server_home_password_remove)
        val useOnlyLocal: MaterialSwitch = root.findViewById(R.id.server_use_only_local)
        val test: TextView = root.findViewById(R.id.server_test)
        val progress: View = root.findViewById(R.id.server_test_progress)
        val result: TextView = root.findViewById(R.id.server_test_result)
        val allow: View = root.findViewById(R.id.server_test_allow)
    }

    /** A certificate question can keep a test waiting; say so after a while. */
    private val stillWaiting = Runnable {
        views?.result?.let { show(it, getString(R.string.server_editor_test_waiting)) }
    }
    private var waitingFor: TestedAddress? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        moreOpen = savedInstanceState?.getBoolean(STATE_MORE) == true
        permissions = PermissionManager.forFragment(this) { _, granted -> if (granted) editor.test() }
        editor.start(arguments?.getString(ARG_ID), arguments?.getString(ARG_NAME))
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View =
        inflater.inflate(R.layout.fragment_server_editor, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val v = Views(view)
        views = v
        if (editor.missing) {
            Toast.makeText(requireContext(), R.string.server_no_longer_exists, Toast.LENGTH_LONG).show()
            requireActivity().finish()
            return
        }
        bind(v.name) { editor.setName(it) }
        bind(v.address) { editor.setAddress(side, it) }
        bind(v.port) { editor.setPort(side, it) }
        bind(v.folder) { editor.setDirectory(side, it) }
        bind(v.username) { editor.setUsername(side, it) }
        bind(v.password) { editor.setPassword(side, it) }
        splitAddress(v.address.editText as TextInputEditText)
        v.secure.setOnCheckedChangeListener { _, on -> if (!rendering) editor.setSecure(side, on) }
        v.useOnlyLocal.setOnCheckedChangeListener { _, on -> if (!rendering) editor.setUseOnlyLocal(on) }
        v.more.setOnClickListener {
            moreOpen = true
            render()
            v.folder.requestFocus()
        }
        v.passwordChange.setOnClickListener {
            editor.changePassword(side)
            v.password.requestFocus()
        }
        v.passwordKeep.setOnClickListener { editor.keepPassword(side) }
        v.passwordRemove.setOnClickListener { editor.removePassword(side) }
        v.homePasswordRemove.setOnClickListener { editor.removePassword(TestedAddress.LOCAL) }
        v.test.setOnClickListener { if (editor.testing != null) editor.cancelTest() else editor.test() }
        v.allow.setOnClickListener { permissions.request(Feature.LOCAL_NETWORK) }

        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = editor.close()
        })
        requireActivity().addMenuProvider(object : MenuProvider {
            override fun onCreateMenu(menu: Menu, menuInflater: MenuInflater) {
                menu.add(Menu.NONE, MENU_SAVE, Menu.NONE, R.string.server_editor_save)
                    .setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS)
            }

            override fun onMenuItemSelected(item: MenuItem): Boolean {
                if (item.itemId != MENU_SAVE) return false
                editor.save()
                return true
            }
        }, viewLifecycleOwner, Lifecycle.State.STARTED)

        model.changes.observe(viewLifecycleOwner) { render() }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(STATE_MORE, moreOpen)
    }

    override fun onDestroyView() {
        views?.result?.removeCallbacks(stillWaiting)
        waitingFor = null
        dialog?.setOnDismissListener(null)
        dialog?.dismiss()
        dialog = null
        views = null
        super.onDestroyView()
    }

    private fun bind(field: TextInputLayout, onText: (String) -> Unit) {
        field.editText?.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                if (!rendering) onText(s?.toString().orEmpty())
            }
        })
    }

    /** A URL is split over the fields when the field is left, or right away when it was pasted. */
    private fun splitAddress(field: TextInputEditText) {
        field.setOnFocusChangeListener { _, focused -> if (!focused && views != null) editor.commitAddress(side) }
        field.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                if (rendering || count <= 1 || s == null) return
                if (s.substring(start, start + count).contains("://")) field.post { if (views != null) editor.commitAddress(side) }
            }

            override fun afterTextChanged(s: Editable?) = Unit
        })
    }

    private fun render() {
        val v = views ?: return
        editor.finished?.let { stored ->
            if (stored) requireActivity().setResult(Activity.RESULT_OK)
            requireActivity().finish()
            return
        }
        rendering = true
        val draft = editor.draft
        val address = draft.remote
        text(v.name, draft.name, error(Field.NAME))
        text(v.address, address.url, error(Field.REMOTE_ADDRESS))
        text(v.port, address.port, error(Field.REMOTE_PORT))
        text(v.folder, address.directory, null)
        v.secure.isChecked = address.secure
        v.httpWarning.isVisible = editor.isPlainPublic(side)
        val more = moreOpen || address.directory.isNotEmpty()
        v.more.isVisible = !more
        v.folder.isVisible = more
        renderLogin(v, address)
        renderHome(v, draft)
        renderTest(v, draft)
        rendering = false
        renderDialog()
        editor.notice?.let {
            editor.noticeShown()
            val message = when (it) {
                EditorNotice.NOT_SAVED -> R.string.server_editor_not_saved
                EditorNotice.ENTER_PASSWORD -> R.string.server_editor_enter_password
            }
            Snackbar.make(requireView(), message, Snackbar.LENGTH_LONG).show()
        }
    }

    private fun renderLogin(v: Views, address: Endpoint) {
        // one block for each way to sign in
        v.loginPassword.isVisible = address.signIn == SignInMethod.PASSWORD
        text(v.username, address.username, null)
        val stored = editor.hasStoredPassword(side)
        var view = editor.passwordView(side)
        // nothing to remove: an empty field says it
        if (view == PasswordView.REMOVED && !stored) view = PasswordView.FIELD
        val status = when (view) {
            PasswordView.SAVED -> R.string.server_editor_password_saved
            PasswordView.REMOVED -> R.string.server_editor_password_removed
            PasswordView.RETYPE -> R.string.server_editor_enter_password
            PasswordView.FIELD -> null
        }
        v.passwordStatus.isVisible = status != null
        status?.let { show(v.passwordStatus, getString(it)) }
        v.password.isVisible = view == PasswordView.FIELD || view == PasswordView.RETYPE
        text(v.password, (address.password as? Password.Set)?.value.orEmpty(), null)
        v.passwordMoves.isVisible = editor.passwordMoves(side)
        v.passwordChange.isVisible = view == PasswordView.SAVED || view == PasswordView.REMOVED
        v.passwordKeep.isVisible = stored && view != PasswordView.SAVED
        v.passwordRemove.isVisible = view == PasswordView.SAVED || view == PasswordView.RETYPE ||
            view == PasswordView.FIELD && stored
    }

    private fun renderHome(v: Views, draft: ServerDraft) {
        v.homeCard.isVisible = draft.localDiffers || draft.ssids.isNotEmpty() || editor.offersUseOnlyLocal
        v.home.isVisible = draft.localDiffers || draft.ssids.isNotEmpty()
        val lines = mutableListOf<String>()
        if (draft.localDiffers) {
            val local = draft.local
            val scheme = if (local.secure) "https" else "http"
            val folder = if (local.directory.isEmpty()) "" else "/" + local.directory
            lines += "$scheme://${local.url}:${local.port}$folder"
            if (local.username.isNotEmpty()) lines += getString(R.string.server_editor_home_user, local.username)
        }
        if (draft.ssids.isNotEmpty()) lines += getString(R.string.server_editor_home_wifi, draft.ssids.joinToString())
        v.homeAddress.text = lines.joinToString("\n")
        val error = error(Field.LOCAL_ADDRESS) ?: error(Field.LOCAL_PORT)
        v.homeError.isVisible = error != null
        error?.let { show(v.homeError, getString(it)) }
        v.homePasswordRemove.isVisible = editor.passwordView(TestedAddress.LOCAL) == PasswordView.RETYPE
        v.useOnlyLocal.isVisible = editor.offersUseOnlyLocal
        v.useOnlyLocal.isChecked = draft.useOnlyLocal
    }

    private fun renderTest(v: Views, draft: ServerDraft) {
        val testing = editor.testing
        v.test.setText(if (testing != null) R.string.cancel else R.string.server_editor_test)
        v.progress.isVisible = testing != null
        val lines = editor.results.map { (tested, result) -> line(draft, tested, describe(result)) }.toMutableList()
        if (testing != null) lines += line(draft, testing, getString(R.string.server_editor_testing))
        if (testing != waitingFor) {
            waitingFor = testing
            v.result.removeCallbacks(stillWaiting)
            if (testing != null) v.result.postDelayed(stillWaiting, WAITING_AFTER_MS)
            show(v.result, lines.joinToString("\n"))
        } else if (testing == null) {
            show(v.result, lines.joinToString("\n"))
        }
        v.result.isVisible = v.result.text.isNotEmpty()
        v.allow.isVisible = testing == null && ConnectionTestResult.LocalNetworkPermission in editor.results.values
    }

    /** With two addresses each line says which one it is about. */
    private fun line(draft: ServerDraft, tested: TestedAddress, message: String): String {
        if (!draft.localDiffers) return message
        val label = if (tested == TestedAddress.LOCAL) R.string.server_editor_at_home else R.string.server_editor_address
        return getString(R.string.server_editor_test_line, getString(label), message)
    }

    private fun describe(result: ConnectionTestResult): String = when (result) {
        is ConnectionTestResult.Ok -> result.version?.let { getString(R.string.server_editor_test_ok_version, it) }
            ?: getString(R.string.server_editor_test_ok)
        ConnectionTestResult.CannotReach -> getString(R.string.server_editor_test_unreachable)
        ConnectionTestResult.CertificateRefused -> getString(R.string.server_editor_test_certificate)
        ConnectionTestResult.WrongCredentials -> getString(R.string.server_editor_test_credentials)
        ConnectionTestResult.NotDomoticz -> getString(R.string.server_editor_test_not_domoticz)
        ConnectionTestResult.NoRights -> getString(R.string.server_editor_test_no_rights)
        ConnectionTestResult.LocalNetworkPermission -> getString(R.string.server_editor_test_permission)
        ConnectionTestResult.Failed -> getString(R.string.server_editor_test_failed)
    }

    private fun error(field: Field): Int? {
        val issue = editor.issues.firstOrNull { it.field == field && it.blocks } ?: return null
        return when (issue.code) {
            Code.DUPLICATE -> R.string.server_editor_name_taken
            Code.INVALID -> if (field == Field.REMOTE_PORT || field == Field.LOCAL_PORT) R.string.server_editor_port_invalid
            else R.string.server_editor_address_invalid
            else -> R.string.server_editor_required
        }
    }

    private fun text(field: TextInputLayout, value: String, error: Int?) {
        val input = field.editText ?: return
        if (input.text.toString() != value) {
            input.setText(value)
            input.setSelection(input.text.length)
        }
        val message = error?.let { getString(it) }
        if (field.error?.toString() != message) field.error = message
    }

    /** Sets the text only when it changes, so that a live region does not read it again. */
    private fun show(view: TextView, message: String) {
        if (view.text.toString() != message) view.text = message
        view.isVisible = message.isNotEmpty()
    }

    private fun renderDialog() {
        val step = editor.step
        if (step == EditorStep.NONE) {
            dialog?.setOnDismissListener(null)
            dialog?.dismiss()
            dialog = null
            return
        }
        if (dialog?.isShowing == true) return
        val builder = MaterialAlertDialogBuilder(requireContext())
        if (step == EditorStep.DISCARD) {
            builder.setTitle(R.string.server_editor_discard_title)
                .setPositiveButton(R.string.server_editor_discard) { _, _ -> editor.discard() }
                .setNegativeButton(R.string.server_editor_keep_editing, null)
        } else {
            builder.setTitle(R.string.server_editor_gone_title)
                .setMessage(R.string.server_editor_gone_message)
                .setPositiveButton(R.string.server_editor_gone_add) { _, _ -> editor.addAsNew() }
                .setNegativeButton(R.string.cancel, null)
        }
        dialog = builder.create().apply {
            // a button answers by itself; anything else that closes it means "not now"
            setOnDismissListener {
                dialog = null
                if (editor.step == step) editor.dismiss()
            }
            show()
        }
    }

    companion object {
        private const val ARG_ID = "server_id"
        private const val ARG_NAME = "server_name"
        private const val STATE_MORE = "more_open"
        private const val MENU_SAVE = Menu.FIRST
        private const val WAITING_AFTER_MS = 5_000L

        fun newInstance(id: String?, name: String?) = ServerEditorFragment().apply {
            arguments = bundleOf(ARG_ID to id, ARG_NAME to name)
        }
    }
}
