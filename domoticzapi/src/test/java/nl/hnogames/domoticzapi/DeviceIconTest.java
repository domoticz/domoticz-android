package nl.hnogames.domoticzapi;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;

import org.junit.Test;

public class DeviceIconTest {
    @Test
    public void equalResourcePairsAreEqual() {
        DomoticzIcons.DeviceIcon a = new DomoticzIcons.DeviceIcon(1, 2);
        DomoticzIcons.DeviceIcon b = new DomoticzIcons.DeviceIcon(1, 2);
        assertEquals(a, b);
        assertEquals(a.hashCode(), b.hashCode());
    }

    @Test
    public void differentResourcePairsAreNotEqual() {
        DomoticzIcons.DeviceIcon a = new DomoticzIcons.DeviceIcon(1, 2);
        assertNotEquals(a, new DomoticzIcons.DeviceIcon(2, 1));
        assertNotEquals(a, new DomoticzIcons.DeviceIcon(1, 3));
        assertNotEquals(a, null);
        assertNotEquals(a, "x");
    }
}
