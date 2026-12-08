package nl.hnogames.domoticzapi;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;

import org.junit.Test;

public class DomoticzIconsTest {

    private static DomoticzIcons.DeviceIcon icon(String imgType, String type, String switchType) {
        return DomoticzIcons.getDeviceIcon(imgType, type, switchType, true, false, null);
    }

    @Test
    public void blindsPair() {
        DomoticzIcons.DeviceIcon i = icon("Blinds", "Light/Switch", "Blinds");
        assertEquals(R.drawable.dz_blinds_fill, i.onRes);
        assertEquals(R.drawable.dz_blinds_closed, i.offRes);
    }

    @Test
    public void blindsPercentageUsesRollerShades() {
        DomoticzIcons.DeviceIcon i = icon("Blinds", "Light/Switch", "Blinds Percentage");
        assertEquals(R.drawable.dz_roller_shades_fill, i.onRes);
        assertEquals(R.drawable.dz_roller_shades_closed, i.offRes);
    }

    @Test
    public void doorPair() {
        DomoticzIcons.DeviceIcon i = icon("Door", "Light/Switch", "Door Contact");
        assertEquals(R.drawable.dz_door_open_fill, i.onRes);
        assertEquals(R.drawable.dz_door_front, i.offRes);
    }

    @Test
    public void lockPairForDoorLockSwitchTypes() {
        for (String switchType : new String[]{"Door Lock", "Door Lock Inverted"}) {
            DomoticzIcons.DeviceIcon i = icon("Door", "Light/Switch", switchType);
            assertEquals(R.drawable.dz_lock_fill, i.onRes);
            assertEquals(R.drawable.dz_lock_open, i.offRes);
        }
    }

    @Test
    public void motionPair() {
        DomoticzIcons.DeviceIcon i = icon("Motion", "Light/Switch", "Motion Sensor");
        assertEquals(R.drawable.dz_motion_sensor_active_fill, i.onRes);
        assertEquals(R.drawable.dz_motion_sensor_idle, i.offRes);
    }

    @Test
    public void lightbulbPairIsFilledAndOutlined() {
        DomoticzIcons.DeviceIcon i = icon("lightbulb", "Light/Switch", "On/Off");
        assertEquals(R.drawable.dz_lightbulb_fill, i.onRes);
        assertEquals(R.drawable.dz_lightbulb, i.offRes);
        assertEquals(i.onRes, i.forState(true));
        assertEquals(i.offRes, i.forState(false));
    }

    @Test
    public void duskSensorUsesTwilightPair() {
        DomoticzIcons.DeviceIcon i = icon("lightbulb", "Light/Switch", "Dusk Sensor");
        assertEquals(R.drawable.dz_wb_twilight_fill, i.onRes);
        assertEquals(R.drawable.dz_bedtime, i.offRes);
    }

    @Test
    public void customImageOverridesStandardIcon() {
        DomoticzIcons.DeviceIcon i = DomoticzIcons.getDeviceIcon("lightbulb", "Light/Switch", "On/Off", false, true, "TV");
        assertEquals(R.drawable.dz_tv_fill, i.onRes);
        assertEquals(R.drawable.dz_tv_off, i.offRes);
    }

    @Test
    public void customImageIgnoredWhenNotEnabledOrUnknown() {
        DomoticzIcons.DeviceIcon disabled = DomoticzIcons.getDeviceIcon("lightbulb", "Light/Switch", "On/Off", true, false, "TV");
        assertEquals(R.drawable.dz_lightbulb_fill, disabled.onRes);
        DomoticzIcons.DeviceIcon unknown = DomoticzIcons.getDeviceIcon("lightbulb", "Light/Switch", "On/Off", true, true, "NoSuchImage");
        assertEquals(R.drawable.dz_lightbulb_fill, unknown.onRes);
    }

    @Test
    public void robotVacuumCustomImage() {
        DomoticzIcons.DeviceIcon i = DomoticzIcons.getDeviceIcon("", "", "", true, true, "my-robot-vacuum");
        assertEquals(R.drawable.dz_vacuum_fill, i.onRes);
    }

    @Test
    public void unknownTypeFallsBackToCategory() {
        DomoticzIcons.DeviceIcon i = icon("somethingNew", "General", "");
        assertEquals(R.drawable.dz_category_fill, i.onRes);
        assertEquals(R.drawable.dz_category, i.offRes);
        assertNotEquals(i.onRes, i.offRes);
    }

    @Test
    public void nullsDoNotThrow() {
        DomoticzIcons.DeviceIcon i = DomoticzIcons.getDeviceIcon(null, null, null, false, true, null);
        assertEquals(R.drawable.dz_category_fill, i.onRes);
    }

    @Test
    public void getDrawableIconReturnsFilledVariant() {
        assertEquals(R.drawable.dz_lightbulb_fill, DomoticzIcons.getDrawableIcon("lightbulb", "Light/Switch", "On/Off", false));
        assertEquals(R.drawable.dz_tv_fill, DomoticzIcons.getDrawableIcon("lightbulb", "Light/Switch", "On/Off", false, true, "TV"));
    }

    @Test
    public void switchTypeDrivesLockDuskAndPercentageBlinds() {
        // Callers must pass the device's switch type (not its sub type) for these to match.
        assertEquals(R.drawable.dz_lock_fill, icon("Door", "Light/Switch", "Door Lock").onRes);
        assertEquals(R.drawable.dz_door_open_fill, icon("Door", "Light/Switch", "Switch").onRes);
        assertEquals(R.drawable.dz_roller_shades_fill, icon("Blinds", "Light/Switch", "Blinds Percentage").onRes);
    }

    @Test
    public void securityArmedFromStatusText() {
        assertEquals(true, nl.hnogames.domoticzapi.Containers.DevicesInfo.isSecurityArmed("Arm Home"));
        assertEquals(true, nl.hnogames.domoticzapi.Containers.DevicesInfo.isSecurityArmed("Arm Away"));
        assertEquals(true, nl.hnogames.domoticzapi.Containers.DevicesInfo.isSecurityArmed("Armed Away"));
        assertEquals(false, nl.hnogames.domoticzapi.Containers.DevicesInfo.isSecurityArmed("Normal"));
        assertEquals(false, nl.hnogames.domoticzapi.Containers.DevicesInfo.isSecurityArmed("Disarm"));
        assertEquals(false, nl.hnogames.domoticzapi.Containers.DevicesInfo.isSecurityArmed(null));
    }
}
