package nl.hnogames.domoticz.ui.signin

import android.app.Application
import android.app.Dialog
import android.content.DialogInterface
import android.os.Bundle
import androidx.fragment.app.DialogFragment
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModelProvider
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.app.AppController
import nl.hnogames.domoticz.helpers.StaticHelper
import nl.hnogames.domoticz.ui.servers.CodeDialog
import nl.hnogames.domoticz.widgets.WidgetUpdateHelper
import nl.hnogames.domoticzapi.Domoticz
import nl.hnogames.domoticzapi.Utils.ServerUtil
import nl.hnogames.domoticzapi.Utils.SessionUtil
import nl.hnogames.domoticzapi.Utils.TwoFactor

/** Signs in to one server with a code; keeps the request over a rotation. */
class SignInViewModel(app: Application) : AndroidViewModel(app) {
    val busy = MutableLiveData(false)
    val result = MutableLiveData<TwoFactor.CodeResult?>()

    fun submit(name: String, code: String) {
        if (busy.value == true) return
        val app = getApplication<Application>()
        val servers = ServerUtil(app)
        val server = (servers.serverList.orEmpty() + listOfNotNull(servers.activeServer))
            .firstOrNull { it.serverName == name } ?: return
        busy.value = true
        result.value = null
        // pinned to this server, with the session which widgets and routines use
        val domoticz = Domoticz(
            app, AppController.getInstance().requestQueue, ServerUtil.copyOf(server), SessionUtil.serverScope(name)
        )
        domoticz.signIn(code) { answer ->
            if (answer == TwoFactor.CodeResult.SIGNED_IN) {
                if (StaticHelper.getServerUtil(app).activeServer?.serverName == name) {
                    SessionUtil(app).putSessionCookie(domoticz.sessionUtil.sessionCookie)
                }
                SignIn.signedIn(app, name)
                WidgetUpdateHelper.requestImmediateReload(app)
            }
            busy.value = false
            result.value = answer
        }
    }
}

/** The one sign-in prompt of the main screen. What failed before is not sent again after it. */
class SignInDialogFragment : DialogFragment() {
    private val server: String get() = requireArguments().getString(SERVER).orEmpty()
    private var code: CodeDialog? = null

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val name = server
        val model = ViewModelProvider(this)[SignInViewModel::class.java]
        val dialog = CodeDialog(requireContext(), name, { model.submit(name, it) }, { SignIn.cancelled(name) })
        code = dialog
        model.busy.observe(this) { dialog.setBusy(it == true) }
        model.result.observe(this) { answer ->
            when (answer) {
                TwoFactor.CodeResult.SIGNED_IN -> {
                    parentFragmentManager.setFragmentResult(RESULT, Bundle())
                    dismissAllowingStateLoss()
                }
                TwoFactor.CodeResult.WRONG -> dialog.showError(getString(R.string.sign_in_code_wrong))
                TwoFactor.CodeResult.UNREACHABLE -> dialog.showError(getString(R.string.sign_in_code_unreachable))
                null -> dialog.showError(null)
            }
        }
        return dialog.dialog
    }

    override fun onStart() {
        super.onStart()
        code?.setBusy(ViewModelProvider(this)[SignInViewModel::class.java].busy.value == true)
    }

    override fun onCancel(dialog: DialogInterface) {
        super.onCancel(dialog)
        SignIn.cancelled(server)
    }

    companion object {
        const val TAG = "sign_in_code"
        const val RESULT = "sign_in_done"
        private const val SERVER = "server"

        fun of(name: String) = SignInDialogFragment().apply { arguments = Bundle().apply { putString(SERVER, name) } }
    }
}
