package nl.hnogames.domoticz.ui.message

import com.android.volley.AuthFailureError
import com.android.volley.TimeoutError
import com.android.volley.VolleyError
import nl.hnogames.domoticz.speech.SwitchResponse
import nl.hnogames.domoticz.utils.ServerErrors
import nl.hnogames.domoticzapi.Interfaces.setCommandReceiver
import nl.hnogames.domoticzapi.Utils.PlainHttpRefusedException
import nl.hnogames.domoticzapi.Utils.SignInNeededException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.security.cert.CertificateException
import javax.net.ssl.SSLHandshakeException
import javax.net.ssl.SSLPeerUnverifiedException

/** Why a command did not succeed. [reason] is what Domoticz itself said, often empty. */
data class CommandFailure(val kind: Kind, val reason: String = "") {
    enum class Kind { WRONG_CODE, NO_RIGHTS, REFUSED, SIGN_IN, UNENCRYPTED, NOT_SENT, NO_ANSWER }

    /** The command may have run, so the device is read again before its card is believed. */
    val mayHaveRun: Boolean get() = kind == Kind.NO_ANSWER

    companion object {
        private const val WRONG = "WRONG CODE"

        /** The failure in a reply of the server, null when it took the command ({"status":"OK"}). */
        @JvmStatic
        fun ofReply(result: String?): CommandFailure? = when {
            result?.contains(WRONG) == true -> CommandFailure(Kind.WRONG_CODE)
            SwitchResponse.isOk(result) -> null
            else -> CommandFailure(Kind.REFUSED, SwitchResponse.reason(result))
        }

        /**
         * The failure of a command without a reply. "Not sent" is only said when that is certain: no route, an unknown
         * host, a refused connection or one which was not trusted. A timeout and everything unclear is "no answer".
         */
        @JvmStatic
        fun ofError(error: Throwable?): CommandFailure {
            val causes = generateSequence(error) { it.cause }.take(8).toList()
            val said = causes.firstNotNullOfOrNull { ServerErrors.serverMessage(it) }
            if (said != null) {
                return if (said.contains(WRONG)) CommandFailure(Kind.WRONG_CODE) else CommandFailure(Kind.REFUSED, said)
            }
            val status = (error as? VolleyError)?.networkResponse?.statusCode ?: 0
            val kind = when {
                causes.any { it is SignInNeededException } -> Kind.SIGN_IN
                causes.any {
                    it is AuthFailureError || it.message?.contains("authentication challenge") == true
                } -> Kind.NO_RIGHTS
                causes.any { it is TimeoutError || it is SocketTimeoutException || isTimedOut(it) } -> Kind.NO_ANSWER
                causes.any { it is PlainHttpRefusedException } -> Kind.UNENCRYPTED
                // a failed handshake or certificate check ends the connection before the request goes out.
                // Accepted limit: HttpURLConnection may itself resend a body-less GET on a kept-alive connection which
                // had died, so "not sent" is not absolute. That is why "Try again" is limited to absolute states and
                // reads the device first.
                causes.any {
                    it is UnknownHostException || it is ConnectException || it is NoRouteToHostException ||
                        it is SSLHandshakeException || it is SSLPeerUnverifiedException || it is CertificateException
                } -> Kind.NOT_SENT
                // 408 is a timeout, and after a 5xx (a proxy's gateway timeout too) the command may have run
                status in 400..499 && status != 408 -> Kind.REFUSED
                else -> Kind.NO_ANSWER
            }
            return CommandFailure(kind)
        }

        private fun isTimedOut(error: Throwable) =
            error is ConnectException && error.message?.contains("ETIMEDOUT") == true
    }
}

/** A command receiver which tells a command the server took apart from every kind of failure. */
abstract class CommandAnswer : setCommandReceiver {
    final override fun onReceiveResult(result: String) {
        val failure = CommandFailure.ofReply(result)
        if (failure == null) taken(result) else failed(failure)
    }

    final override fun onError(error: Exception) = failed(CommandFailure.ofError(error))

    protected abstract fun taken(result: String)

    protected abstract fun failed(failure: CommandFailure)
}
