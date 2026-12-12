package nl.hnogames.domoticzapi;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import org.json.JSONObject;
import org.junit.Test;

import nl.hnogames.domoticzapi.Containers.SceneInfo;

public class SceneInfoTest {
    @Test
    public void aSceneWithoutTimersAndProtectedIsNotProtectedAndHasNoTimers() throws Exception {
        SceneInfo s = new SceneInfo(new JSONObject("{\"idx\":\"7\",\"Name\":\"Kitchen\",\"Type\":\"Group\",\"Status\":\"Off\"}"));
        assertFalse(s.isProtected());
        assertFalse(s.hasTimers());
        assertEquals(7, s.getIdx());
    }
}
