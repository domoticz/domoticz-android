package nl.hnogames.domoticz.ui.dialog

import android.app.Dialog
import android.os.Bundle
import android.text.InputType
import androidx.appcompat.app.AppCompatDialogFragment
import androidx.core.os.bundleOf
import androidx.fragment.app.FragmentManager
import androidx.lifecycle.LifecycleOwner
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.ui.routines.StarterAddVoice
import nl.hnogames.domoticz.ui.routines.StarterAddWifi
import nl.hnogames.domoticz.utils.VariableInput
import java.util.function.Consumer
import java.util.function.Predicate

/**
 * A Material 3 text dialog that survives a rotation (see [DialogFactory.buildText] and [DialogFactory.buildPassword]). In password mode the
 * text is masked and has a show/hide toggle. With [ARG_REQUIRE_NON_BLANK] OK stays disabled for a blank text. What the user typed is
 * restored with the dialog's own view state, so a rotation brings it back as it was, never the prefill a second time.
 *
 * It reports through the fragment result with the request key given to [show] (see [listen]), as [RESULT_TEXT], only on OK or IME Done.
 * Back, a tap outside and Cancel report nothing. The text is never logged.
 */
class TextInputDialogFragment : AppCompatDialogFragment() {
    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val args = requireArguments()
        val requestKey = args.getString(ARG_REQUEST_KEY).orEmpty()
        val requireNonBlank = args.getBoolean(ARG_REQUIRE_NON_BLANK)
        val onResult = Consumer<String> {
            parentFragmentManager.setFragmentResult(requestKey, bundleOf(RESULT_TEXT to it, RESULT_TAG to tag))
        }
        val ssidRule = args.getBoolean(ARG_SSID_RULE)
        val phraseRule = args.getBoolean(ARG_PHRASE_RULE)
        val variableType = args.getString(ARG_VARIABLE_TYPE)
        val validator = when {
            variableType != null -> Predicate<CharSequence> { VariableInput.isValid(it.toString(), variableType) }
            phraseRule -> Predicate<CharSequence> { TextInput.isAcceptable(it, true) && !StarterAddVoice.tooLong(it.toString()) }
            ssidRule -> Predicate<CharSequence> { StarterAddWifi.validateTyped(it.toString()) == null }
            requireNonBlank -> Predicate<CharSequence> { TextInput.isAcceptable(it, true) }
            else -> null
        }
        // the reason is said on the field; nothing for an empty text (the button stays disabled)
        val errorFor: ((android.content.Context, CharSequence) -> String?)? = if (variableType != null) { ctx, text ->
            if (VariableInput.isValid(text.toString(), variableType)) null else ctx.getString(R.string.var_input)
        } else if (phraseRule) { ctx, text ->
            if (StarterAddVoice.tooLong(text.toString())) ctx.getString(R.string.starter_add_voice_error_long, StarterAddVoice.MAX_PHRASE_CHARS) else null
        } else if (!ssidRule) null else { ctx, text ->
            if (text.isBlank()) null else when (StarterAddWifi.validateTyped(text.toString())) {
                StarterAddWifi.TypedError.CONTROL_CHARACTER -> ctx.getString(R.string.starter_add_wifi_error_control)
                StarterAddWifi.TypedError.TOO_LONG -> ctx.getString(R.string.starter_add_wifi_error_long, StarterAddWifi.MAX_SSID_BYTES)
                StarterAddWifi.TypedError.UNUSABLE -> ctx.getString(R.string.starter_add_wifi_invalid)
                null -> null
            }
        }
        val ok = getString(R.string.ok)
        val cancel = getString(R.string.cancel)
        val built = if (args.getBoolean(ARG_PASSWORD)) {
            DialogFactory.buildPassword(
                requireContext(), args.getString(ARG_TITLE), args.getString(ARG_MESSAGE), args.getString(ARG_HINT),
                ok, cancel, onResult, validator,
            )
        } else {
            DialogFactory.buildText(
                requireContext(), args.getString(ARG_TITLE), args.getString(ARG_MESSAGE), args.getString(ARG_HINT), args.getString(ARG_PREFILL),
                ok, cancel, onResult, validator, InputType.TYPE_CLASS_TEXT, errorFor = errorFor,
            )
        }
        return built.forFragment()
    }

    companion object {
        const val RESULT_TEXT = "text"
        const val RESULT_TAG = "tag"
        private const val ARG_REQUEST_KEY = "request_key"
        private const val ARG_TITLE = "title"
        private const val ARG_MESSAGE = "message"
        private const val ARG_HINT = "hint"
        private const val ARG_PREFILL = "prefill"
        private const val ARG_PASSWORD = "password"
        private const val ARG_REQUIRE_NON_BLANK = "require_non_blank"
        private const val ARG_SSID_RULE = "ssid_rule"
        private const val ARG_PHRASE_RULE = "phrase_rule"
        private const val ARG_VARIABLE_TYPE = "variable_type"

        /**
         * Shows the dialog in [fm] under [tag]; its result goes to the listener of [requestKey]. [password] masks the text (no [prefill] is
         * used then and none is stored in the arguments). [ssidRule] makes OK act only on a usable typed Wi-Fi name (see [StarterAddWifi.validateTyped]) and shows the reason on the field. [phraseRule] needs a non-blank voice phrase of at most [StarterAddVoice.MAX_PHRASE_CHARS] characters and says so on the field. [variableType] makes OK act only on a value which a user variable of that type takes (see [VariableInput]). Typed password text lives in the view saved state and in the fragment result until it is consumed. Returns false when it could not be shown now (the state is saved); true when it is shown or one with this tag is open.
         */
        @JvmStatic
        @JvmOverloads
        fun show(
            fm: FragmentManager, tag: String, requestKey: String, title: String?, message: String?, hint: String?, prefill: String?,
            password: Boolean = false, requireNonBlank: Boolean = false, ssidRule: Boolean = false,
            phraseRule: Boolean = false, variableType: String? = null,
        ): Boolean {
            if (fm.findFragmentByTag(tag) != null) return true
            if (fm.isStateSaved) return false
            TextInputDialogFragment().apply {
                arguments = bundleOf(
                    ARG_REQUEST_KEY to requestKey, ARG_TITLE to title, ARG_MESSAGE to message, ARG_HINT to hint,
                    ARG_PASSWORD to password, ARG_REQUIRE_NON_BLANK to requireNonBlank, ARG_SSID_RULE to ssidRule, ARG_PHRASE_RULE to phraseRule,
                    ARG_VARIABLE_TYPE to variableType,
                ).apply { if (!password) putString(ARG_PREFILL, prefill) }
            }.show(fm, tag)
            return true
        }

        /** Like [listen], with the tag given to [show]. */
        @JvmStatic
        fun listenTagged(fm: FragmentManager, owner: LifecycleOwner, requestKey: String, onResult: (String, String) -> Unit) {
            fm.setFragmentResultListener(requestKey, owner) { _, b ->
                onResult(b.getString(RESULT_TAG).orEmpty(), b.getString(RESULT_TEXT).orEmpty())
            }
        }

        /** [onResult] (text) for every result under [requestKey]; also one given while [owner] was away, after a rotation. */
        @JvmStatic
        fun listen(fm: FragmentManager, owner: LifecycleOwner, requestKey: String, onResult: (String) -> Unit) {
            fm.setFragmentResultListener(requestKey, owner) { _, b -> onResult(b.getString(RESULT_TEXT).orEmpty()) }
        }
    }
}
