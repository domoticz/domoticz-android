package nl.hnogames.domoticzapi;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.json.JSONObject;
import org.junit.Test;

import nl.hnogames.domoticzapi.Containers.SwitchLogInfo;

public class SwitchLogInfoTest {
    @Test
    public void userIsParsed() throws Exception {
        SwitchLogInfo l = new SwitchLogInfo(new JSONObject("{\"idx\":\"5\",\"Date\":\"2026-01-01 10:00:00\",\"Data\":\"On\",\"User\":\"admin\",\"Color\":\"{}\"}"));
        assertEquals("admin", l.getUser());
        assertEquals("On", l.getData());
        assertEquals("{}", l.getColor());
    }

    @Test
    public void rowWithoutUserHasEmptyUser() throws Exception {
        SwitchLogInfo l = new SwitchLogInfo(new JSONObject("{\"idx\":5,\"Data\":\"Off\"}"));
        assertEquals("", l.getUser());
        assertNull(l.getColor());
    }
}
