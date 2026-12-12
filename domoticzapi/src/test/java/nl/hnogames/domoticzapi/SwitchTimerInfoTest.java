package nl.hnogames.domoticzapi;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.json.JSONObject;
import org.junit.Test;

import nl.hnogames.domoticzapi.Containers.SwitchTimerInfo;

public class SwitchTimerInfoTest {
    @Test
    public void activeAndTimeAreSeparate() throws Exception {
        SwitchTimerInfo t = new SwitchTimerInfo(new JSONObject("{\"idx\":\"3\",\"Active\":\"true\",\"Time\":\"07:30\"}"));
        assertEquals("true", t.getActive());
        assertEquals("07:30", t.getTime());
        assertTrue(t.isActive());
        assertEquals(3, t.getIdx());
    }

    @Test
    public void falseMeansInactive() throws Exception {
        SwitchTimerInfo t = new SwitchTimerInfo(new JSONObject("{\"idx\":3,\"Active\":\"false\",\"Time\":\"07:30\"}"));
        assertFalse(t.isActive());
        assertTrue(new SwitchTimerInfo(new JSONObject("{\"idx\":3,\"Active\":\"TRUE\"}")).isActive());
    }

    @Test
    public void levelColorAndPersistentAreParsed() throws Exception {
        JSONObject o = new JSONObject();
        o.put("idx", "1");
        o.put("Level", 40);
        o.put("Color", "{\"m\":3}");
        o.put("Persistent", "true");
        o.put("Cmd", 1);
        SwitchTimerInfo t = new SwitchTimerInfo(o);
        assertEquals(40, t.getLevel());
        assertEquals("{\"m\":3}", t.getColor());
        assertTrue(t.hasPersistent());
        assertTrue(t.getPersistent());
        assertEquals(1, t.getCmd());
    }

    @Test
    public void randomnessAcceptsBooleanAndString() throws Exception {
        assertTrue(new SwitchTimerInfo(new JSONObject("{\"idx\":1,\"Randomness\":true}")).getRandomness());
        assertTrue(new SwitchTimerInfo(new JSONObject("{\"idx\":1,\"Randomness\":\"true\"}")).getRandomness());
        assertFalse(new SwitchTimerInfo(new JSONObject("{\"idx\":1,\"Randomness\":\"false\"}")).getRandomness());
    }

    @Test
    public void persistentAsBoolean() throws Exception {
        SwitchTimerInfo t = new SwitchTimerInfo(new JSONObject("{\"idx\":1,\"Persistent\":false}"));
        assertTrue(t.hasPersistent());
        assertFalse(t.getPersistent());
    }

    @Test
    public void missingFieldsDoNotThrow() throws Exception {
        SwitchTimerInfo t = new SwitchTimerInfo(new JSONObject("{\"idx\":9}"));
        assertNull(t.getActive());
        assertNull(t.getTime());
        assertNull(t.getColor());
        assertFalse(t.isActive());
        assertFalse(t.hasPersistent());
        assertFalse(t.getRandomness());
        assertEquals(0, t.getLevel());
        assertEquals(0, t.getMonth());
        assertEquals(0, t.getMonthDay());
        assertEquals(0, t.getOccurence());
        assertNull(t.getDate());
    }
}
