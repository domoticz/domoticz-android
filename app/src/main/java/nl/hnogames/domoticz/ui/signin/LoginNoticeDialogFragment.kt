package nl.hnogames.domoticz.ui.signin

import android.app.Dialog
import android.os.Bundle
import androidx.fragment.app.DialogFragment
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import nl.hnogames.domoticz.R

/** Says that a saved password cannot be read and leads to the server editor. */
class LoginNoticeDialogFragment : DialogFragment() {
    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val name = requireArguments().getString(SERVER).orEmpty()
        return MaterialAlertDialogBuilder(requireContext())
            .setTitle(nl.hnogames.domoticzapi.R.string.sign_in_needed)
            .setMessage(getString(R.string.sign_in_password_unreadable, name))
            .setPositiveButton(R.string.sign_in_enter_password) { _, _ -> SignIn.enterPassword(requireContext(), name) }
            .setNegativeButton(android.R.string.cancel, null)
            .create()
    }

    companion object {
        const val TAG = "login_unreadable"
        private const val SERVER = "server"

        fun of(name: String) =
            LoginNoticeDialogFragment().apply { arguments = Bundle().apply { putString(SERVER, name) } }
    }
}
