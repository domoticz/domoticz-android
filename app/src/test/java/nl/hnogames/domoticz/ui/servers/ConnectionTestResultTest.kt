package nl.hnogames.domoticz.ui.servers

import com.android.volley.AuthFailureError
import com.android.volley.NetworkResponse
import com.android.volley.NoConnectionError
import com.android.volley.ParseError
import com.android.volley.ServerError
import com.android.volley.TimeoutError
import nl.hnogames.domoticz.ui.servers.ConnectionTestResult.CannotReach
import nl.hnogames.domoticz.ui.servers.ConnectionTestResult.CertificateRefused
import nl.hnogames.domoticz.ui.servers.ConnectionTestResult.Failed
import nl.hnogames.domoticz.ui.servers.ConnectionTestResult.NoRights
import nl.hnogames.domoticz.ui.servers.ConnectionTestResult.NotDomoticz
import nl.hnogames.domoticz.ui.servers.ConnectionTestResult.WrongCredentials
import org.json.JSONException
import org.junit.Assert.assertEquals
import org.junit.Test
import java.security.cert.CertificateException
import javax.net.ssl.SSLHandshakeException
import javax.net.ssl.SSLPeerUnverifiedException
import javax.net.ssl.SSLProtocolException

class ConnectionTestResultTest {
    private fun of(error: Exception?, domoticz: Boolean = false) = ConnectionTestResult.ofError(error, domoticz)

    private fun response(status: Int) = NetworkResponse(status, ByteArray(0), false, 0, emptyList())

    @Test fun nothingThere() {
        assertEquals(CannotReach, of(TimeoutError()))
        assertEquals(CannotReach, of(NoConnectionError(java.net.UnknownHostException())))
    }

    @Test fun certificates() {
        val refused = SSLHandshakeException("x").apply { initCause(CertificateException()) }
        assertEquals(CertificateRefused, of(NoConnectionError(refused)))
        assertEquals(CertificateRefused, of(NoConnectionError(SSLPeerUnverifiedException("x"))))
        // https on a plain port is not about a certificate
        val plain = SSLHandshakeException("x").apply { initCause(SSLProtocolException("x")) }
        assertEquals(CannotReach, of(NoConnectionError(plain)))
    }

    @Test fun refusals() {
        assertEquals(WrongCredentials, of(AuthFailureError(response(401))))
        assertEquals(NoRights, of(AuthFailureError(response(403)), domoticz = true))
        assertEquals(WrongCredentials, of(NoConnectionError(java.io.IOException("No authentication challenge found"))))
    }

    @Test fun otherPagesAndFailures() {
        assertEquals(NotDomoticz, of(ParseError(JSONException("x"))))
        assertEquals(NotDomoticz, of(ServerError(response(404))))
        assertEquals(Failed, of(ParseError(JSONException("x")), domoticz = true))
        assertEquals(Failed, of(ServerError(response(500))))
        assertEquals(Failed, of(Exception("Domoticz returned ERR")))
        assertEquals(Failed, of(null))
    }
}
