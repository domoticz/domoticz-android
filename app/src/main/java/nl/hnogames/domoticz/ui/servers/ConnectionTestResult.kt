package nl.hnogames.domoticz.ui.servers

import com.android.volley.AuthFailureError
import com.android.volley.NetworkError
import com.android.volley.ParseError
import com.android.volley.TimeoutError
import com.android.volley.VolleyError
import org.json.JSONException
import java.security.cert.CertPathValidatorException
import java.security.cert.CertificateException
import javax.net.ssl.SSLException
import javax.net.ssl.SSLProtocolException

/** How a connection test ended. It carries no error text, so nothing of the address or login can leak with it. */
sealed class ConnectionTestResult {
    /** [version] is null when the server did not tell it. */
    data class Ok(val version: String?, val devices: Int, val codeOffered: Boolean = false) : ConnectionTestResult()
    object CannotReach : ConnectionTestResult()
    object CertificateRefused : ConnectionTestResult()
    object WrongCredentials : ConnectionTestResult()
    object NotDomoticz : ConnectionTestResult()
    object NoRights : ConnectionTestResult()
    object LocalNetworkPermission : ConnectionTestResult()

    /** The server asks for a two-factor code; [wrong] when the one which was given did not do. */
    data class CodeNeeded(val wrong: Boolean) : ConnectionTestResult()

    /** It answered, but the request failed. */
    object Failed : ConnectionTestResult()

    companion object {
        /** What a failed read means. [domoticz] is true once the server told its version. */
        fun ofError(error: Exception?, domoticz: Boolean): ConnectionTestResult {
            val causes = generateSequence<Throwable>(error) { it.cause }.take(10).toList()
            val status = (error as? VolleyError)?.networkResponse?.statusCode
            return when {
                causes.any { it is CertificateException || it is CertPathValidatorException } -> CertificateRefused
                // a handshake with something that does not speak TLS on this port
                causes.any { it is SSLProtocolException } -> CannotReach
                causes.any { it is SSLException } -> CertificateRefused
                status == 403 -> NoRights
                status == 401 || causes.any { it is AuthFailureError || it.message?.contains("authentication challenge") == true } ->
                    WrongCredentials
                status == 404 -> NotDomoticz
                error is TimeoutError -> CannotReach
                // NoConnectionError is one of these
                error is NetworkError -> CannotReach
                error is ParseError || error is JSONException -> if (domoticz) Failed else NotDomoticz
                else -> Failed
            }
        }
    }
}
