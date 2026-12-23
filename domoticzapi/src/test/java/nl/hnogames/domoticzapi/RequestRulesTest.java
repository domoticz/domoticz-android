package nl.hnogames.domoticzapi;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.android.volley.AuthFailureError;
import com.android.volley.NoConnectionError;
import com.android.volley.ServerError;
import com.android.volley.TimeoutError;

import org.json.JSONObject;
import org.junit.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import nl.hnogames.domoticzapi.Interfaces.VolleyErrorListener;
import nl.hnogames.domoticzapi.Utils.RequestRules;

public class RequestRulesTest {
    @Test
    public void aSetCommandIsOnlySentAgainAfterAnAuthenticationFailure() {
        assertTrue(RequestRules.mayResend(true, new AuthFailureError()));
        assertTrue(RequestRules.mayResend(true, new NoConnectionError(new IOException("No authentication challenges found"))));
        assertFalse(RequestRules.mayResend(true, new TimeoutError()));
        assertFalse(RequestRules.mayResend(true, new NoConnectionError(new IOException("Connection reset"))));
        assertFalse(RequestRules.mayResend(true, new NoConnectionError()));
        assertFalse(RequestRules.mayResend(true, new ServerError()));
        assertFalse(RequestRules.mayResend(true, new Exception((String) null)));
    }

    @Test
    public void aReadIsSentAgainAfterAnyError() {
        assertTrue(RequestRules.mayResend(false, new TimeoutError()));
        assertTrue(RequestRules.mayResend(false, new ServerError()));
    }

    private final List<String> delivered = new ArrayList<>();

    private final VolleyErrorListener listener = new VolleyErrorListener() {
        @Override
        public void onDone(JSONObject response) {
            delivered.add(response == null ? "null" : "reply");
        }

        @Override
        public void onError(Exception error) {
            delivered.add("error");
        }
    };

    private void assertDelivered(String... expected) {
        assertArrayEquals(expected, delivered.toArray(new String[0]));
        delivered.clear();
    }

    @Test
    public void aLoginReplyIsDeliveredExactlyOnce() {
        assertNull(RequestRules.deliverReply("{\"status\":\"OK\",\"rights\":2}", listener));
        assertDelivered("reply");
        assertNotNull(RequestRules.deliverReply("{\"status\":\"ERROR\",\"message\":\"no\"}", listener));
        assertDelivered("error");
        assertNull(RequestRules.deliverReply("{}", listener));
        assertDelivered("null");
        assertNull(RequestRules.deliverReply("<html></html>", listener));
        assertDelivered("null");
    }
}
