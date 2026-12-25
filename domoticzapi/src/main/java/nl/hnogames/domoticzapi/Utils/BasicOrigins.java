package nl.hnogames.domoticzapi.Utils;

import java.net.MalformedURLException;
import java.net.URL;
import java.util.Collections;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * The addresses (scheme, host and port) which asked for basic authentication. Only in memory. Basic is checked by
 * Domoticz before the session cookie, and a refused one ends the request, so it is not sent along with a cookie.
 */
public final class BasicOrigins {
    private static final Set<String> KNOWN = Collections.synchronizedSet(new HashSet<>());

    private BasicOrigins() {
    }

    /** Whether a request to [url] carries basic authentication from the start: there is no [cookie] to go by. */
    public static boolean sendAtOnce(String url, String cookie) {
        String origin = origin(url);
        return (cookie == null || cookie.isEmpty()) && origin != null && KNOWN.contains(origin);
    }

    static void add(String url) {
        String origin = origin(url);
        if (origin != null) KNOWN.add(origin);
    }

    static void remove(String url) {
        String origin = origin(url);
        if (origin != null) KNOWN.remove(origin);
    }

    public static void clear() {
        KNOWN.clear();
    }

    private static String origin(String url) {
        try {
            URL parsed = new URL(url);
            int port = parsed.getPort() < 0 ? parsed.getDefaultPort() : parsed.getPort();
            return (parsed.getProtocol() + "://" + parsed.getHost() + ":" + port).toLowerCase(Locale.ROOT);
        } catch (MalformedURLException e) {
            return null;
        }
    }
}
