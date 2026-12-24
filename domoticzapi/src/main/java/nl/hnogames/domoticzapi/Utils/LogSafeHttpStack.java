package nl.hnogames.domoticzapi.Utils;

import com.android.volley.AuthFailureError;
import com.android.volley.Request;
import com.android.volley.toolbox.HttpResponse;
import com.android.volley.toolbox.HurlStack;

import java.io.IOException;
import java.util.Map;

/**
 * The network stack of every request queue of the app: Volley's own HurlStack, which also keeps the URL of a
 * [LogSafeRequest] out of the log once it has been sent. A queue without this stack sends the same, but logs as before.
 */
public class LogSafeHttpStack extends HurlStack {
    @Override
    public HttpResponse executeRequest(Request<?> request, Map<String, String> additionalHeaders)
            throws IOException, AuthFailureError {
        return LogSafeSend.send(request, () -> super.executeRequest(request, additionalHeaders));
    }
}
