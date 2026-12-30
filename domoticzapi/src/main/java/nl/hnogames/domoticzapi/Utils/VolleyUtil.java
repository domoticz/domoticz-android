
package nl.hnogames.domoticzapi.Utils;

import android.content.Context;
import android.util.Log;

import com.android.volley.AuthFailureError;
import com.android.volley.NetworkError;
import com.android.volley.NetworkResponse;
import com.android.volley.NoConnectionError;
import com.android.volley.ParseError;
import com.android.volley.ServerError;
import com.android.volley.TimeoutError;
import com.android.volley.VolleyError;

import org.json.JSONException;

import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.security.cert.CertificateException;

import javax.net.ssl.SSLPeerUnverifiedException;

import nl.hnogames.domoticzapi.R;

public class VolleyUtil {

    @SuppressWarnings("unused")
    public static final String VOLLEY_ERROR_HANDSHAKE_FAILED = "Handshake failed";
    @SuppressWarnings("unused")
    public static final String VOLLEY_ERROR_TIMEOUT_ERROR = "com.android.volley.TimeoutError";
    private static final String TAG = VolleyUtil.class.getSimpleName();
    private Context mContext;

    public VolleyUtil(Context mContext) {
        this.mContext = mContext;
    }

    /** The text of a string resource, formatted when there are [args]. */
    interface Strings {
        String get(int id, Object... args);
    }

    /** A text for the user. */
    public String getErrorMessage(Exception error) {
        Log.e(TAG, "Request failed: " + (error == null ? "unknown" : error.getClass().getSimpleName()));
        return describe(error, (id, args) -> args.length == 0 ? mContext.getString(id) : mContext.getString(id, args));
    }

    /**
     * Never the text of an exception, which can hold the address of the server. Only what Domoticz itself answered is
     * passed on.
     */
    static String describe(Exception error, Strings strings) {
        if (error instanceof SignInNeededException) return strings.get(R.string.sign_in_needed);
        if (RequestRules.isAuthFailure(error)) {
            return strings.get(R.string.error_authentication) + "\r\n\r\n"
                    + strings.get(R.string.error_authentication_basicauth);
        }
        int cause = causeOf(error);
        if (error instanceof TimeoutError || error instanceof NoConnectionError) {
            String text = strings.get(R.string.error_timeout);
            return cause == 0 ? text : text + "\n" + strings.get(cause);
        }
        if (error instanceof ServerError) return strings.get(R.string.error_server);
        if (error instanceof NetworkError) {
            NetworkResponse response = ((NetworkError) error).networkResponse;
            if (response != null) return strings.get(R.string.error_network, response.statusCode);
        }
        if (error instanceof ParseError || error instanceof JSONException) return strings.get(R.string.error_parse);
        String reply = error == null ? null : error.getMessage();
        if (reply != null && !(error instanceof VolleyError)
                && (reply.startsWith("Domoticz returned ERR") || reply.startsWith("Failed: "))) {
            return reply;
        }
        return strings.get(cause == 0 ? R.string.error_unknown : cause);
    }

    /** The string for a known reason somewhere in the causes, else 0. */
    private static int causeOf(Throwable error) {
        for (Throwable t = error; t != null; t = t.getCause()) {
            // other TLS failures, such as a broken connection, say nothing about the certificate
            if (t instanceof SSLPeerUnverifiedException || t instanceof CertificateException)
                return R.string.error_certificate;
            if (t instanceof PlainHttpRefusedException) return R.string.error_plain_http;
            if (t instanceof UnknownHostException) return R.string.error_unknown_host;
            if (t instanceof ConnectException) return R.string.error_connect;
            if (t instanceof SocketTimeoutException || t instanceof TimeoutError) return R.string.error_no_answer;
        }
        return 0;
    }
}
