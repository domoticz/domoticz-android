package nl.hnogames.domoticz.ui.servers

import android.content.Context
import android.graphics.Rect
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.TextView
import androidx.core.view.isVisible
import com.google.android.material.chip.ChipGroup
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.permissions.Feature
import nl.hnogames.domoticz.permissions.LocalNetwork
import nl.hnogames.domoticz.permissions.PermissionGate
import nl.hnogames.domoticz.permissions.PermissionManager
import nl.hnogames.domoticz.ui.servers.ServerDraftValidator.Code
import nl.hnogames.domoticz.ui.servers.ServerDraftValidator.Field

/**
 * The fields of a server form, in the cards card_server_address, card_server_login and card_server_home, over the
 * controller that [editorOf] gives at that moment. The address used at home has its own fields and login;
 * [HomeWifiSection] has the networks that count as home.
 *
 * No field saves its view state: the controller holds the text, and keeps passwords out of the saved state.
 * [refresh] renders the screen again after a change the controller does not know of.
 */
class ServerFormBinder(
    root: View,
    private val editorOf: () -> ServerEditorController,
    private val permissions: () -> PermissionManager,
    private val refresh: () -> Unit,
) {
    private val context = root.context
    private val editor get() = editorOf()
    private var rendering = false

    /** The main address as it was when last not being typed, so that nothing comes and goes while it is. */
    private var settledAddress: String? = null

    /** The optional fields of the address were asked for. */
    var moreOpen = false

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

    private val name: TextInputLayout = root.findViewById(R.id.server_name)
    private val remote = SideViews(
        TestedAddress.REMOTE,
        root.findViewById(R.id.server_address), root.findViewById(R.id.server_port),
        root.findViewById(R.id.server_secure), root.findViewById(R.id.server_http_warning),
        root.findViewById(R.id.server_folder), root.findViewById(R.id.server_username),
        root.findViewById(R.id.server_password_status), root.findViewById(R.id.server_password),
        root.findViewById(R.id.server_password_moves), root.findViewById(R.id.server_password_change),
        root.findViewById(R.id.server_password_keep), root.findViewById(R.id.server_password_remove),
    )
    private val local = SideViews(
        TestedAddress.LOCAL,
        root.findViewById(R.id.server_home_address), root.findViewById(R.id.server_home_port),
        root.findViewById(R.id.server_home_secure), root.findViewById(R.id.server_home_http_warning),
        root.findViewById(R.id.server_home_folder), root.findViewById(R.id.server_home_username),
        root.findViewById(R.id.server_home_password_status), root.findViewById(R.id.server_home_password),
        root.findViewById(R.id.server_home_password_moves), root.findViewById(R.id.server_home_password_change),
        root.findViewById(R.id.server_home_password_keep), root.findViewById(R.id.server_home_password_remove),
    )
    private val more: View = root.findViewById(R.id.server_more)
    private val loginPassword: View = root.findViewById(R.id.server_login_password)
    private val localDiffers: MaterialSwitch = root.findViewById(R.id.server_local_differs)
    private val home: View = root.findViewById(R.id.server_home)
    private val homeReplaced: View = root.findViewById(R.id.server_home_replaced)
    private val wifiHint: TextView = root.findViewById(R.id.server_wifi_hint)
    private val wifi: View = root.findViewById(R.id.server_wifi)
    private val chips: ChipGroup = root.findViewById(R.id.server_wifi_chips)
    private val addNetwork: View = root.findViewById(R.id.server_wifi_add)
    private val wifiPermission: View = root.findViewById(R.id.server_wifi_permission)
    private val wifiAllow: View = root.findViewById(R.id.server_wifi_allow)
    private val useOnlyLocal: MaterialSwitch = root.findViewById(R.id.server_use_only_local)

    private val wifiSection = HomeWifiSection(context, editorOf) {
        // reading the name once needs no background access
        permissions().request(Feature.LOCAL_SSID, includeBackground = false)
        // the dialog waits while the permission is asked for
        refresh()
    }

    init {
        bind(name) { editor.setName(it) }
        bindSide(remote)
        bindSide(local)
        localDiffers.setOnCheckedChangeListener { _, on -> if (!rendering) editor.setLocalDiffers(on) }
        addNetwork.setOnClickListener { editor.askNetwork() }
        wifiAllow.setOnClickListener { permissions().request(Feature.LOCAL_SSID) }
        useOnlyLocal.setOnCheckedChangeListener { _, on -> if (!rendering) editor.setUseOnlyLocal(on) }
        more.setOnClickListener {
            moreOpen = true
            refresh()
            remote.folder.requestFocus()
        }
    }

    fun render() {
        rendering = true
        val draft = editor.draft
        text(name, draft.name, error(Field.NAME))
        renderSide(remote, draft.remote, Field.REMOTE_ADDRESS, Field.REMOTE_PORT)
        renderSide(local, draft.local, Field.LOCAL_ADDRESS, Field.LOCAL_PORT)
        val showMore = moreOpen || draft.remote.directory.isNotEmpty()
        more.isVisible = !showMore
        remote.folder.isVisible = showMore
        // one block for each way to sign in
        loginPassword.isVisible = draft.remote.signIn == SignInMethod.PASSWORD
        renderHome(draft)
        rendering = false
    }

    /** Shows the dialog that adds a home network when asked for and [show] allows it. */
    fun renderDialog(show: Boolean) = wifiSection.renderDialog(show)

    fun destroy() = wifiSection.destroy()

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
        field.setOnFocusChangeListener { _, focused ->
            if (focused || !field.isAttachedToWindow) return@setOnFocusChangeListener
            editor.commitAddress(side)
            // what was left to judge until now
            field.post { if (field.isAttachedToWindow) refresh() }
        }
        field.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                if (rendering || count <= 1 || s == null) return
                if (s.substring(start, start + count).contains("://")) field.post { if (field.isAttachedToWindow) editor.commitAddress(side) }
            }

            override fun afterTextChanged(s: Editable?) = Unit
        })
    }

    /** Brings a field with an error into view, its message included. */

    /** Brings a field with an error into view, its message included. */
    fun showField(field: Field) {
        val view = when (field) {
            Field.NAME -> name
            Field.REMOTE_ADDRESS -> remote.address
            Field.REMOTE_PORT -> remote.port
            Field.LOCAL_ADDRESS -> local.address
            Field.LOCAL_PORT -> local.port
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
        status?.let { v.passwordStatus.showText(context.getString(it)) }
        v.password.isVisible = view == PasswordView.FIELD || view == PasswordView.RETYPE
        text(v.password, (address.password as? Password.Set)?.value.orEmpty(), null)
        v.passwordMoves.isVisible = editor.passwordMoves(side)
        v.passwordChange.isVisible = view == PasswordView.SAVED || view == PasswordView.REMOVED
        v.passwordKeep.isVisible = stored && view != PasswordView.SAVED
        v.passwordRemove.isVisible = view == PasswordView.SAVED || view == PasswordView.RETYPE ||
            view == PasswordView.FIELD && stored
    }

    private fun renderHome(draft: ServerDraft) {
        localDiffers.isChecked = draft.localDiffers
        home.isVisible = draft.localDiffers
        homeReplaced.isVisible = editor.replacesHome
        if (settledAddress == null || remote.address.editText?.hasFocus() != true) settledAddress = draft.remote.url
        val forHttp = draft.needsHomeWifi(settledAddress.orEmpty(), editor.baseline)
        wifiHint.isVisible = draft.localDiffers || forHttp
        wifiHint.text = when {
            !forHttp -> context.getString(R.string.server_editor_wifi_hint)
            draft.keepsStoredLocal(editor.baseline) -> context.getString(
                R.string.server_editor_wifi_hint_http_local,
                LocalNetwork.hostOf(editor.baseline.local.url).orEmpty(),
            )
            else -> context.getString(R.string.server_editor_wifi_hint_http)
        }
        // stored networks show also while no home address uses them
        wifi.isVisible = draft.localDiffers || forHttp || draft.ssids.isNotEmpty()
        wifiSection.renderChips(chips)
        val noLocation = (draft.localDiffers || forHttp) && !PermissionGate.isUsable(context, Feature.LOCAL_SSID)
        wifiPermission.isVisible = noLocation
        wifiAllow.isVisible = noLocation
        useOnlyLocal.isVisible = editor.offersUseOnlyLocal
        useOnlyLocal.isChecked = draft.useOnlyLocal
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
        val message = error?.let { context.getString(it) }
        if (field.error?.toString() != message) field.error = message
    }
}

/** Sets the text only when it changes, so that a live region does not read it again. */
internal fun TextView.showText(message: String) {
    if (text.toString() != message) text = message
    isVisible = message.isNotEmpty()
}

internal fun Context.describe(result: ConnectionTestResult): String = when (result) {
    is ConnectionTestResult.Ok -> result.version?.let { getString(R.string.server_editor_test_ok_version, it) }
        ?: getString(R.string.server_editor_test_ok)
    ConnectionTestResult.CannotReach -> getString(R.string.server_editor_test_unreachable)
    ConnectionTestResult.CertificateRefused -> getString(R.string.server_editor_test_certificate)
    ConnectionTestResult.WrongCredentials -> getString(R.string.server_editor_test_credentials)
    ConnectionTestResult.NotDomoticz -> getString(R.string.server_editor_test_not_domoticz)
    ConnectionTestResult.NoRights -> getString(R.string.server_editor_test_no_rights)
    ConnectionTestResult.LocalNetworkPermission -> getString(R.string.server_editor_test_permission)
    ConnectionTestResult.Failed -> getString(R.string.server_editor_test_failed)
    is ConnectionTestResult.CodeNeeded ->
        getString(if (result.wrong) R.string.sign_in_code_wrong else R.string.server_editor_test_code)
}
