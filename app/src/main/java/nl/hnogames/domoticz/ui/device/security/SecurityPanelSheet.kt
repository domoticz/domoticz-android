package nl.hnogames.domoticz.ui.device.security

import nl.hnogames.domoticz.ui.message.AppMessage
import nl.hnogames.domoticz.ui.message.AppMessages
import nl.hnogames.domoticz.ui.message.MessageKind
import android.app.Dialog
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.TextView
import androidx.core.widget.doAfterTextChanged
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import com.google.android.material.button.MaterialButton
import com.google.android.material.color.MaterialColors
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.ui.device.detail.SheetShow
import nl.hnogames.domoticz.ui.sheet.AppBottomSheet
import nl.hnogames.domoticzapi.DomoticzValues

/**
 * Bottom sheet of a security panel: the PIN and Arm home, Arm away and Disarm. Only the idx is kept in the arguments;
 * the device (for its name) is asked again from the page ([SecurityPanelHost]). On success the sheet posts [RESULT_KEY]
 * to the page ([listen]) and closes; closing any other way ends a running countdown (when the fragment is cleared, not on a rotation) and sends nothing.
 */
class SecurityPanelSheet : AppBottomSheet() {
    private lateinit var model: SecurityPanelViewModel

    override fun getTheme(): Int = R.style.AppTheme_BottomSheetDialog

    private fun host(): SecurityPanelHost? = parentFragment as? SecurityPanelHost

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val dialog = super.onCreateDialog(savedInstanceState)
        // the PIN field and the buttons stay above the keyboard
        dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        return dialog
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View =
        inflater.inflate(R.layout.sheet_security_panel, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        model = ViewModelProvider(this)[SecurityPanelViewModel::class.java]
        val name = host()?.securityPanelDevice(requireArguments().getInt(ARG_IDX))?.name
        if (name != null) model.title = name
        val title = model.title
        if (title == null) {
            dismissAllowingStateLoss()
            return
        }
        view.findViewById<TextView>(R.id.security_title).text = title
        // the page refreshes also when the sheet is dismissed before the send is done; a dismiss ends only the countdown
        // (the ViewModel is cleared with the fragment, a rotation keeps it and its countdown)
        val resultManager = parentFragmentManager
        model.onSent = Runnable { resultManager.setFragmentResult(RESULT_KEY, Bundle()) }

        val pin = view.findViewById<TextInputEditText>(R.id.securitypin)
        val pinLayout = view.findViewById<TextInputLayout>(R.id.input_securitypin)
        val buttons = listOf(R.id.armhome, R.id.armaway, R.id.disarm).map { view.findViewById<MaterialButton>(it) }
        val countdown = view.findViewById<TextView>(R.id.countdown)
        countdown.setTextColor(MaterialColors.getColor(countdown, androidx.appcompat.R.attr.colorError))

        fun press(status: Int) {
            dialog?.window?.let { WindowInsetsControllerCompat(it, view).hide(WindowInsetsCompat.Type.ime()) }
            // gone first, so that the same code refused again is told again
            model.wrongPin = false
            pinLayout.error = null
            model.submit(status, pin.text?.toString().orEmpty())
        }
        buttons[0].setOnClickListener { press(DomoticzValues.Security.Status.ARMHOME) }
        buttons[1].setOnClickListener { press(DomoticzValues.Security.Status.ARMAWAY) }
        buttons[2].setOnClickListener { press(DomoticzValues.Security.Status.DISARM) }

        fun fields() {
            val on = model.settings.value != null && model.busy.value != true
            buttons.forEach { it.isEnabled = on }
            pin.isEnabled = on
        }
        model.settings.observe(viewLifecycleOwner) { fields() }
        model.busy.observe(viewLifecycleOwner) { fields() }
        model.countdown.observe(viewLifecycleOwner) { countdown.text = it }
        model.outcome.observe(viewLifecycleOwner) { outcome ->
            if (outcome == null) return@observe
            model.consumeOutcome()
            when (outcome) {
                SecurityOutcome.WRONG_PIN -> {
                    model.wrongPin = true
                    pinLayout.error = getString(R.string.security_wrong_code)
                }
                SecurityOutcome.FAILED -> toast(R.string.security_generic_error)
                SecurityOutcome.DONE -> {
                    dismissAllowingStateLoss()
                }
                SecurityOutcome.LOAD_FAILED -> {
                    val anchor = parentFragment?.view ?: requireActivity().findViewById(android.R.id.content)
                    val failed = AppMessage(getString(R.string.security_load_error), MessageKind.ERROR)
                    val context = requireContext()
                    dismissAllowingStateLoss()
                    AppMessages.show(context, failed, anchor)
                }
            }
        }
        model.load()
    }

    override fun onViewStateRestored(savedInstanceState: Bundle?) {
        super.onViewStateRestored(savedInstanceState)
        // only now: restoring the typed code is no change of it
        val layout = view?.findViewById<TextInputLayout>(R.id.input_securitypin) ?: return
        if (model.wrongPin) layout.error = getString(R.string.security_wrong_code)
        layout.editText?.doAfterTextChanged {
            model.wrongPin = false
            layout.error = null
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        // the page view can go while the page fragment lives on; a sheet without its page must not stay (a rotation keeps it)
        if (activity?.isChangingConfigurations != true) dismissAllowingStateLoss()
    }

    private fun toast(res: Int) {
        AppMessages.show(requireContext(), res, MessageKind.ERROR)
    }

    companion object {
        const val TAG = "SecurityPanelSheet"
        const val RESULT_KEY = "security_panel_result"
        private const val ARG_IDX = "idx"

        fun newInstance(idx: Int): SecurityPanelSheet = SecurityPanelSheet().apply {
            arguments = Bundle().apply { putInt(ARG_IDX, idx) }
        }

        /** Opens the sheet of device [idx] on [page], which must be a [SecurityPanelHost]. Does nothing while one is open. */
        @JvmStatic
        fun show(page: Fragment, idx: Int) {
            if (page !is SecurityPanelHost || !page.isAdded) return
            val fm = page.childFragmentManager
            if (fm.isStateSaved || fm.isDestroyed) return
            SheetShow.show(fm, newInstance(idx), TAG)
        }

        /** Calls [onDone] on [page] when a sheet of it has sent its command; register in the page's onAttach. */
        @JvmStatic
        fun listen(page: Fragment, onDone: Runnable) {
            page.childFragmentManager.setFragmentResultListener(RESULT_KEY, page) { _, _ -> onDone.run() }
        }
    }
}
