package nl.hnogames.domoticzapi.Utils;

import com.android.volley.Response;
import com.android.volley.toolbox.StringRequest;

/** [StringRequest] that keeps its URL out of the log, see [LogSafeRequest]. */
class SafeStringRequest extends StringRequest implements LogSafeRequest {
    private volatile boolean hideUrl;

    SafeStringRequest(int method, String url, Response.Listener<String> listener, Response.ErrorListener errorListener) {
        super(method, url, listener, errorListener);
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
