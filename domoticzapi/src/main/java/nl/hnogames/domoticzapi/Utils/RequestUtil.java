
package nl.hnogames.domoticzapi.Utils;

import android.util.Base64;
import android.util.Log;

import androidx.annotation.Nullable;

import com.android.volley.AuthFailureError;
import com.android.volley.DefaultRetryPolicy;
import com.android.volley.NetworkResponse;
import com.android.volley.Request;
import com.android.volley.RequestQueue;
import com.android.volley.Response;
import com.android.volley.RetryPolicy;
import com.android.volley.VolleyError;
import com.android.volley.VolleyLog;

import org.json.JSONObject;

import java.util.Map;

import nl.hnogames.domoticzapi.Interfaces.VolleyErrorListener;

public class RequestUtil {
    private static final String TAG = RequestUtil.class.getSimpleName();

    static {
        // Volley's verbose logging writes cache keys, which are URLs. Set before the first request is made.
        VolleyLog.DEBUG = false;
    }

    /**
     * What one request was sent with and how it first failed, over its retry with basic authentication.
     */
    public static final class Attempt {
        private String cookie;
        private Exception firstError;

        /** The session cookie of the first try, empty when there was none. */
        public String cookie() {
            return cookie == null ? "" : cookie;
        }

        /** Whether the server did not know who was asking when it first refused. */
        public boolean wasRefused() {
            return RequestRules.isSessionRefused(firstError);
        }
    }

    /**
     * @param setCommand the request changes something on the server: it is only sent again after an authentication failure
     * @param noCache    the answer must come from the server, also when an earlier one is still cached
     */
    public static void makeJsonGetRequest(@Nullable final VolleyErrorListener listener,
                                          final String url,
                                          final SessionUtil sessionUtil,
                                          final LoginHeaders login,
                                          final RequestQueue queue,
                                          final boolean setCommand,
                                          final boolean noCache,
                                          final Attempt attempt) {
        jsonGet(listener, url, sessionUtil, login, false, queue, setCommand, noCache, attempt);
    }

    private static void jsonGet(@Nullable final VolleyErrorListener listener,
                                final String url,
                                final SessionUtil sessionUtil,
                                final LoginHeaders login,
                                final boolean retryWithBasic,
                                final RequestQueue queue,
                                final boolean setCommand,
                                final boolean noCache,
                                final Attempt attempt) {
        final String cookie = cookie(sessionUtil, login);
        if (attempt.cookie == null) attempt.cookie = cookie;
        final boolean basic = retryWithBasic || BasicOrigins.sendAtOnce(url, cookie);

        SafeJsonRequest jsonObjReq =
                new SafeJsonRequest(Request.Method.GET,
                        url, response -> {
                    succeeded(url, retryWithBasic, attempt);
                    if (listener != null)
                        listener.onDone(response);
                }, volleyError -> {
                    failed(volleyError, url, basic, cookie, sessionUtil, attempt);
                    if (!login.mayRetryWithBasic(basic) || (setCommand && !RequestRules.mayResend(true, volleyError))) {
                        errorHandling(volleyError);
                        if (listener != null)
                            listener.onError(volleyError);
                    } else {
                        //try again with basic auth
                        jsonGet(listener, url, sessionUtil, login, true, queue, setCommand, noCache, attempt);
                    }
                }) {

                    @Override
                    public Map<String, String> getHeaders() throws AuthFailureError {
                        return login.addTo(super.getHeaders(), cookie, basic, RequestUtil::base64);
                    }

                    @Override
                    protected Response<JSONObject> parseNetworkResponse(NetworkResponse response) {
                        if (login.usesCookie())
                            sessionUtil.checkSessionCookie(response.headers);
                        return super.parseNetworkResponse(response);
                    }
                };

        // the URL is the cache key, which is written to disk: a command's URL can carry a passcode
        jsonObjReq.setShouldCache(!noCache && !setCommand);

        // Adding request to request queue
        addToRequestQueue(jsonObjReq, queue);
    }

    /**
     * Method to get json object request where json response starts with {
     */
    public static void makeJsonGetResultRequest(@Nullable final VolleyErrorListener listener,
                                                final String url,
                                                final SessionUtil sessionUtil,
                                                final LoginHeaders login,
                                                final RequestQueue queue,
                                                final boolean noCache,
                                                final Attempt attempt) {
        jsonGet(listener, url, sessionUtil, login, false, queue, false, noCache, attempt);
    }

    /**
     * Method to put a JSON object to a url
     *
     * @param noCache the answer must come from the server, also when an earlier one is still cached
     */
    public static void makeJsonPostRequest(@Nullable final VolleyErrorListener listener,
                                           final String url,
                                           final Map<String, String> params,
                                           final SessionUtil sessionUtil,
                                           final LoginHeaders login,
                                           final RequestQueue queue,
                                           final boolean noCache,
                                           final Attempt attempt) {
        jsonPost(listener, url, params, sessionUtil, login, false, queue, noCache, attempt);
    }

    private static void jsonPost(@Nullable final VolleyErrorListener listener,
                                 final String url,
                                 final Map<String, String> params,
                                 final SessionUtil sessionUtil,
                                 final LoginHeaders login,
                                 final boolean retryWithBasic,
                                 final RequestQueue queue,
                                 final boolean noCache,
                                 final Attempt attempt) {
        final String cookie = cookie(sessionUtil, login);
        if (attempt.cookie == null) attempt.cookie = cookie;
        final boolean basic = retryWithBasic || BasicOrigins.sendAtOnce(url, cookie);

        SafeStringRequest jsonObjReq =
                new SafeStringRequest(Request.Method.POST, url,
                        jsonObject -> {
                            succeeded(url, retryWithBasic, attempt);
                            deliver(jsonObject, listener);
                        }, volleyError -> {
                    failed(volleyError, url, basic, cookie, sessionUtil, attempt);
                    if (!login.mayRetryWithBasic(basic)) {
                        errorHandling(volleyError);
                        if (listener != null)
                            listener.onError(volleyError);
                    } else {
                        //try again with basic auth
                        jsonPost(listener, url, params, sessionUtil, login, true, queue, noCache, attempt);
                    }
                }) {
                    @Override
                    protected Map<String, String> getParams() {
                        return params;
                    }

                    @Override
                    public Map<String, String> getHeaders() throws AuthFailureError {
                        return login.addTo(super.getHeaders(), cookie, basic, RequestUtil::base64);
                    }

                    @Override
                    protected Response<String> parseNetworkResponse(NetworkResponse response) {
                        if (login.usesCookie())
                            sessionUtil.checkSessionCookie(response.headers);
                        return super.parseNetworkResponse(response);
                    }
                };

        jsonObjReq.setShouldCache(!noCache);

        // Adding request to request queue
        addToRequestQueue(jsonObjReq, queue);
    }

    /**
     * A login: without basic authentication and without the stored cookie, never cached and never sent again. The
     * cookie of the answer is stored.
     *
     * @param onSessionCookie runs when the answer brought a session
     */
    public static void makeLoginRequest(final VolleyErrorListener listener,
                                        final String url,
                                        final Map<String, String> params,
                                        final SessionUtil sessionUtil,
                                        final LoginHeaders login,
                                        final RequestQueue queue,
                                        final Runnable onSessionCookie) {
        SafeStringRequest request =
                new SafeStringRequest(Request.Method.POST, url,
                        reply -> deliver(reply, listener),
                        volleyError -> {
                            errorHandling(volleyError);
                            listener.onError(volleyError);
                        }) {
                    @Override
                    protected Map<String, String> getParams() {
                        return params;
                    }

                    @Override
                    protected Response<String> parseNetworkResponse(NetworkResponse response) {
                        if (login.usesCookie() && sessionUtil.checkSessionCookie(response.headers))
                            onSessionCookie.run();
                        return super.parseNetworkResponse(response);
                    }
                };
        request.setShouldCache(false);
        addToRequestQueue(request, queue);
    }

    private static void deliver(String reply, @Nullable VolleyErrorListener listener) {
        // the message is text from the server: not logged
        if (RequestRules.deliverReply(reply, listener) != null)
            Log.e(TAG, "The server answered with an error");
    }

    private static String cookie(SessionUtil sessionUtil, LoginHeaders login) {
        return sessionUtil == null || !login.usesCookie() ? "" : sessionUtil.getSessionCookie();
    }

    /** An address is remembered as asking for basic authentication when that is what helped after a refusal. */
    private static void succeeded(String url, boolean retryWithBasic, Attempt attempt) {
        if (retryWithBasic && attempt.wasRefused()) BasicOrigins.add(url);
    }

    private static void failed(VolleyError error, String url, boolean basic, String cookie, SessionUtil sessionUtil,
                               Attempt attempt) {
        if (attempt.firstError == null) attempt.firstError = error;
        if (!RequestRules.isSessionRefused(error)) return;
        // a refused basic login ends the request before the cookie is looked at: that says nothing about the session
        if (basic) BasicOrigins.remove(url);
        else if (!cookie.isEmpty()) sessionUtil.clearIfStill(cookie);
    }

    private static String base64(byte[] bytes) {
        return Base64.encodeToString(bytes, Base64.NO_WRAP);
    }

    /**
     * Local error handling
     *
     * @param volleyError Volley error holding the error
     */
    private static void errorHandling(VolleyError volleyError) {
        Log.e(TAG, "RequestUtil volley error: " + RequestRules.describeForLog(volleyError));
    }


    private static <T> void addToRequestQueue(Request<T> req, RequestQueue queue) {
        req.setTag(TAG);
        int socketTimeout = 5000;
        RetryPolicy retryPolicy = new DefaultRetryPolicy(socketTimeout,
                0,
                DefaultRetryPolicy.DEFAULT_BACKOFF_MULT);
        req.setRetryPolicy(retryPolicy);
        queue.add(req);
    }
}