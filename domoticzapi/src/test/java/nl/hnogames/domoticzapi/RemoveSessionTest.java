package nl.hnogames.domoticzapi;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.util.Arrays;
import java.util.HashSet;

import nl.hnogames.domoticzapi.Utils.SessionUtil;

public class RemoveSessionTest {
    private static FakePrefs sessions() {
        FakePrefs prefs = new FakePrefs();
        for (String key : Arrays.asList("SID", "CookieExpire", "SID_home", "SID_setup_test_1",
                "CookieExpire_setup_test_1", "CookieExpire_setup_test_2"))
            prefs.map.put(key, "x");
        return prefs;
    }

    @Test
    public void removesOnlyThatScope() {
        FakePrefs prefs = sessions();
        SessionUtil.removeSession(prefs, "setup_test_1");
        assertEquals(new HashSet<>(Arrays.asList("SID", "CookieExpire", "SID_home", "CookieExpire_setup_test_2")),
                prefs.map.keySet());
    }

    @Test
    public void removesEveryScopeWithThePrefix() {
        FakePrefs prefs = sessions();
        SessionUtil.removeSessions(prefs, "setup_test");
        assertEquals(new HashSet<>(Arrays.asList("SID", "CookieExpire", "SID_home")), prefs.map.keySet());
    }
}
