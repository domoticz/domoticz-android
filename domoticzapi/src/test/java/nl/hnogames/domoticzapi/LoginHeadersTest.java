package nl.hnogames.domoticzapi;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import nl.hnogames.domoticzapi.Utils.LoginHeaders;

import org.junit.Test;

import java.util.Base64;
import java.util.HashMap;
import java.util.Map;

public class LoginHeadersTest {
    private static final LoginHeaders.Encoder ENCODER = bytes -> Base64.getEncoder().encodeToString(bytes);

    private final LoginHeaders password = LoginHeaders.password("me", "secret");
    private final LoginHeaders token = LoginHeaders.token("abc");

    private static Map<String, String> map(String... pairs) {
        Map<String, String> map = new HashMap<>();
        for (int i = 0; i < pairs.length; i += 2) map.put(pairs[i], pairs[i + 1]);
        return map;
    }

    @Test
    public void aPasswordLoginSendsTheCookieAndBasicWhenAsked() {
        assertEquals(map(), password.addTo(null, "", false, ENCODER));
        assertEquals(map("Cookie", "SID=1"), password.addTo(map(), "SID=1", false, ENCODER));
        assertEquals(map("Cookie", "SID=1; a=b", "Authorization", "Basic bWU6c2VjcmV0"),
                password.addTo(map("Cookie", "a=b"), "SID=1", true, ENCODER));
        assertEquals(map(), LoginHeaders.password("", "secret").addTo(null, "", true, ENCODER));
        assertTrue(password.usesCookie() && password.mayLogIn() && password.sendsBasic(true));
        assertFalse(password.sendsBasic(false));
        assertTrue(password.mayRetryWithBasic(false));
        assertFalse(password.mayRetryWithBasic(true));
    }

    @Test
    public void aTokenLoginSendsTheTokenOnlyAndNeverFallsBack() {
        assertEquals(map("Authorization", "Bearer abc"), token.addTo(null, "SID=1", true, ENCODER));
        assertFalse(token.usesCookie() || token.mayLogIn() || token.sendsBasic(true));
        assertFalse(token.mayRetryWithBasic(false));
    }

    @Test
    public void theTextHoldsNoSecret() {
        assertEquals("LoginHeaders(password)", password.toString());
        assertEquals("LoginHeaders(token)", token.toString());
    }

    @Test
    public void anUnreadableLoginSendsTheCookieAndNeverBasic() {
        LoginHeaders login = LoginHeaders.password("user", "").withoutBasic();
        Map<String, String> headers = login.addTo(null, "SID=1", true, bytes -> "encoded");
        assertEquals("SID=1", headers.get("Cookie"));
        assertNull(headers.get("Authorization"));
        assertFalse(login.sendsBasic(true));
        assertFalse(login.mayRetryWithBasic(false));
        assertTrue(login.usesCookie());
        assertTrue(login.mayLogIn());
    }
}
