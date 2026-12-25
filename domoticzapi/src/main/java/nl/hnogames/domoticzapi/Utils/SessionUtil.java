
package nl.hnogames.domoticzapi.Utils;

import android.content.Context;
import android.content.SharedPreferences;
import android.preference.PreferenceManager;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

public class SessionUtil {
    private static final String SET_COOKIE_KEY = "Set-Cookie";
    private static final String SECOND_FACTOR_KEY = "TFA_";
    private static final String SECOND_FACTOR_NOTIFIED_KEY = "TFA_NOTIFIED_";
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
        SharedPreferences.Editor editor = prefs.edit();
        for (String key : sessionKeys(scope))
            editor.remove(key);
        editor.apply();
    }

    /** The preference keys which hold the session of [scope]; null for the unscoped one of the active server. */
    public static List<String> sessionKeys(String scope) {
        if (scope == null)
            return Arrays.asList(DEFAULT_PREF_SESSION_COOKIE, DEFAULT_COOKIE_EXPIRE_KEY);
        return Arrays.asList(DEFAULT_PREF_SESSION_COOKIE + "_" + scope, DEFAULT_COOKIE_EXPIRE_KEY + "_" + scope,
                SECOND_FACTOR_KEY + scope, SECOND_FACTOR_NOTIFIED_KEY + scope);
    }

    /**
     * True for a preference which holds a session or says how it was made. It belongs to this phone alone, so it is
     * never part of a settings file.
     */
    public static boolean isSessionKey(String key) {
        return key.equals(DEFAULT_PREF_SESSION_COOKIE) || key.equals(DEFAULT_COOKIE_EXPIRE_KEY)
                || key.startsWith(DEFAULT_PREF_SESSION_COOKIE + "_") || key.startsWith(DEFAULT_COOKIE_EXPIRE_KEY + "_")
                || key.startsWith(SECOND_FACTOR_KEY);
    }

    public final TwoFactor.State getSecondFactor(String serverName) {
        String stored = prefs.getString(SECOND_FACTOR_KEY + serverScope(serverName), null);
        for (TwoFactor.State state : TwoFactor.State.values())
            if (state.name().equals(stored)) return state;
        return TwoFactor.State.NONE;
    }

    public final void setSecondFactor(String serverName, TwoFactor.State state) {
        String scope = serverScope(serverName);
        if (state == TwoFactor.State.NONE) editor.remove(SECOND_FACTOR_KEY + scope);
        else editor.putString(SECOND_FACTOR_KEY + scope, state.name());
        if (state != TwoFactor.State.NEEDED) editor.remove(SECOND_FACTOR_NOTIFIED_KEY + scope);
        editor.commit();
    }

    /** True the first time it is asked while the server waits for a code. */
    public final boolean claimSignInNotice(String serverName) {
        String key = SECOND_FACTOR_NOTIFIED_KEY + serverScope(serverName);
        if (prefs.getBoolean(key, false)) return false;
        editor.putBoolean(key, true);
        editor.commit();
        return true;
    }

    public final void putSessionCookie(String cookie) {
        editor.putString(PREF_SESSION_COOKIE, cookie);
        editor.commit();
    }

    /** Takes over the session of [serverName]'s own scope when this one has none. */
    public final void adoptSession(String serverName) {
        String cookie = prefs.getString(DEFAULT_PREF_SESSION_COOKIE + "_" + serverScope(serverName), "");
        if (getSessionCookie().isEmpty() && !cookie.isEmpty()) putSessionCookie(cookie);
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
     * Get session cookie to headers if exists.
     */
    public final String getSessionCookie() {
        return prefs.getString(PREF_SESSION_COOKIE, "");
    }
}
