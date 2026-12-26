package nl.hnogames.domoticzapi.Utils;

import java.net.MalformedURLException;
import java.net.URL;
import java.util.Collections;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * The addresses (scheme, host and port) which asked for basic authentication. Only in memory. Basic is checked by
 * Domoticz before the session cookie, and a refused one ends the request: it is only sent along with a cookie where
 * that combination worked before.
 */
public final class BasicOrigins {
    private static final Set<String> KNOWN = Collections.synchronizedSet(new HashSet<>());
    private static final Set<String> WITH_COOKIE = Collections.synchronizedSet(new HashSet<>());
    /** Kept apart: a request refused for want of a session says nothing about what a login needs. */
    private static final Set<String> LOGINS = Collections.synchronizedSet(new HashSet<>());

    private BasicOrigins() {
    }

    /** Whether a request to [url] with this [cookie] carries basic authentication from the start. */
    public static boolean sendAtOnce(String url, String cookie) {
        String origin = origin(url);
        Set<String> set = cookie == null || cookie.isEmpty() ? KNOWN : WITH_COOKIE;
        return origin != null && set.contains(origin);
    }

    /** Whether a login to [url] carries basic authentication. */
    public static boolean sendOnLogin(String url) {
        String origin = origin(url);
        return origin != null && LOGINS.contains(origin);
    }

    static void add(String url) {
        String origin = origin(url);
        if (origin == null) return;
        KNOWN.add(origin);
        LOGINS.add(origin);
    }

    static void addWithCookie(String url) {
        String origin = origin(url);
        if (origin != null) WITH_COOKIE.add(origin);
    }

    static void remove(String url) {
        String origin = origin(url);
        if (origin == null) return;
        KNOWN.remove(origin);
        WITH_COOKIE.remove(origin);
    }

    static void removeLogin(String url) {
        String origin = origin(url);
        if (origin != null) LOGINS.remove(origin);
    }

    public static void clear() {
        KNOWN.clear();
        WITH_COOKIE.clear();
        LOGINS.clear();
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
