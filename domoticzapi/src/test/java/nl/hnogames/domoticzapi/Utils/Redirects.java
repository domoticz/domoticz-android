package nl.hnogames.domoticzapi.Utils;

import com.android.volley.Request;

/** The package's rule, for tests elsewhere. */
public final class Redirects {
    private Redirects() {
    }

    public static PlainHttpGuard guard(Request<?> request) {
        return LogSafeSend.guardOf(request);
    }

    public static boolean followed(Request<?> request) {
        return LogSafeSend.followsRedirects(request);
    }
}
