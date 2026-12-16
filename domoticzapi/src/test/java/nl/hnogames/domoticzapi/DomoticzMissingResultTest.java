package nl.hnogames.domoticzapi;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.json.JSONException;
import org.junit.Test;

public class DomoticzMissingResultTest {
    @Test
    public void missingResultMemberIsDetected() {
        assertTrue(Domoticz.isMissingResult(new JSONException("No value for result")));
    }

    @Test
    public void otherErrorsAreNot() {
        assertFalse(Domoticz.isMissingResult(new JSONException("No value for status")));
        assertFalse(Domoticz.isMissingResult(new JSONException("Value x of type java.lang.String cannot be converted")));
        assertFalse(Domoticz.isMissingResult(new JSONException((String) null)));
        assertFalse(Domoticz.isMissingResult(new Exception("No value for result")));
        assertFalse(Domoticz.isMissingResult(null));
    }
}
