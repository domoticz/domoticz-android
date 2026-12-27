package nl.hnogames.domoticzapi;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.json.JSONObject;
import org.junit.Test;

import nl.hnogames.domoticzapi.Containers.ConfigInfo;

public class ConfigInfoTest {
    private static ConfigInfo config(double latitude) throws Exception {
        return new ConfigInfo(new JSONObject().put("Latitude", latitude).put("Longitude", 4.56789));
    }

    @Test
    public void textHasNoCoordinatesAlsoWithoutUsers() throws Exception {
        String text = config(52.12345).toString();
        assertFalse(text.contains("52.12345"));
        assertFalse(text.contains("4.56789"));
    }

    @Test
    public void anotherLocationIsStillSeen() throws Exception {
        assertTrue(config(52.12345).hasSameLocation(config(52.12345)));
        assertFalse(config(52.12345).hasSameLocation(config(51)));
    }
}
