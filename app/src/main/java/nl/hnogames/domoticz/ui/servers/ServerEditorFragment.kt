package nl.hnogames.domoticz.ui.servers

import android.app.Activity
import android.graphics.Rect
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
import com.google.android.material.chip.ChipGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.snackbar.Snackbar
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.permissions.Feature
import nl.hnogames.domoticz.permissions.PermissionGate
import nl.hnogames.domoticz.permissions.PermissionManager
import nl.hnogames.domoticz.ui.servers.ServerDraftValidator.Code
import nl.hnogames.domoticz.ui.servers.ServerDraftValidator.Field
import nl.hnogames.domoticzapi.Utils.PhoneConnectionUtil

/**
 * The server form: address, login and a connection test. What it shows and does is decided by [ServerEditorController].
 * The address used at home has its own fields and login; [HomeWifiSection] has the networks that count as home.
 *
 * No field saves its view state: the controller holds the text, and keeps passwords out of the saved state.
 */
class ServerEditorFragment : Fragment() {
    private val model: ServerEditorViewModel by viewModels()
    private val editor get() = model.editor

    private lateinit var permissions: PermissionManager
    private var views: Views? = null
    private var wifi: HomeWifiSection? = null
    private var dialog: AlertDialog? = null
    private var rendering = false
    private var moreOpen = false

    /** The fields of one address and its login. */
    private class SideViews(
        val side: TestedAddress,
        val address: TextInputLayout,
        val port: TextInputLayout,
        val secure: MaterialSwitch,
        val httpWarning: TextView,
        val folder: TextInputLayout,
        val username: TextInputLayout,
        val passwordStatus: TextView,
        val password: TextInputLayout,
        val passwordMoves: TextView,
        val passwordChange: View,
        val passwordKeep: View,
        val passwordRemove: View,
    )

    private class Views(root: View) {
        val name: TextInputLayout = root.findViewById(R.id.server_name)
        val remote = SideViews(
            TestedAddress.REMOTE,
            root.findViewById(R.id.server_address), root.findViewById(R.id.server_port),
            root.findViewById(R.id.server_secure), root.findViewById(R.id.server_http_warning),
            root.findViewById(R.id.server_folder), root.findViewById(R.id.server_username),
            root.findViewById(R.id.server_password_status), root.findViewById(R.id.server_password),
            root.findViewById(R.id.server_password_moves), root.findViewById(R.id.server_password_change),
            root.findViewById(R.id.server_password_keep), root.findViewById(R.id.server_password_remove),
        )
        val local = SideViews(
            TestedAddress.LOCAL,
            root.findViewById(R.id.server_home_address), root.findViewById(R.id.server_home_port),
            root.findViewById(R.id.server_home_secure), root.findViewById(R.id.server_home_http_warning),
            root.findViewById(R.id.server_home_folder), root.findViewById(R.id.server_home_username),
            root.findViewById(R.id.server_home_password_status), root.findViewById(R.id.server_home_password),
            root.findViewById(R.id.server_home_password_moves), root.findViewById(R.id.server_home_password_change),
            root.findViewById(R.id.server_home_password_keep), root.findViewById(R.id.server_home_password_remove),
        )
        val more: View = root.findViewById(R.id.server_more)
        val loginPassword: View = root.findViewById(R.id.server_login_password)
        val localDiffers: MaterialSwitch = root.findViewById(R.id.server_local_differs)
        val home: View = root.findViewById(R.id.server_home)
        val wifi: View = root.findViewById(R.id.server_wifi)
        val chips: ChipGroup = root.findViewById(R.id.server_wifi_chips)
        val addNetwork: View = root.findViewById(R.id.server_wifi_add)
        val wifiPermission: View = root.findViewById(R.id.server_wifi_permission)
        val wifiAllow: View = root.findViewById(R.id.server_wifi_allow)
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
        permissions = PermissionManager.forFragment(this) { feature, granted -> onPermission(feature, granted) }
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
        bindSide(v.remote)
        bindSide(v.local)
        wifi = HomeWifiSection(requireContext(), editor) {
            permissions.request(Feature.LOCAL_SSID)
            // the dialog waits while the permission is asked for
            render()
        }
        v.localDiffers.setOnCheckedChangeListener { _, on -> if (!rendering) editor.setLocalDiffers(on) }
        v.addNetwork.setOnClickListener { editor.askNetwork() }
        v.wifiAllow.setOnClickListener { permissions.request(Feature.LOCAL_SSID) }
        v.useOnlyLocal.setOnCheckedChangeListener { _, on -> if (!rendering) editor.setUseOnlyLocal(on) }
        v.more.setOnClickListener {
            moreOpen = true
            render()
            v.remote.folder.requestFocus()
        }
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

    private fun bindSide(s: SideViews) {
        val side = s.side
        bind(s.address) { editor.setAddress(side, it) }
        bind(s.port) { editor.setPort(side, it) }
        bind(s.folder) { editor.setDirectory(side, it) }
        bind(s.username) { editor.setUsername(side, it) }
        bind(s.password) { editor.setPassword(side, it) }
        splitAddress(side, s.address.editText as TextInputEditText)
        s.secure.setOnCheckedChangeListener { _, on -> if (!rendering) editor.setSecure(side, on) }
        s.passwordChange.setOnClickListener {
            editor.changePassword(side)
            s.password.requestFocus()
        }
        s.passwordKeep.setOnClickListener { editor.keepPassword(side) }
        s.passwordRemove.setOnClickListener { editor.removePassword(side) }
    }

    private fun onPermission(feature: Feature, granted: Boolean) {
        if (feature == Feature.LOCAL_NETWORK) {
            if (granted) editor.test()
        } else if (feature == Feature.LOCAL_SSID) {
            if (granted) editor.useCurrentNetwork(PhoneConnectionUtil(requireContext()).currentSsid)
            render()
        }
    }

    override fun onResume() {
        super.onResume()
        // access can have been given in the system settings
        render()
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
        wifi?.destroy()
        wifi = null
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
    private fun splitAddress(side: TestedAddress, field: TextInputEditText) {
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
        text(v.name, draft.name, error(Field.NAME))
        renderSide(v.remote, draft.remote, Field.REMOTE_ADDRESS, Field.REMOTE_PORT)
        renderSide(v.local, draft.local, Field.LOCAL_ADDRESS, Field.LOCAL_PORT)
        val more = moreOpen || draft.remote.directory.isNotEmpty()
        v.more.isVisible = !more
        v.remote.folder.isVisible = more
        // one block for each way to sign in
        v.loginPassword.isVisible = draft.remote.signIn == SignInMethod.PASSWORD
        renderHome(v, draft)
        renderTest(v, draft)
        rendering = false
        renderDialog()
        editor.focus?.let {
            editor.focusShown()
            showField(v, it)
        }
        editor.notice?.let {
            editor.noticeShown()
            val message = when (it) {
                EditorNotice.NOT_SAVED -> R.string.server_editor_not_saved
                EditorNotice.ENTER_PASSWORD -> R.string.server_editor_enter_password
            }
            Snackbar.make(requireView(), message, Snackbar.LENGTH_LONG).show()
        }
    }

    /** Brings a field with an error into view, its message included. */
    private fun showField(v: Views, field: Field) {
        val view = when (field) {
            Field.NAME -> v.name
            Field.REMOTE_ADDRESS -> v.remote.address
            Field.REMOTE_PORT -> v.remote.port
            Field.LOCAL_ADDRESS -> v.local.address
            Field.LOCAL_PORT -> v.local.port
        }
        view.post {
            view.editText?.requestFocus()
            view.requestRectangleOnScreen(Rect(0, 0, view.width, view.height))
        }
    }

    private fun renderSide(v: SideViews, address: Endpoint, addressField: Field, portField: Field) {
        val side = v.side
        text(v.address, address.url, error(addressField))
        text(v.port, address.port, error(portField))
        text(v.folder, address.directory, null)
        v.secure.isChecked = address.secure
        v.httpWarning.isVisible = editor.isPlainPublic(side)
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
        v.localDiffers.isChecked = draft.localDiffers
        v.home.isVisible = draft.localDiffers
        // stored networks show also while no home address uses them
        v.wifi.isVisible = draft.localDiffers || draft.ssids.isNotEmpty()
        wifi?.renderChips(v.chips)
        val noLocation = v.wifi.isVisible && !PermissionGate.isUsable(requireContext(), Feature.LOCAL_SSID)
        v.wifiPermission.isVisible = noLocation
        v.wifiAllow.isVisible = noLocation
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
        wifi?.renderDialog(permissions.isIdle())
        if (step == EditorStep.NONE || step == EditorStep.ADD_NETWORK) {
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
