package nl.hnogames.domoticzapi.Utils;

import com.android.volley.AuthFailureError;
import com.android.volley.Request;
import com.android.volley.toolbox.HttpResponse;
import com.android.volley.toolbox.HurlStack;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Map;

/**
 * The network stack of every request queue of the app: Volley's own HurlStack, which also keeps the URL of a
 * [LogSafeRequest] out of the log once it has been sent, and follows no redirect for a request which may only go to
 * one address. A queue without this stack logs as before and follows every redirect.
 */
public class LogSafeHttpStack extends HurlStack {
    /** Each network thread sends one request at a time, and opens its connection itself. */
    private final ThreadLocal<Boolean> follows = new ThreadLocal<>();
    private final ThreadLocal<PlainHttpGuard> guard = new ThreadLocal<>();

    @Override
    public HttpResponse executeRequest(Request<?> request, Map<String, String> additionalHeaders)
            throws IOException, AuthFailureError {
        follows.set(LogSafeSend.followsRedirects(request));
        guard.set(LogSafeSend.guardOf(request));
        try {
            return LogSafeSend.send(request, () -> super.executeRequest(request, additionalHeaders));
        } finally {
            follows.remove();
            guard.remove();
        }
    }

    @Override
    protected HttpURLConnection createConnection(URL url) throws IOException {
        PlainHttpGuard checked = guard.get();
        // a private value over plain http: only to the address which is checked now, and past any proxy
        if (checked != null && "http".equalsIgnoreCase(url.getProtocol())) {
            return CheckedConnection.open(url, checked, (to, proxy) -> (HttpURLConnection) to.openConnection(proxy));
        }
        HttpURLConnection connection = super.createConnection(url);
        // a request which may only go to the checked address: the redirect itself is the answer
        if (Boolean.FALSE.equals(follows.get())) connection.setInstanceFollowRedirects(false);
        return connection;
    }
}
