package nl.hnogames.domoticzapi.Utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.fail;

import com.android.volley.Request;
import com.android.volley.toolbox.JsonObjectRequest;

import org.junit.Test;

import java.io.IOException;
import java.net.MalformedURLException;

/** What is sent stays the same; what Volley can log after sending does not hold the secrets. */
public class LogSafeRequestTest {
    private final String url = "http://h/json.htm?type=command&param=switchlight&passcode=s3cret";
    private final SafeJsonRequest request = new SafeJsonRequest(Request.Method.GET, url, null, null);

    @Test
    public void theRealUrlIsThereWhileSendingAndHiddenAfterwards() throws Exception {
        assertEquals(url, request.getUrl());
        assertFalse(request.toString().contains("s3cret"));
        // twice, as for a request that is sent again
        for (int i = 0; i < 2; i++) {
            assertEquals(url, LogSafeSend.send(request, request::getUrl));
            assertFalse(request.getUrl().contains("s3cret"));
            assertEquals(url, request.getCacheKey());
        }
    }

    @Test
    public void itIsHiddenAfterAFailureToo() throws Exception {
        try {
            LogSafeSend.send(request, () -> {
                throw new IOException("boom");
            });
            fail();
        } catch (IOException expected) {
            assertFalse(request.getUrl().contains("s3cret"));
        }
    }

    @Test
    public void aMalformedUrlIsNotInTheException() throws Exception {
        try {
            LogSafeSend.send(request, () -> {
                throw new MalformedURLException("no protocol: " + url);
            });
            fail();
        } catch (MalformedURLException e) {
            assertFalse(e.toString().contains("s3cret"));
        }
    }

    @Test
    public void cacheKeysAreThoseOfVolley() {
        assertEquals(new JsonObjectRequest(Request.Method.GET, url, null, null, null).getCacheKey(), request.getCacheKey());
        SafeStringRequest post = new SafeStringRequest(Request.Method.POST, url, null, null);
        post.hideUrl(true);
        assertEquals(Request.Method.POST + "-" + url, post.getCacheKey());
    }
}
