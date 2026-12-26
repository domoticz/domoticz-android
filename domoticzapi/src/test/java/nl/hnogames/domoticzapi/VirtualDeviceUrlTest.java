package nl.hnogames.domoticzapi;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import org.junit.Test;

/** The requests which change how a new device is listed. */
public class VirtualDeviceUrlTest {
    /** Domoticz deletes a device which is told used=false by setused, and keeps it with setdevused. */
    @Test
    public void onlySetdevusedSaysNotUsed() {
        assertEquals("/json.htm?type=command&param=setdevused&idx=7&used=false",
                DomoticzValues.Url.System.DEVICE_UNUSED + Domoticz.deviceUnusedQuery(7));
        String icon = DomoticzValues.Url.Device.SET_USED_CMD + Domoticz.deviceIconQuery(7, "a&used=false", 30);
        assertFalse(icon.contains("used=false"));
        assertEquals("/json.htm?type=command&param=setused&idx=7&used=true&name=a%26used%3Dfalse&customimage=30", icon);
    }
}
