package nl.hnogames.domoticzapi;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import nl.hnogames.domoticzapi.Utils.FakeKeys;
import nl.hnogames.domoticzapi.Utils.LoginMigration;
import nl.hnogames.domoticzapi.Utils.LoginVault;
import nl.hnogames.domoticzapi.Utils.LoginVaults;
import nl.hnogames.domoticzapi.Utils.SessionUtil;
import nl.hnogames.domoticzapi.Utils.TwoFactor;

public class SealedCookieTest {
    private static final String COOKIE = "DMZSID=abc";

    private final FakeKeys keys = new FakeKeys();
    private final FakePrefs prefs = new FakePrefs();

    @Before
    public void vault() {
        restart();
    }

    /** A vault which remembers nothing, as in a new process. */
    private void restart() {
        LoginVaults.use(new LoginVault(keys));
    }

    private String stored(String key) {
        return (String) prefs.map.get(key);
    }

    private void assertSealed(String key, String cookie) {
        assertTrue(stored(key).startsWith("v1:"));
        assertFalse(stored(key).contains(cookie));
        restart();
        assertEquals(cookie, new SessionUtil(prefs, key.equals("SID") ? null : key.substring(4)).getSessionCookie());
    }

    private boolean migrate() {
        return LoginMigration.run(prefs, null);
    }

    @After
    public void reset() {
        LoginVaults.use(null);
    }

    private String seal(String key) {
        String sealed = LoginVaults.get().seal("cookie:" + key, new LoginVault.Logins(null, null, COOKIE));
        prefs.map.put(key, sealed);
        restart();
        return sealed;
    }

    @Test
    public void aSealedCookieIsReadAndCanBeCleared() {
        seal("SID_one");
        SessionUtil session = new SessionUtil(prefs, "one");
        assertEquals(COOKIE, session.getSessionCookie());
        session.clearIfStill(COOKIE);
        assertEquals("", prefs.map.get("SID_one"));
    }

    @Test
    public void aClearCookieIsReadAsItIs() {
        prefs.map.put("SID", COOKIE);
        assertEquals(COOKIE, new SessionUtil(prefs, null).getSessionCookie());
    }

    @Test
    public void anUnreadableCookieCountsAsNoneAndIsKept() {
        String sealed = seal("SID");
        keys.failing = true;
        SessionUtil session = new SessionUtil(prefs, null);
        assertEquals("", session.getSessionCookie());
        session.clearIfStill(COOKIE);
        assertEquals(sealed, prefs.map.get("SID"));
    }

    @Test
    public void anAdoptedSealedCookieIsSealedForItsNewKey() {
        String source = seal("SID_" + SessionUtil.serverScope("Home"));
        new SessionUtil(prefs, null).adoptSession("Home");
        assertNotEquals(source, stored("SID"));
        assertSealed("SID", COOKIE);
    }

    @Test
    public void aCookieIsStoredSealed() {
        new SessionUtil(prefs, null).putSessionCookie(COOKIE);
        assertSealed("SID", COOKIE);

        Map<String, String> headers = new HashMap<>();
        headers.put("Set-Cookie", "DMZSID=new; Path=/");
        assertTrue(new SessionUtil(prefs, "one").checkSessionCookie(headers));
        assertSealed("SID_one", "DMZSID=new");
    }

    @Test
    public void aCookieWhichCannotBeSealedIsStoredInClearText() {
        keys.failing = true;
        SessionUtil session = new SessionUtil(prefs, null);
        session.putSessionCookie(COOKIE);
        assertEquals(COOKIE, stored("SID"));
        assertEquals(COOKIE, session.getSessionCookie());
        migrate();
        assertEquals(COOKIE, stored("SID"));

        // the next start tries again
        keys.failing = false;
        restart();
        migrate();
        assertSealed("SID", COOKIE);
    }

    @Test
    public void storedClearCookiesAreSealedAtStart() {
        String scope = SessionUtil.serverScope("Home");
        prefs.map.put("SID", COOKIE);
        prefs.map.put("SID_" + scope, "SID=other");
        prefs.map.put("SID_empty", "");
        prefs.map.put("CookieExpire", "tomorrow");
        new SessionUtil(prefs, null).setSecondFactor("Home", TwoFactor.State.SESSION);

        // also when the server list cannot be read, so that no login is sealed
        prefs.map.put("remote_servers", "{damaged");
        assertFalse(migrate());

        assertEquals("", stored("SID_empty"));
        assertEquals("tomorrow", stored("CookieExpire"));
        assertEquals(TwoFactor.State.SESSION, new SessionUtil(prefs, null).getSecondFactor("Home"));
        assertSealed("SID", COOKIE);
        assertSealed("SID_" + scope, "SID=other");

        int writes = prefs.writes;
        migrate();
        assertEquals(writes, prefs.writes);
    }

    @Test
    public void aSessionRemovedWhileItIsSealedStaysRemoved() {
        prefs.map.put("SID_one", COOKIE);
        keys.onEncrypt = () -> SessionUtil.removeSession(prefs, "one");
        migrate();
        assertFalse(prefs.map.containsKey("SID_one"));
    }

    @Test
    public void aCookieStoredWhileAnOlderOneIsSealedIsKept() {
        prefs.map.put("SID", COOKIE);
        keys.onEncrypt = () -> prefs.map.put("SID", "SID=newer");
        migrate();
        assertEquals("SID=newer", stored("SID"));
    }

    @Test
    public void aSessionIsNotRemovedWhileTheCookiesAreHeld() throws Exception {
        prefs.map.put("SID_one", COOKIE);
        CountDownLatch done = new CountDownLatch(1);
        SessionUtil.locked(() -> {
            new Thread(() -> {
                SessionUtil.removeSession(prefs, "one");
                done.countDown();
            }).start();
            try {
                assertFalse(done.await(200, TimeUnit.MILLISECONDS));
            } catch (InterruptedException e) {
                throw new AssertionError(e);
            }
            return null;
        });
        assertTrue(done.await(5, TimeUnit.SECONDS));
        assertFalse(prefs.map.containsKey("SID_one"));
    }
}
