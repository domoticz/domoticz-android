package nl.hnogames.domoticzapi.Utils;

import com.android.volley.AuthFailureError;
import com.android.volley.NetworkError;
import com.android.volley.ParseError;
import com.android.volley.TimeoutError;
import com.android.volley.NetworkResponse;
import com.android.volley.VolleyError;

import org.json.JSONException;
import org.json.JSONObject;

import java.security.cert.CertificateException;

import javax.net.ssl.SSLPeerUnverifiedException;

import nl.hnogames.domoticzapi.DomoticzValues;
import nl.hnogames.domoticzapi.Interfaces.VolleyErrorListener;

/** Pure rules of sending a request again and of delivering its reply. */
public final class RequestRules {
    private RequestRules() {
    }

    /**
     * Whether a failed request may be sent again (with basic auth, or after a login). A read always may. A set command only
     * when the server refused to authenticate it: after any other error it may have run, and a push button or a scene
     * would then act twice.
     */
    public static boolean mayResend(boolean setCommand, Throwable error) {
        return !setCommand || isAuthFailure(error);
    }

    /** Whether the server answered with a redirect which was not followed. */
    public static boolean isRedirect(Throwable error) {
        if (!(error instanceof VolleyError)) return false;
        NetworkResponse response = ((VolleyError) error).networkResponse;
        return response != null && response.statusCode >= 300 && response.statusCode < 400;
    }

    /**
     * A failed request for the log: the kinds of error and the response code. Not the messages, a parse error quotes the
     * reply.
     */
    static String describeForLog(VolleyError error) {
        StringBuilder text = new StringBuilder(error.getClass().getSimpleName());
        if (error.getCause() != null) text.append(" (").append(error.getCause().getClass().getSimpleName()).append(')');
        if (error.networkResponse != null) text.append(' ').append(error.networkResponse.statusCode);
        return text.toString();
    }

    /**
     * Volley turns a 401 or 403 into an [AuthFailureError]. Some HttpURLConnection versions instead throw an IOException
     * for a 401 without a WWW-Authenticate header, which Volley wraps.
     */
    static boolean isAuthFailure(Throwable error) {
        for (Throwable t = error; t != null; t = t.getCause()) {
            if (t instanceof AuthFailureError) return true;
            if (t.getMessage() != null && t.getMessage().contains("authentication challenge")) return true;
        }
        return false;
    }

    /** Whether the certificate of the server was not trusted somewhere in the causes. */
    public static boolean isCertificateError(Throwable error) {
        for (Throwable t = error; t != null; t = t.getCause()) {
            if (t instanceof SSLPeerUnverifiedException || t instanceof CertificateException) return true;
        }
        return false;
    }

    /**
     * Whether a failed request says that the server answered: TRUE with any reply, also a refusal or an error (also the
     * 401 which Volley reports as no connection, see {@link #isAuthFailure}), FALSE
     * when nothing came back or a proxy said that nothing did (502, 503, 504), null when it says neither, as when the
     * certificate was not trusted.
     */
    public static Boolean wasAnswered(Throwable error) {
        if (!(error instanceof VolleyError) || isCertificateError(error)) return null;
        NetworkResponse reply = ((VolleyError) error).networkResponse;
        if (reply != null) return reply.statusCode < 502 || reply.statusCode > 504;
        if (error instanceof ParseError || isAuthFailure(error)) return true;
        if (error instanceof TimeoutError || error instanceof NetworkError) return false;
        return null;
    }

    /** A 401: the server does not know the session. A 403 is a right which the user lacks, so the session stays. */
    public static boolean isSessionRefused(Throwable error) {
        if (error instanceof VolleyError) {
            VolleyError volley = (VolleyError) error;
            if (volley.networkResponse != null && volley.networkResponse.statusCode == 403) return false;
        }
        return isAuthFailure(error);
    }

    /**
     * Delivers a POST reply to the listener exactly once: the reply when it has a status, an error for status ERROR, else
     * null. Returns that error, so the caller can log it.
     */
    public static Exception deliverReply(String body, VolleyErrorListener listener) {
        JSONObject response;
        String status;
        try {
            response = new JSONObject(body);
            status = response.getString(DomoticzValues.Json.Field.STATUS);
        } catch (JSONException ignored) {
            if (listener != null)
                listener.onDone(null);
            return null;
        }
        if (status.equals(DomoticzValues.Json.Field.ERROR)) {
            Exception error = new Exception("Failed: " + response.optString(DomoticzValues.Json.Field.MESSAGE, ""));
            if (listener != null)
                listener.onError(error);
            return error;
        }
        if (listener != null)
            listener.onDone(response);
        return null;
    }
}
