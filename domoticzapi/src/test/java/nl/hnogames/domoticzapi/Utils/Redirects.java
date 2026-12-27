package nl.hnogames.domoticzapi.Utils;

import com.android.volley.Request;

/** The package's rule, for tests elsewhere. */
public final class Redirects {
    private Redirects() {
    }

    public static boolean followed(Request<?> request) {
        return LogSafeSend.followsRedirects(request);
    }
}
