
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

import nl.hnogames.domoticzapi.Domoticz;
import nl.hnogames.domoticzapi.Interfaces.VolleyErrorListener;

public class RequestUtil {
    private static final String TAG = RequestUtil.class.getSimpleName();

    static {
        // Volley's verbose logging writes cache keys, which are URLs. Set before the first request is made.
        VolleyLog.DEBUG = false;
    }

    public static void makeJsonGetRequest(@Nullable final VolleyErrorListener listener,
                                          final String url,
                                          final SessionUtil sessionUtil,
                                          final LoginHeaders login,
                                          final boolean useBasicAuth,
                                          final RequestQueue queue) {
        makeJsonGetRequest(listener, url, sessionUtil, login, useBasicAuth, queue, false);
    }

    /**
     * @param setCommand the request changes something on the server: it is only sent again after an authentication failure
     */
    public static void makeJsonGetRequest(@Nullable final VolleyErrorListener listener,
                                          final String url,
                                          final SessionUtil sessionUtil,
                                          final LoginHeaders login,
                                          final boolean useBasicAuth,
                                          final RequestQueue queue,
                                          final boolean setCommand) {
        makeJsonGetRequest(listener, url, sessionUtil, login, useBasicAuth, queue, setCommand, false);
    }

    /**
     * @param noCache the answer must come from the server, also when an earlier one is still cached
     */
    public static void makeJsonGetRequest(@Nullable final VolleyErrorListener listener,
                                          final String url,
                                          final SessionUtil sessionUtil,
                                          final LoginHeaders login,
                                          final boolean useBasicAuth,
                                          final RequestQueue queue,
                                          final boolean setCommand,
                                          final boolean noCache) {

        SafeJsonRequest jsonObjReq =
                new SafeJsonRequest(Request.Method.GET,
                        url, response -> {
                    if (useBasicAuth)
                        Domoticz.BasicAuthDetected = useBasicAuth;
                    if (listener != null)
                        listener.onDone(response);
                }, volleyError -> {
                    if (!login.mayRetryWithBasic(useBasicAuth) || !RequestRules.mayResend(setCommand, volleyError)) {
                        errorHandling(volleyError);
                        if (listener != null)
                            listener.onError(volleyError);
                    } else {
                        //try again with basic auth
                        makeJsonGetRequest(listener,
                                url,
                                sessionUtil,
                                login,
                                true,
                                queue,
                                setCommand,
                                noCache);
                    }
                }) {

                    @Override
                    public Map<String, String> getHeaders() throws AuthFailureError {
                        return login.addTo(super.getHeaders(), sessionUtil.getSessionCookie(), useBasicAuth, RequestUtil::base64);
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
                                                final boolean useBasicAuth,
                                                final RequestQueue queue) {
        makeJsonGetResultRequest(listener, url, sessionUtil, login, useBasicAuth, queue, false);
    }

    public static void makeJsonGetResultRequest(@Nullable final VolleyErrorListener listener,
                                                final String url,
                                                final SessionUtil sessionUtil,
                                                final LoginHeaders login,
                                                final boolean useBasicAuth,
                                                final RequestQueue queue,
                                                final boolean noCache) {

        SafeJsonRequest jsonObjReq =
                new SafeJsonRequest(Request.Method.GET,
                        url, response -> {
                    if (useBasicAuth)
                        Domoticz.BasicAuthDetected = useBasicAuth;
                    if (listener != null)
                        listener.onDone(response);
                }, volleyError -> {
                    if (!login.mayRetryWithBasic(useBasicAuth)) {
                        errorHandling(volleyError);
                        if (listener != null)
                            listener.onError(volleyError);
                    } else {
                        //try again with basic auth
                        makeJsonGetResultRequest(listener,
                                url,
                                sessionUtil,
                                login,
                                true,
                                queue,
                                noCache);
                    }
                }) {

                    @Override
                    public Map<String, String> getHeaders() throws AuthFailureError {
                        return login.addTo(super.getHeaders(), sessionUtil.getSessionCookie(), useBasicAuth, RequestUtil::base64);
                    }

                    @Override
                    protected Response<JSONObject> parseNetworkResponse(NetworkResponse response) {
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
     * Method to put a JSON object to a url
     */
    public static void makeJsonPostRequest(@Nullable final VolleyErrorListener listener,
                                           final String url,
                                           final Map<String, String> params,
                                           final SessionUtil sessionUtil,
                                           final LoginHeaders login,
                                           final boolean useBasicAuth,
                                           final RequestQueue queue) {
        makeJsonPostRequest(listener, url, params, sessionUtil, login, useBasicAuth, queue, false);
    }

    /**
     * @param noCache the answer must come from the server, also when an earlier one is still cached
     */
    public static void makeJsonPostRequest(@Nullable final VolleyErrorListener listener,
                                           final String url,
                                           final Map<String, String> params,
                                           final SessionUtil sessionUtil,
                                           final LoginHeaders login,
                                           final boolean useBasicAuth,
                                           final RequestQueue queue,
                                           final boolean noCache) {

        SafeStringRequest jsonObjReq =
                new SafeStringRequest(Request.Method.POST, url,
                        jsonObject -> {
                            if (useBasicAuth)
                                Domoticz.BasicAuthDetected = useBasicAuth;
                            Exception error = RequestRules.deliverReply(jsonObject, listener);
                            // the message is text from the server: not logged
                            if (error != null)
                                Log.e(TAG, "The server answered with an error");
                        }, volleyError -> {
                    if (!login.mayRetryWithBasic(useBasicAuth)) {
                        errorHandling(volleyError);
                        if (listener != null)
                            listener.onError(volleyError);
                    } else {
                        //try again with basic auth
                        makeJsonPostRequest(listener,
                                url,
                                params,
                                sessionUtil,
                                login,
                                true,
                                queue,
                                noCache);
                    }
                }) {
                    @Override
                    protected Map<String, String> getParams() {
                        return params;
                    }

                    @Override
                    public Map<String, String> getHeaders() throws AuthFailureError {
                        return login.addTo(super.getHeaders(), sessionUtil.getSessionCookie(), useBasicAuth, RequestUtil::base64);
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