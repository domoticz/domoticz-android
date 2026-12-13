package nl.hnogames.domoticzapi;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import org.json.JSONObject;
import org.junit.Test;

public class DomoticzResultErrorTest {
    @Test
    public void errStatusIsAnError() throws Exception {
        assertNotNull(Domoticz.resultError(new JSONObject("{\"status\":\"ERR\"}")));
        assertNotNull(Domoticz.resultError(new JSONObject("{\"status\":\"err\"}")));
    }

    @Test
    public void errorCarriesTheMessage() throws Exception {
        assertEquals("Domoticz returned ERR: nope", Domoticz.resultError(new JSONObject("{\"status\":\"ERR\",\"message\":\"nope\"}")).getMessage());
        assertEquals("Domoticz returned ERR", Domoticz.resultError(new JSONObject("{\"status\":\"ERR\"}")).getMessage());
    }

    @Test
    public void okOrMissingStatusIsNoError() throws Exception {
        assertNull(Domoticz.resultError(new JSONObject("{\"status\":\"OK\",\"result\":[]}")));
        assertNull(Domoticz.resultError(new JSONObject("{\"result\":[]}")));
    }
}
