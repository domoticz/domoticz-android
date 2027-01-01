
package nl.hnogames.domoticzapi.Utils;

import android.content.Context;
import android.content.SharedPreferences;
import android.preference.PreferenceManager;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class SessionUtil {
    private static final String SET_COOKIE_KEY = "Set-Cookie";
    private static final String SECOND_FACTOR_KEY = "TFA_";
    private static final String SECOND_FACTOR_NOTIFIED_KEY = "TFA_NOTIFIED_";
    private static final String SECOND_FACTOR_AT_KEY = "TFA_AT_";
    /** How long "waits for a code" is believed: after that one login without a code is tried again. */
    static final long NEEDED_LASTS_MILLIS = 6 * 60 * 60 * 1000L;
    private static final Object COOKIE_LOCK = new Object();
    /** How often the cookie of a key was stored, cleared or removed. Guarded by COOKIE_LOCK, as is PENDING. */
    private static final Map<String, Long> GENERATIONS = new HashMap<>();
    /** The cookie of the newest put of a key, while it is still being sealed. */
    private static final Map<String, String> PENDING = new HashMap<>();

    /** Runs [work] while no session cookie is stored or cleared. See {@link ServerUtil#locked} for the order. */
    public static <T> T locked(ServerUtil.Locked<T> work) {
        synchronized (COOKIE_LOCK) {
            return work.run();
        }
    }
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
        this(PreferenceManager.getDefaultSharedPreferences(mContext), scope);
    }

    /** Reads and writes the given preferences; a null [scope] is the unscoped session of the active server. */
    public SessionUtil(SharedPreferences preferences, String scope) {
        String suffix = scope == null ? "" : "_" + scope;
        PREF_SESSION_COOKIE = DEFAULT_PREF_SESSION_COOKIE + suffix;
        COOKIE_EXPIRE_KEY = DEFAULT_COOKIE_EXPIRE_KEY + suffix;
        prefs = preferences;
        editor = prefs.edit();
    }

    /** Which stored session this is. */
    public final String sessionKey() {
        return PREF_SESSION_COOKIE;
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
        synchronized (COOKIE_LOCK) {
            SharedPreferences.Editor editor = prefs.edit();
            for (String key : sessionKeys(scope))
                editor.remove(key);
            supersede(sessionKeys(scope));
            editor.apply();
        }
    }

    /** The preference keys which hold the session of [scope]; null for the unscoped one of the active server. */
    public static List<String> sessionKeys(String scope) {
        if (scope == null)
            return Arrays.asList(DEFAULT_PREF_SESSION_COOKIE, DEFAULT_COOKIE_EXPIRE_KEY);
        return Arrays.asList(DEFAULT_PREF_SESSION_COOKIE + "_" + scope, DEFAULT_COOKIE_EXPIRE_KEY + "_" + scope,
                SECOND_FACTOR_KEY + scope, SECOND_FACTOR_NOTIFIED_KEY + scope, SECOND_FACTOR_AT_KEY + scope);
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
        String scope = serverScope(serverName);
        String stored = prefs.getString(SECOND_FACTOR_KEY + scope, null);
        for (TwoFactor.State state : TwoFactor.State.values())
            if (state.name().equals(stored))
                return state == TwoFactor.State.NEEDED && neededExpired(scope) ? TwoFactor.State.NONE : state;
        return TwoFactor.State.NONE;
    }

    private boolean neededExpired(String scope) {
        long since;
        try {
            since = Long.parseLong(prefs.getString(SECOND_FACTOR_AT_KEY + scope, "0"));
        } catch (NumberFormatException e) {
            return true;
        }
        // either way, so that a clock which was set back cannot keep it for ever
        return Math.abs(System.currentTimeMillis() - since) > NEEDED_LASTS_MILLIS;
    }

    /** Whether the server was last seen waiting for a code, or a notice about it may still be shown. */
    public final boolean isSignInAwaited(String serverName) {
        String scope = serverScope(serverName);
        return TwoFactor.State.NEEDED.name().equals(prefs.getString(SECOND_FACTOR_KEY + scope, null))
                || prefs.getBoolean(SECOND_FACTOR_NOTIFIED_KEY + scope, false);
    }

    public final void setSecondFactor(String serverName, TwoFactor.State state) {
        String scope = serverScope(serverName);
        if (state == TwoFactor.State.NONE) editor.remove(SECOND_FACTOR_KEY + scope);
        else editor.putString(SECOND_FACTOR_KEY + scope, state.name());
        if (state == TwoFactor.State.NEEDED)
            editor.putString(SECOND_FACTOR_AT_KEY + scope, Long.toString(System.currentTimeMillis()));
        else {
            editor.remove(SECOND_FACTOR_AT_KEY + scope);
            editor.remove(SECOND_FACTOR_NOTIFIED_KEY + scope);
        }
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

    /** Stores [cookie] sealed, or in clear text while the phone cannot seal it. */
    public final void putSessionCookie(String cookie) {
        put(cookie, null);
    }

    /** Nothing is written when the session was stored, cleared or removed again while [cookie] was sealed. */
    private void put(String cookie, String expires) {
        long ticket;
        synchronized (COOKIE_LOCK) {
            ticket = supersede(PREF_SESSION_COOKIE);
            PENDING.put(PREF_SESSION_COOKIE, cookie);
        }
        // sealed outside the lock: the keys can be slow, and a removal must not wait for them
        String stored = sealed(PREF_SESSION_COOKIE, cookie);
        synchronized (COOKIE_LOCK) {
            if (ticket != generation(PREF_SESSION_COOKIE))
                return;
            PENDING.remove(PREF_SESSION_COOKIE);
            editor.putString(PREF_SESSION_COOKIE, stored);
            if (expires != null)
                editor.putString(COOKIE_EXPIRE_KEY, expires);
            editor.commit();
        }
    }

    private static long generation(String key) {
        Long generation = GENERATIONS.get(key);
        return generation == null ? 0 : generation;
    }

    /** What is still being sealed for [key] is not written any more. */
    private static long supersede(String key) {
        long next = generation(key) + 1;
        GENERATIONS.put(key, next);
        PENDING.remove(key);
        return next;
    }

    /** For whoever removes or replaces session [keys] in the preferences himself, under {@link #locked}. */
    public static void supersede(Collection<String> keys) {
        synchronized (COOKIE_LOCK) {
            for (String key : keys)
                if (isCookieKey(key))
                    supersede(key);
        }
    }

    /** [stored] and the keys of the cookies which are not stored yet but may be on their way. */
    static Set<String> withPendingKeys(Collection<String> stored) {
        Set<String> keys = new HashSet<>(stored);
        synchronized (COOKIE_LOCK) {
            keys.addAll(PENDING.keySet());
        }
        return keys;
    }

    /**
     * Seals the cookies which are stored in clear text, and opens the sealed ones so that the first request need not
     * wait for the keys. One which was stored or removed meanwhile is left as it is. Asks the keys, so never on the
     * main thread.
     */
    static void sealStored(SharedPreferences prefs) {
        try {
            for (String key : new ArrayList<>(prefs.getAll().keySet())) {
                if (!isCookieKey(key))
                    continue;
                String stored = prefs.getString(key, "");
                if (isSealed(stored)) {
                    LoginVaults.get().open("cookie:" + key, stored);
                    continue;
                }
                String sealed = sealed(key, stored);
                if (sealed.equals(stored))
                    continue;
                synchronized (COOKIE_LOCK) {
                    if (stored.equals(prefs.getString(key, "")))
                        prefs.edit().putString(key, sealed).commit();
                }
            }
        } catch (Throwable e) {
            // the cookies stay as they are; what it says may quote one: it goes nowhere
        }
    }

    private static boolean isCookieKey(String key) {
        return key.equals(DEFAULT_PREF_SESSION_COOKIE) || key.startsWith(DEFAULT_PREF_SESSION_COOKIE + "_");
    }

    private static boolean isSealed(String stored) {
        return stored.matches("v[0-9]+:.*");
    }

    /** What is stored for [cookie] under [key]; the key is part of the seal, so the text is of no use elsewhere. */
    private static String sealed(String key, String cookie) {
        if (cookie.isEmpty())
            return cookie;
        String sealed = LoginVaults.get().seal("cookie:" + key, new LoginVault.Logins(null, null, cookie));
        return sealed == null ? cookie : sealed;
    }

    /** Takes over the session of [serverName]'s own scope when this one has none. */
    public final void adoptSession(String serverName) {
        String sourceKey = DEFAULT_PREF_SESSION_COOKIE + "_" + serverScope(serverName);
        long ticket;
        String own;
        String source;
        synchronized (COOKIE_LOCK) {
            ticket = generation(PREF_SESSION_COOKIE);
            own = prefs.getString(PREF_SESSION_COOKIE, "");
            source = prefs.getString(sourceKey, "");
        }
        if (!open(PREF_SESSION_COOKIE, own).isEmpty())
            return;
        String cookie = open(sourceKey, source);
        if (cookie.isEmpty())
            return;
        String stored = sealed(PREF_SESSION_COOKIE, cookie);
        synchronized (COOKIE_LOCK) {
            // an old cookie: it takes no ticket of its own, so a put which is under way still wins
            if (ticket == generation(PREF_SESSION_COOKIE) && own.equals(prefs.getString(PREF_SESSION_COOKIE, ""))
                    && source.equals(prefs.getString(sourceKey, ""))) {
                editor.putString(PREF_SESSION_COOKIE, stored);
                editor.commit();
            }
        }
    }

    /** Removes every stored session whose scope starts with [scopePrefix]. */
    public static void removeSessions(SharedPreferences prefs, String scopePrefix) {
        String cookie = DEFAULT_PREF_SESSION_COOKIE + "_";
        String expire = DEFAULT_COOKIE_EXPIRE_KEY + "_";
        for (String key : withPendingKeys(prefs.getAll().keySet())) {
            for (String start : new String[]{cookie, expire}) {
                if (key.startsWith(start + scopePrefix))
                    removeSession(prefs, key.substring(start.length()));
            }
        }
    }

    public final void clearSessionCookie() {
        synchronized (COOKIE_LOCK) {
            supersede(PREF_SESSION_COOKIE);
            writeEmpty();
        }
    }

    private void writeEmpty() {
        editor.putString(PREF_SESSION_COOKIE, "");
        editor.commit();
    }

    /** Clears the session which a refused request sent, unless another one was stored since. */
    public final void clearIfStill(String sent) {
        synchronized (COOKIE_LOCK) {
            if (sent.isEmpty() || !sent.equals(getSessionCookie()))
                return;
            // a newer cookie which is still being sealed was not refused
            String coming = PENDING.get(PREF_SESSION_COOKIE);
            if (coming == null || coming.equals(sent))
                supersede(PREF_SESSION_COOKIE);
            writeEmpty();
        }
    }

    /**
     * Checks the response headers for session cookie and saves it
     * if it finds it.
     *
     * @param headers Response Headers.
     * @return whether they held one
     */
    public final boolean checkSessionCookie(Map<String, String> headers) {
        if (headers.containsKey(SET_COOKIE_KEY) &&
                (headers.get(SET_COOKIE_KEY).startsWith(OLD_SESSION_COOKIE) || headers.get(SET_COOKIE_KEY).startsWith(NEW_SESSION_COOKIE))) {
            String cookie = headers.get(SET_COOKIE_KEY);
            String expires = null;

            if (cookie.length() > 0) {
                String[] splitCookie = cookie.split(";");
                cookie = splitCookie[0];
                for (String s : splitCookie) {
                    if (s.indexOf("Expires") > 0) {
                        String[] splitExpires = s.split("=");
                        expires = splitExpires[1];
                    }
                }
                put(cookie, expires);
                return true;
            }
        }
        return false;
    }

    /**
     * Get session cookie to headers if exists.
     */
    public final String getSessionCookie() {
        return readCookie(PREF_SESSION_COOKIE);
    }

    /** A sealed cookie which cannot be read counts as none; it is left as it is, and the app signs in again. */
    private String readCookie(String key) {
        return open(key, prefs.getString(key, ""));
    }

    private static String open(String key, String stored) {
        if (!isSealed(stored))
            return stored;
        LoginVault.Opened opened = LoginVaults.get().open("cookie:" + key, stored);
        if (opened.status != LoginVault.Status.OPENED || opened.logins.token == null)
            return "";
        return opened.logins.token;
    }
}
