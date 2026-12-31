package nl.hnogames.domoticzapi.Utils;

import com.android.volley.AuthFailureError;
import com.android.volley.NetworkResponse;
import com.android.volley.NoConnectionError;
import com.android.volley.ParseError;
import com.android.volley.ServerError;
import com.android.volley.TimeoutError;
import com.android.volley.VolleyError;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

public class ConnectionReportTest {

    private static NetworkResponse reply(int status) {
        return new NetworkResponse(status, new byte[0], false, 1, java.util.Collections.emptyList());
    }

    @Test
    public void anyReplyIsAnAnswer() {
        assertEquals(true, RequestRules.wasAnswered(new AuthFailureError(reply(401))));
        assertEquals(true, RequestRules.wasAnswered(new ServerError(reply(500))));
        assertEquals(true, RequestRules.wasAnswered(new ParseError(new Exception())));
    }

    @Test
    public void nothingCameBack() {
        assertEquals(false, RequestRules.wasAnswered(new TimeoutError()));
        assertEquals(false, RequestRules.wasAnswered(new NoConnectionError()));
    }

    @Test
    public void aProxyWhichGetsNoAnswerIsNotOne() {
        for (int status : new int[]{502, 503, 504})
            assertEquals(false, RequestRules.wasAnswered(new ServerError(reply(status))));
        assertEquals(true, RequestRules.wasAnswered(new AuthFailureError(reply(403))));
        assertEquals(true, RequestRules.wasAnswered(new ServerError(reply(501))));
    }

    @Test
    public void anUntrustedCertificateIsNeither() {
        NoConnectionError error = new NoConnectionError(new java.security.cert.CertificateException());
        assertEquals(true, RequestRules.isCertificateError(error));
        assertNull(RequestRules.wasAnswered(error));
    }

    @Test
    public void otherErrorsSayNothing() {
        assertNull(RequestRules.wasAnswered(new VolleyError()));
        assertNull(RequestRules.wasAnswered(new Exception()));
    }
}
