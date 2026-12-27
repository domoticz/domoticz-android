package com.android.volley;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Answers a queued request at once, the way the network and delivery threads would. */
public final class Answers {
    private Answers() {
    }

    public static void ok(Request<?> request, String body, String cookie) {
        List<Header> headers = new ArrayList<>();
        if (cookie != null) headers.add(new Header("Set-Cookie", cookie + "; path=/"));
        deliver(request, new NetworkResponse(200, body.getBytes(), false, 0, headers));
    }

    /** What the app's network stack does with a redirect for [request]. */
    public static boolean followsRedirects(Request<?> request) {
        return nl.hnogames.domoticzapi.Utils.Redirects.followed(request);
    }

    public static void refuse(Request<?> request, int status) {
        request.deliverError(new AuthFailureError(
                new NetworkResponse(status, null, false, 0, new ArrayList<>())));
    }

    public static void fail(Request<?> request, int status) {
        request.deliverError(new ServerError(
                new NetworkResponse(status, null, false, 0, new ArrayList<>())));
    }

    public static void timeout(Request<?> request) {
        request.deliverError(new TimeoutError());
    }

    public static Map<String, String> headers(Request<?> request) {
        try {
            return request.getHeaders();
        } catch (AuthFailureError e) {
            throw new AssertionError(e);
        }
    }

    public static Map<String, String> params(Request<?> request) {
        try {
            return request.getParams();
        } catch (AuthFailureError e) {
            throw new AssertionError(e);
        }
    }

    private static <T> void deliver(Request<T> request, NetworkResponse response) {
        request.deliverResponse(request.parseNetworkResponse(response).result);
    }
}
