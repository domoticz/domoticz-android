package nl.hnogames.domoticzapi.Utils;

import com.android.volley.Response;
import com.android.volley.toolbox.StringRequest;

/** [StringRequest] that keeps its URL out of the log, see [LogSafeRequest]. */
class SafeStringRequest extends StringRequest implements LogSafeRequest {
    private volatile boolean hideUrl;
    private volatile boolean fromCache;

    SafeStringRequest(int method, String url, Response.Listener<String> listener, Response.ErrorListener errorListener) {
        super(method, url, listener, errorListener);
    }

    /** Volley says with its markers where the reply comes from. */
    @Override
    public void addMarker(String tag) {
        super.addMarker(tag);
        if ("cache-hit".equals(tag)) fromCache = true;
        else if ("network-queue-take".equals(tag)) fromCache = false;
    }

    /** Whether the reply at hand is one of the cache, which says nothing about the server now. */
    boolean fromCache() {
        return fromCache;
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
