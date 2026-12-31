package nl.hnogames.domoticzapi;

import static org.junit.Assert.assertEquals;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import nl.hnogames.domoticzapi.Utils.FakeKeys;
import nl.hnogames.domoticzapi.Utils.LoginVault;
import nl.hnogames.domoticzapi.Utils.LoginVaults;
import nl.hnogames.domoticzapi.Utils.SessionUtil;

public class SealedCookieTest {
    private static final String COOKIE = "DMZSID=abc";

    private final FakeKeys keys = new FakeKeys();
    private final FakePrefs prefs = new FakePrefs();

    @Before
    public void vault() {
        LoginVaults.use(new LoginVault(keys));
    }

    @After
    public void reset() {
        LoginVaults.use(null);
    }

    private String seal(String key) {
        String sealed = LoginVaults.get().seal("cookie:" + key, new LoginVault.Logins(null, null, COOKIE));
        prefs.map.put(key, sealed);
        LoginVaults.use(new LoginVault(keys));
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
    public void anAdoptedSealedCookieIsStoredForItsNewKey() {
        seal("SID_" + SessionUtil.serverScope("Home"));
        SessionUtil session = new SessionUtil(prefs, null);
        session.adoptSession("Home");
        assertEquals(COOKIE, prefs.map.get("SID"));
    }
}
