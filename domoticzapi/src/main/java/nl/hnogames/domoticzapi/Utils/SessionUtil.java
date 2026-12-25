
package nl.hnogames.domoticzapi.Utils;

import android.content.Context;
import android.content.SharedPreferences;
import android.preference.PreferenceManager;

import java.util.ArrayList;
import java.util.Map;

public class SessionUtil {
    private static final String SET_COOKIE_KEY = "Set-Cookie";
    private static final String COOKIE_KEY = "Cookie";
    private static final String OLD_SESSION_COOKIE = "SID";
    private static final String NEW_SESSION_COOKIE = "DMZSID";
    private static final String DEFAULT_COOKIE_EXPIRE_KEY = "CookieExpire";
    private final String COOKIE_EXPIRE_KEY;
    private static final String DEFAULT_PREF_SESSION_COOKIE = "SID";
    private final String PREF_SESSION_COOKIE;
    private SharedPreferences prefs;
    private SharedPreferences.Editor editor;

    public SessionUtil(Context mContext) {
        PREF_SESSION_COOKIE = DEFAULT_PREF_SESSION_COOKIE;
        COOKIE_EXPIRE_KEY = DEFAULT_COOKIE_EXPIRE_KEY;
        prefs = PreferenceManager.getDefaultSharedPreferences(mContext);
        editor = prefs.edit();
    }

    /**
     * Scoped session: the cookie is stored under "SID_" + scope so it does not share the global SID.
     */
    public SessionUtil(Context mContext, String scope) {
        PREF_SESSION_COOKIE = DEFAULT_PREF_SESSION_COOKIE + "_" + scope;
        COOKIE_EXPIRE_KEY = DEFAULT_COOKIE_EXPIRE_KEY + "_" + scope;
        prefs = PreferenceManager.getDefaultSharedPreferences(mContext);
        editor = prefs.edit();
    }

    /**
     * The scope of a pinned server's session cookie (the "SID_<scope>" and "CookieExpire_<scope>" keys).
     * <p>
     * The server id is not a stable key: a server saved without one gets one generated in memory from its URLs. The
     * server name is the one thing the persisted list always has and keeps unique, so the scope is a hash of it.
     */
    public static String serverScope(String serverName) {
        return UsefulBits.isEmpty(serverName) ? "default" : "n" + UsefulBits.getMd5String(serverName);
    }

    /** Removes the stored session of [scope], unlike {@link #clearSessionCookie()}, which keeps an empty one. */
    public static void removeSession(SharedPreferences prefs, String scope) {
        prefs.edit()
                .remove(DEFAULT_PREF_SESSION_COOKIE + "_" + scope)
                .remove(DEFAULT_COOKIE_EXPIRE_KEY + "_" + scope)
                .apply();
    }

    /** Removes every stored session whose scope starts with [scopePrefix]. */
    public static void removeSessions(SharedPreferences prefs, String scopePrefix) {
        String cookie = DEFAULT_PREF_SESSION_COOKIE + "_";
        String expire = DEFAULT_COOKIE_EXPIRE_KEY + "_";
        for (String key : new ArrayList<>(prefs.getAll().keySet())) {
            for (String start : new String[]{cookie, expire}) {
                if (key.startsWith(start + scopePrefix))
                    removeSession(prefs, key.substring(start.length()));
            }
        }
    }

    public final void clearSessionCookie() {
        editor.putString(PREF_SESSION_COOKIE, "");
        editor.commit();
    }

    /**
     * Checks the response headers for session cookie and saves it
     * if it finds it.
     *
     * @param headers Response Headers.
     */
    public final void checkSessionCookie(Map<String, String> headers) {
        if (headers.containsKey(SET_COOKIE_KEY) &&
                (headers.get(SET_COOKIE_KEY).startsWith(OLD_SESSION_COOKIE) || headers.get(SET_COOKIE_KEY).startsWith(NEW_SESSION_COOKIE))) {
            String cookie = headers.get(SET_COOKIE_KEY);
            String expires = "";

            if (cookie.length() > 0) {
                String[] splitCookie = cookie.split(";");
                cookie = splitCookie[0];
                editor.putString(PREF_SESSION_COOKIE, cookie);
                editor.commit();

                for (String s : splitCookie) {
                    if (s.indexOf("Expires") > 0) {
                        String[] splitExpires = s.split("=");
                        expires = splitExpires[1];
                        editor.putString(COOKIE_EXPIRE_KEY, expires);
                        editor.commit();
                    }
                }
            }
        }
    }

    /**
     * Adds session cookie to headers if exists.
     *
     * @param headers
     */
    public final void addSessionCookie(Map<String, String> headers) {
        String sessionId = prefs.getString(PREF_SESSION_COOKIE, "");
        if (sessionId.length() > 0) {
            StringBuilder builder = new StringBuilder();
            builder.append(sessionId);
            if (headers.containsKey(COOKIE_KEY)) {
                builder.append("; ");
                builder.append(headers.get(COOKIE_KEY));
            }
            headers.put(COOKIE_KEY, builder.toString());
        }
    }

    /**
     * Get session cookie to headers if exists.
     */
    public final String getSessionCookie() {
        return prefs.getString(PREF_SESSION_COOKIE, "");
    }
}
