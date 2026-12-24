package nl.hnogames.domoticzapi;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class UrlSchemeTest {
    @Test
    public void onlyASchemeMakesAnAddressInvalid() {
        assertTrue(Domoticz.hasScheme("http://host"));
        assertTrue(Domoticz.hasScheme("HTTPS://host"));
        assertFalse(Domoticz.hasScheme("httpserver.lan"));
        assertFalse(Domoticz.hasScheme("https-box"));
        assertFalse(Domoticz.hasScheme("http"));
    }
}
