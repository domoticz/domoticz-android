package nl.hnogames.domoticzapi.Utils;

import com.android.volley.AuthFailureError;
import com.android.volley.NoConnectionError;
import com.android.volley.TimeoutError;
import com.android.volley.VolleyError;

import org.json.JSONException;
import org.junit.Test;

import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.security.cert.CertificateException;

import javax.net.ssl.SSLException;
import javax.net.ssl.SSLHandshakeException;
import javax.net.ssl.SSLPeerUnverifiedException;

import nl.hnogames.domoticzapi.R;

import static org.junit.Assert.assertEquals;

public class VolleyUtilTest {
    private static String describe(Exception error) {
        return VolleyUtil.describe(error, (id, args) -> "#" + id);
    }

    private static String text(int id) {
        return "#" + id;
    }

    private static String noConnection(Throwable cause) {
        return describe(new NoConnectionError(cause));
    }

    private static String withCause(int cause) {
        return text(R.string.error_timeout) + "\n" + text(cause);
    }

    @Test
    public void theTextOfAnExceptionIsNeverShown() {
        String secret = "http://user:pass@192.168.1.2/json.htm";
        assertEquals(text(R.string.error_unknown), describe(new Exception(secret)));
        assertEquals(text(R.string.error_unknown), describe(new VolleyError(secret)));
        assertEquals(text(R.string.error_timeout), noConnection(new Exception(secret)));
        assertEquals(text(R.string.error_parse), describe(new JSONException(secret)));
        assertEquals(text(R.string.error_unknown), describe(null));
    }

    @Test
    public void knownCausesStayApart() {
        SSLHandshakeException handshake = new SSLHandshakeException("x");
        handshake.initCause(new CertificateException("x"));
        assertEquals(withCause(R.string.error_certificate), noConnection(handshake));
        assertEquals(withCause(R.string.error_unknown_host), noConnection(new UnknownHostException("host")));
        assertEquals(withCause(R.string.error_connect), noConnection(new ConnectException("to 10.0.0.1")));
        assertEquals(withCause(R.string.error_no_answer), describe(new TimeoutError()));
        assertEquals(text(R.string.error_plain_http), describe(new PlainHttpRefusedException()));
        String wrongPassword = text(R.string.error_authentication) + "\r\n\r\n"
                + text(R.string.error_authentication_basicauth);
        assertEquals(wrongPassword, describe(new AuthFailureError()));
    }

    @Test
    public void onlyACertificateOrPeerFailurePointsAtTheCertificate() {
        assertEquals(withCause(R.string.error_certificate), noConnection(new SSLPeerUnverifiedException("x")));
        assertEquals(text(R.string.error_timeout), noConnection(new SSLHandshakeException("closed")));
        SSLException reset = new SSLException("reset");
        reset.initCause(new SocketTimeoutException());
        assertEquals(withCause(R.string.error_no_answer), noConnection(reset));
    }

    @Test
    public void whatDomoticzAnsweredIsPassedOn() {
        assertEquals("Domoticz returned ERR: no rights", describe(new Exception("Domoticz returned ERR: no rights")));
        assertEquals("Failed: wrong", describe(new Exception("Failed: wrong")));
    }
}
