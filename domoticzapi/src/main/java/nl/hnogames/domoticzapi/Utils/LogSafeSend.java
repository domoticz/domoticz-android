package nl.hnogames.domoticzapi.Utils;

import com.android.volley.AuthFailureError;
import com.android.volley.Request;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.MalformedURLException;
import java.net.URL;

/** Apart from [LogSafeHttpStack], so it can be tested: a unit test cannot load Volley's network stack. */
final class LogSafeSend {
    interface Send<T> {
        T send() throws IOException, AuthFailureError;
    }

    private LogSafeSend() {
    }

    /** Whether a redirect of the answer to [request] may be followed. */
    static boolean followsRedirects(Request<?> request) {
        return !(request instanceof SafeJsonRequest && ((SafeJsonRequest) request).staysAtAddress());
    }

    /** What says where [request] may go over plain http, or null when it may go as any other. */
    static PlainHttpGuard guardOf(Request<?> request) {
        return request instanceof SafeJsonRequest ? ((SafeJsonRequest) request).plainHttpGuard() : null;
    }

    /**
     * The connection for a private value over plain http: only to the address which [guard] gives now, and past any
     * proxy. Null when [url] is opened as any other.
     */
    static HttpURLConnection guarded(URL url, PlainHttpGuard guard, CheckedConnection.Opener opener)
            throws IOException {
        if (guard == null || !"http".equalsIgnoreCase(url.getProtocol())) return null;
        return CheckedConnection.open(url, guard, opener);
    }

    static <T> T send(Request<?> request, Send<T> send) throws IOException, AuthFailureError {
        LogSafeRequest safe = request instanceof LogSafeRequest ? (LogSafeRequest) request : null;
        if (safe != null) safe.hideUrl(false);
        try {
            return send.send();
        } catch (MalformedURLException e) {
            // its message can be the whole URL, and Volley logs it
            throw new MalformedURLException("Malformed URL");
        } finally {
            if (safe != null) safe.hideUrl(true);
        }
    }
}
