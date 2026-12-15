package nl.hnogames.domoticzapi;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.json.JSONObject;
import org.junit.Test;

import nl.hnogames.domoticzapi.Utils.DomoticzStatusException;

public class DomoticzStatusExceptionTest {
    @Test
    public void errInAnyCaseIsAnError() throws Exception {
        assertTrue(DomoticzStatusException.isError(new JSONObject("{\"status\":\"ERR\"}")));
        assertTrue(DomoticzStatusException.isError(new JSONObject("{\"status\":\"err\"}")));
    }

    @Test
    public void okMissingAndNullAreNotErrors() throws Exception {
        assertFalse(DomoticzStatusException.isError(new JSONObject("{\"status\":\"OK\"}")));
        assertFalse(DomoticzStatusException.isError(new JSONObject("{}")));
        assertFalse(DomoticzStatusException.isError(null));
        assertNull(DomoticzStatusException.check(new JSONObject("{\"status\":\"OK\"}"), "X"));
    }

    @Test
    public void checkNamesTheCommand() throws Exception {
        DomoticzStatusException e = DomoticzStatusException.check(new JSONObject("{\"status\":\"ERR\"}"), "GetEnergyBalance");
        assertNotNull(e);
        assertEquals("GetEnergyBalance returned status ERR", e.getMessage());
    }
}
