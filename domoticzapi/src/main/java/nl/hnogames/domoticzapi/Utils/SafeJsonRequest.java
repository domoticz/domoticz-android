package nl.hnogames.domoticzapi.Utils;

import com.android.volley.Response;
import com.android.volley.toolbox.JsonObjectRequest;

import org.json.JSONObject;

/** [JsonObjectRequest] that keeps its URL out of the log, see [LogSafeRequest]. */
class SafeJsonRequest extends JsonObjectRequest implements LogSafeRequest {
    private volatile boolean hideUrl;
    private boolean staysAtAddress;

    SafeJsonRequest(int method, String url, Response.Listener<JSONObject> listener, Response.ErrorListener errorListener) {
        super(method, url, null, listener, errorListener);
    }

    /** No redirect is followed, see [LogSafeHttpStack]. Set before the request is queued. */
    void stayAtAddress() {
        staysAtAddress = true;
    }

    public boolean staysAtAddress() {
        return staysAtAddress;
    }

    @Override
    public void hideUrl(boolean hide) {
        hideUrl = hide;
    }

    @Override
    public String getUrl() {
        return hideUrl ? LogRedactor.forLog(super.getUrl()) : super.getUrl();
    }

    /** The same key as Volley's own, from the real URL: cached answers are stored and found as before. */
    @Override
    public String getCacheKey() {
        int method = getMethod();
        String url = super.getUrl();
        return method == Method.GET || method == Method.DEPRECATED_GET_OR_POST ? url : method + "-" + url;
    }

    @Override
    public String toString() {
        return getMethod() + " " + LogRedactor.forLog(super.getUrl());
    }
}
