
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

    /** How long one request may take. */
    public static final int TIMEOUT_MS = 5000;

    static {
        // Volley's verbose logging writes cache keys, which are URLs. Set before the first request is made.
        VolleyLog.DEBUG = false;
    }

    /** Hears of every request of the server in use whether it was answered. No address is passed. */
    public interface ConnectionListener {
        /**
         * @param answered null when the certificate of the server was not trusted
         * @param sentAt   {@link System#nanoTime()} when the request was made
         */
        void onOutcome(String server, @Nullable Boolean answered, long sentAt);
    }

    public static volatile ConnectionListener connectionListener;

    private static void report(LoginHeaders login, @Nullable Boolean answered, long sentAt) {
        ConnectionListener listener = connectionListener;
        String server = login.reportsAs();
        if (listener != null && server != null)
            listener.onOutcome(server, answered, sentAt);
    }

    private static void reportFailure(LoginHeaders login, VolleyError error, long sentAt) {
        Boolean answered = RequestRules.wasAnswered(error);
        if (answered != null || RequestRules.isCertificateError(error))
            report(login, answered, sentAt);
    }

    /**
     * What one request was sent with and how it first failed, over its retry with basic authentication.
     */
    public static final class Attempt {
        private String cookie;
        private Exception firstError;
        /**
         * Set for a request which may only go to the address it was made for: no redirect is followed, and over plain
         * http it goes where this says.
         */
        private final PlainHttpGuard guard;

        public Attempt() {
            this(null);
        }

        public Attempt(@Nullable PlainHttpGuard guard) {
            this.guard = guard;
        }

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
        jsonGet(listener, url, sessionUtil, login, null, queue, setCommand, noCache, attempt);
    }

    private static void jsonGet(@Nullable final VolleyErrorListener listener,
                                final String url,
                                final SessionUtil sessionUtil,
                                final LoginHeaders login,
                                final String retryCookie,
                                final RequestQueue queue,
                                final boolean setCommand,
                                final boolean noCache,
                                final Attempt attempt) {
        // the retry with basic authentication carries the cookie of the refused try: a proxy can want both
        final boolean retryWithBasic = retryCookie != null;
        final String cookie = retryWithBasic ? retryCookie : cookie(sessionUtil, login);
        if (attempt.cookie == null) attempt.cookie = cookie;
        final boolean basic = login.sendsBasic(retryWithBasic || BasicOrigins.sendAtOnce(url, cookie));

        final long sentAt = System.nanoTime();
        final SafeJsonRequest[] self = new SafeJsonRequest[1];
        SafeJsonRequest jsonObjReq =
                new SafeJsonRequest(Request.Method.GET,
                        url, response -> {
                    succeeded(url, retryWithBasic, cookie, attempt);
                    if (!self[0].fromCache())
                        report(login, true, sentAt);
                    if (listener != null)
                        listener.onDone(response);
                }, volleyError -> {
                    boolean retry = login.mayRetryWithBasic(basic)
                            && (!setCommand || RequestRules.mayResend(true, volleyError));
                    failed(volleyError, url, basic, retry, cookie, sessionUtil, attempt);
                    if (!retry) {
                        reportFailure(login, volleyError, sentAt);
                        errorHandling(volleyError);
                        if (listener != null)
                            listener.onError(volleyError);
                    } else {
                        //try again with basic auth
                        jsonGet(listener, url, sessionUtil, login, cookie, queue, setCommand, noCache, attempt);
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

        self[0] = jsonObjReq;
        if (attempt.guard != null) jsonObjReq.stayAtAddress(attempt.guard);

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
        jsonGet(listener, url, sessionUtil, login, null, queue, false, noCache, attempt);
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
        jsonPost(listener, url, params, sessionUtil, login, null, queue, noCache, attempt);
    }

    private static void jsonPost(@Nullable final VolleyErrorListener listener,
                                 final String url,
                                 final Map<String, String> params,
                                 final SessionUtil sessionUtil,
                                 final LoginHeaders login,
                                 final String retryCookie,
                                 final RequestQueue queue,
                                 final boolean noCache,
                                 final Attempt attempt) {
        // the retry with basic authentication carries the cookie of the refused try: a proxy can want both
        final boolean retryWithBasic = retryCookie != null;
        final String cookie = retryWithBasic ? retryCookie : cookie(sessionUtil, login);
        if (attempt.cookie == null) attempt.cookie = cookie;
        final boolean basic = login.sendsBasic(retryWithBasic || BasicOrigins.sendAtOnce(url, cookie));

        final long sentAt = System.nanoTime();
        final SafeStringRequest[] self = new SafeStringRequest[1];
        SafeStringRequest jsonObjReq =
                new SafeStringRequest(Request.Method.POST, url,
                        jsonObject -> {
                            succeeded(url, retryWithBasic, cookie, attempt);
                            if (!self[0].fromCache())
                                report(login, true, sentAt);
                            deliver(jsonObject, listener);
                        }, volleyError -> {
                    boolean retry = login.mayRetryWithBasic(basic);
                    failed(volleyError, url, basic, retry, cookie, sessionUtil, attempt);
                    if (!retry) {
                        reportFailure(login, volleyError, sentAt);
                        errorHandling(volleyError);
                        if (listener != null)
                            listener.onError(volleyError);
                    } else {
                        //try again with basic auth
                        jsonPost(listener, url, params, sessionUtil, login, cookie, queue, noCache, attempt);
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

        self[0] = jsonObjReq;
        jsonObjReq.setShouldCache(!noCache);

        // Adding request to request queue
        addToRequestQueue(jsonObjReq, queue);
    }

    /**
     * A login: without the stored cookie and never cached. Basic authentication goes along where the address asked for
     * it on an earlier login. The cookie of the answer is stored.
     *
     * @param mayRetryWithBasic a refused one is sent once more with basic authentication; never for a login with a code
     * @param onSessionCookie   runs when the answer brought a session
     */
    public static void makeLoginRequest(final VolleyErrorListener listener,
                                        final String url,
                                        final Map<String, String> params,
                                        final SessionUtil sessionUtil,
                                        final LoginHeaders login,
                                        final RequestQueue queue,
                                        final boolean mayRetryWithBasic,
                                        final Runnable onSessionCookie) {
        loginPost(listener, url, params, sessionUtil, login, BasicOrigins.sendOnLogin(url), queue, mayRetryWithBasic,
                onSessionCookie);
    }

    private static void loginPost(final VolleyErrorListener listener,
                                  final String url,
                                  final Map<String, String> params,
                                  final SessionUtil sessionUtil,
                                  final LoginHeaders login,
                                  final boolean basic,
                                  final RequestQueue queue,
                                  final boolean mayRetryWithBasic,
                                  final Runnable onSessionCookie) {
        final long sentAt = System.nanoTime();
        SafeStringRequest request =
                new SafeStringRequest(Request.Method.POST, url,
                        reply -> {
                            if (basic && mayRetryWithBasic) BasicOrigins.add(url);
                            report(login, true, sentAt);
                            deliver(reply, listener);
                        },
                        volleyError -> {
                            boolean refused = mayRetryWithBasic && RequestRules.isSessionRefused(volleyError);
                            if (refused && login.mayRetryWithBasic(basic)) {
                                loginPost(listener, url, params, sessionUtil, login, true, queue, true,
                                        onSessionCookie);
                                return;
                            }
                            if (refused && basic) BasicOrigins.removeLogin(url);
                            reportFailure(login, volleyError, sentAt);
                            errorHandling(volleyError);
                            listener.onError(volleyError);
                        }) {
                    @Override
                    protected Map<String, String> getParams() {
                        return params;
                    }

                    @Override
                    public Map<String, String> getHeaders() throws AuthFailureError {
                        return login.addTo(super.getHeaders(), "", basic, RequestUtil::base64);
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
    private static void succeeded(String url, boolean retryWithBasic, String cookie, Attempt attempt) {
        if (!retryWithBasic || !attempt.wasRefused()) return;
        BasicOrigins.add(url);
        if (!cookie.isEmpty()) BasicOrigins.addWithCookie(url);
    }

    /**
     * A refused cookie is only dropped once the retry with basic authentication was refused as well: a proxy refuses
     * a good cookie which comes without it.
     *
     * @param retry the request is now sent again with basic authentication
     */
    private static void failed(VolleyError error, String url, boolean basic, boolean retry, String cookie,
                               SessionUtil sessionUtil, Attempt attempt) {
        boolean first = attempt.firstError == null;
        if (first) attempt.firstError = error;
        if (!RequestRules.isSessionRefused(error)) return;
        if (basic) BasicOrigins.remove(url);
        // sent with basic authentication from the start, a refusal says nothing about the session
        if (cookie.isEmpty() || retry || (basic && (first || !attempt.wasRefused()))) return;
        sessionUtil.clearIfStill(cookie);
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
        RetryPolicy retryPolicy = new DefaultRetryPolicy(TIMEOUT_MS,
                0,
                DefaultRetryPolicy.DEFAULT_BACKOFF_MULT);
        req.setRetryPolicy(retryPolicy);
        queue.add(req);
    }
}