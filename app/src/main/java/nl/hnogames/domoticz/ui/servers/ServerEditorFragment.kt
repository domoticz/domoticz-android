package nl.hnogames.domoticz.ui.servers

import nl.hnogames.domoticz.ui.message.AppMessage
import nl.hnogames.domoticz.ui.message.MessageKind
import nl.hnogames.domoticz.ui.message.AppMessages
import android.app.Activity
import android.os.Bundle
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AlertDialog
import androidx.core.os.bundleOf
import androidx.core.view.MenuProvider
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.permissions.Feature
import nl.hnogames.domoticz.permissions.PermissionManager

/**
 * The server form: address, login and a connection test. What it shows and does is decided by [ServerEditorController],
 * the fields are those of [ServerFormBinder].
 */
class ServerEditorFragment : Fragment() {
    private val model: ServerEditorViewModel by viewModels()
    private val editor get() = model.editor

    private lateinit var permissions: PermissionManager
    private var views: Views? = null
    private var form: ServerFormBinder? = null
    private var dialog: AlertDialog? = null
    private val codePrompt = CodePrompt()
    private var moreOpen = false

    private class Views(root: View) {
        val test: TextView = root.findViewById(R.id.server_test)
        val progress: View = root.findViewById(R.id.server_test_progress)
        val result: TextView = root.findViewById(R.id.server_test_result)
        val allow: View = root.findViewById(R.id.server_test_allow)
        val signIn: View = root.findViewById(R.id.server_test_sign_in)
    }

    /** A certificate question can keep a test waiting; say so after a while. */
    private val stillWaiting = Runnable {
        views?.result?.let { it.showText(getString(R.string.server_editor_test_waiting)) }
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
            AppMessages.showNext(
                requireActivity(),
                AppMessage(getString(R.string.server_no_longer_exists), MessageKind.ERROR, true, fixed = true),
            )
            requireActivity().finish()
            return
        }
        form = ServerFormBinder(view, { editor }, { permissions }, ::render).also { it.moreOpen = moreOpen }
        v.test.setOnClickListener { if (editor.testing != null) editor.cancelTest() else editor.test() }
        v.signIn.setOnClickListener { editor.offerCode() }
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

    private fun onPermission(feature: Feature, granted: Boolean) {
        if (feature == Feature.LOCAL_NETWORK) {
            if (granted) editor.test()
        } else if (feature == Feature.LOCAL_SSID) {
            // the networks to choose from can be read now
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
        outState.putBoolean(STATE_MORE, form?.moreOpen ?: moreOpen)
    }

    override fun onDestroyView() {
        views?.result?.removeCallbacks(stillWaiting)
        waitingFor = null
        dialog?.setOnDismissListener(null)
        dialog?.dismiss()
        dialog = null
        codePrompt.dismiss()
        form?.let {
            moreOpen = it.moreOpen
            it.destroy()
        }
        form = null
        views = null
        super.onDestroyView()
    }

    private fun render() {
        val v = views ?: return
        editor.finished?.let { stored ->
            if (stored) requireActivity().setResult(Activity.RESULT_OK)
            requireActivity().finish()
            return
        }
        val draft = editor.draft
        form?.render()
        renderTest(v, draft)
        renderDialog()
        codePrompt.render(requireContext(), editor, editor.draft.name)
        editor.focus?.let {
            editor.focusShown()
            form?.showField(it)
        }
        editor.notice?.let {
            editor.noticeShown()
            val (message, kind) = when (it) {
                EditorNotice.NOT_SAVED -> R.string.server_editor_not_saved to MessageKind.ERROR
                EditorNotice.ENTER_PASSWORD -> R.string.server_editor_enter_password to MessageKind.INFO
            }
            AppMessages.show(requireContext(), message, kind, true)
        }
    }

    private fun renderTest(v: Views, draft: ServerDraft) {
        val testing = editor.testing
        v.test.setText(if (testing != null) R.string.cancel else R.string.server_editor_test)
        v.progress.isVisible = testing != null
        val lines = editor.results.map { (tested, result) -> line(draft, tested, requireContext().describe(result)) }.toMutableList()
        if (testing != null) lines += line(draft, testing, getString(R.string.server_editor_testing))
        if (testing != waitingFor) {
            waitingFor = testing
            v.result.removeCallbacks(stillWaiting)
            if (testing != null) v.result.postDelayed(stillWaiting, WAITING_AFTER_MS)
            v.result.showText(lines.joinToString("\n"))
        } else if (testing == null) {
            v.result.showText(lines.joinToString("\n"))
        }
        v.result.isVisible = v.result.text.isNotEmpty()
        v.signIn.isVisible = editor.offersCode
        v.allow.isVisible = testing == null && ConnectionTestResult.LocalNetworkPermission in editor.results.values
    }

    /** With two addresses each line says which one it is about. */
    private fun line(draft: ServerDraft, tested: TestedAddress, message: String): String {
        if (!draft.localDiffers) return message
        val label = if (tested == TestedAddress.LOCAL) R.string.server_editor_at_home else R.string.server_editor_address
        return getString(R.string.server_editor_test_line, getString(label), message)
    }

    private fun renderDialog() {
        val step = editor.step
        form?.renderDialog(permissions.isIdle())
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
