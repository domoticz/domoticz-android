package nl.hnogames.domoticzapi;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

import java.util.HashSet;
import java.util.Set;

public class TimerActiveUrlTest {
    private static final String BASE = "/json.htm?type=command&param=";

    @Test
    public void switchTimers() {
        assertEquals(DomoticzValues.Json.Url.Request.ENABLE_TIMER, Domoticz.timerActiveRequest(false, true));
        assertEquals(DomoticzValues.Json.Url.Request.DISABLE_TIMER, Domoticz.timerActiveRequest(false, false));
    }

    @Test
    public void sceneTimers() {
        assertEquals(DomoticzValues.Json.Url.Request.ENABLE_SCENE_TIMER, Domoticz.timerActiveRequest(true, true));
        assertEquals(DomoticzValues.Json.Url.Request.DISABLE_SCENE_TIMER, Domoticz.timerActiveRequest(true, false));
    }

    @Test
    public void pathsEndWithTheIdxParameter() {
        assertEquals(BASE + "enabletimer&idx=", DomoticzValues.Url.Category.ENABLE_TIMER);
        assertEquals(BASE + "disabletimer&idx=", DomoticzValues.Url.Category.DISABLE_TIMER);
        assertEquals(BASE + "enablescenetimer&idx=", DomoticzValues.Url.Category.ENABLE_SCENE_TIMER);
        assertEquals(BASE + "disablescenetimer&idx=", DomoticzValues.Url.Category.DISABLE_SCENE_TIMER);
    }

    @Test
    public void requestCodesAreDistinctFromTheTimerListCodes() {
        Set<Integer> codes = new HashSet<>();
        for (boolean scene : new boolean[]{false, true}) {
            for (boolean active : new boolean[]{false, true}) {
                codes.add(Domoticz.timerActiveRequest(scene, active));
            }
        }
        assertEquals(4, codes.size());
        assertNotEquals(DomoticzValues.Json.Url.Request.SWITCHTIMER, Domoticz.timerActiveRequest(false, true));
        assertNotEquals(DomoticzValues.Json.Url.Request.SCENETIMER, Domoticz.timerActiveRequest(true, true));
    }

    @Test
    public void eachCodeMapsToItsPath() {
        assertEquals(BASE + "enabletimer&idx=", DomoticzUrls.timerActivePath(DomoticzValues.Json.Url.Request.ENABLE_TIMER));
        assertEquals(BASE + "disabletimer&idx=", DomoticzUrls.timerActivePath(DomoticzValues.Json.Url.Request.DISABLE_TIMER));
        assertEquals(BASE + "enablescenetimer&idx=", DomoticzUrls.timerActivePath(DomoticzValues.Json.Url.Request.ENABLE_SCENE_TIMER));
        assertEquals(BASE + "disablescenetimer&idx=", DomoticzUrls.timerActivePath(DomoticzValues.Json.Url.Request.DISABLE_SCENE_TIMER));
        assertNull(DomoticzUrls.timerActivePath(DomoticzValues.Json.Url.Request.SWITCHTIMER));
    }
}
