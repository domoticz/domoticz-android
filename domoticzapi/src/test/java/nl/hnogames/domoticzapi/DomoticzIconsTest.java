package nl.hnogames.domoticzapi;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;

import org.junit.Test;

public class DomoticzIconsTest {

    private static DomoticzIcons.DeviceIcon icon(String imgType, String type, String switchType) {
        return DomoticzIcons.getDeviceIcon(imgType, type, switchType, null, true, false, null);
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
        DomoticzIcons.DeviceIcon i = DomoticzIcons.getDeviceIcon("lightbulb", "Light/Switch", "On/Off", null, false, true, "TV");
        assertEquals(R.drawable.dz_tv_fill, i.onRes);
        assertEquals(R.drawable.dz_tv_off, i.offRes);
    }

    @Test
    public void customImageIgnoredWhenNotEnabledOrUnknown() {
        DomoticzIcons.DeviceIcon disabled = DomoticzIcons.getDeviceIcon("lightbulb", "Light/Switch", "On/Off", null, true, false, "TV");
        assertEquals(R.drawable.dz_lightbulb_fill, disabled.onRes);
        DomoticzIcons.DeviceIcon unknown = DomoticzIcons.getDeviceIcon("lightbulb", "Light/Switch", "On/Off", null, true, true, "NoSuchImage");
        assertEquals(R.drawable.dz_lightbulb_fill, unknown.onRes);
    }

    @Test
    public void robotVacuumCustomImage() {
        DomoticzIcons.DeviceIcon i = DomoticzIcons.getDeviceIcon("", "", "", null, true, true, "my-robot-vacuum");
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
        DomoticzIcons.DeviceIcon i = DomoticzIcons.getDeviceIcon(null, null, null, null, false, true, null);
        assertEquals(R.drawable.dz_category_fill, i.onRes);
    }

    @Test
    @SuppressWarnings("deprecation")
    public void getDrawableIconReturnsFilledVariant() {
        assertEquals(R.drawable.dz_lightbulb_fill, DomoticzIcons.getDrawableIcon("lightbulb", "Light/Switch", "On/Off", false));
        assertEquals(R.drawable.dz_tv_fill, DomoticzIcons.getDrawableIcon("lightbulb", "Light/Switch", "On/Off", false, true, "TV"));
    }

    private static nl.hnogames.domoticzapi.Containers.DevicesInfo device(String type, String subType, String switchType,
                                                                          String status, String image, int customImage, String typeImg) throws Exception {
        org.json.JSONObject o = new org.json.JSONObject();
        o.put("idx", "1");
        o.put("Name", "Test");
        o.put("Type", type);
        o.put("SubType", subType);
        o.put("SwitchType", switchType);
        o.put("Status", status);
        o.put("Data", status);
        o.put("Image", image);
        o.put("CustomImage", customImage);
        o.put("TypeImg", typeImg);
        return new nl.hnogames.domoticzapi.Containers.DevicesInfo(o);
    }

    @Test
    public void p1GasMeterShowsGasIcon() throws Exception {
        // Domoticz reports the P1 gas meter with SubType "Gas" (it may also report SwitchType "Gas"). The fixture
        // deliberately uses a SwitchType other than Gas, to prove that detection uses SubType.
        DomoticzIcons.DeviceIcon i = DomoticzIcons.getDeviceIcon(device("P1 Smart Meter", "Gas", "Energy", "", "Counter", 0, "counter"));
        assertEquals(R.drawable.dz_gas_meter_fill, i.onRes);
        assertEquals(R.drawable.dz_gas_meter, i.offRes);
    }

    @Test
    public void deviceOverloadWithUseCustomChoosesCustomImage() throws Exception {
        nl.hnogames.domoticzapi.Containers.DevicesInfo d = device("Light/Switch", "Switch", "On/Off", "On", "TV", 1, "lightbulb");
        assertEquals(R.drawable.dz_tv_fill, DomoticzIcons.getDeviceIcon(d, true).onRes);
        assertEquals(R.drawable.dz_lightbulb_fill, DomoticzIcons.getDeviceIcon(d, false).onRes);
        assertEquals(DomoticzIcons.getDeviceIcon(d).onRes, DomoticzIcons.getDeviceIcon(d, d.getUseCustomImage()).onRes);

        nl.hnogames.domoticzapi.Containers.DevicesInfo gas = device("P1 Smart Meter", "Gas", "Energy", "", "Counter", 1, "counter");
        DomoticzIcons.DeviceIcon g = DomoticzIcons.getDeviceIcon(gas, false);
        assertEquals(R.drawable.dz_gas_meter_fill, g.onRes);
        assertEquals(R.drawable.dz_gas_meter, g.offRes);
    }

    @Test
    public void p1ElectricMeterShowsElectricIcon() throws Exception {
        DomoticzIcons.DeviceIcon i = DomoticzIcons.getDeviceIcon(device("P1 Smart Meter", "Energy", "Energy", "", "Counter", 0, "counter"));
        assertEquals(R.drawable.dz_electric_meter_fill, i.onRes);
        assertEquals(R.drawable.dz_electric_meter, i.offRes);
    }

    @Test
    public void subTypeOverloadUsesSubTypeForGasAndSwitchTypeForLock() {
        assertEquals(R.drawable.dz_gas_meter_fill, DomoticzIcons.getDeviceIcon("counter", "P1 Smart Meter", "Energy", "Gas", true, false, null).onRes);
        // A "Gas" switch type must not make an electric meter a gas meter.
        assertEquals(R.drawable.dz_electric_meter_fill, DomoticzIcons.getDeviceIcon("counter", "P1 Smart Meter", "Gas", "Energy", true, false, null).onRes);
        assertEquals(R.drawable.dz_lock_fill, DomoticzIcons.getDeviceIcon("Door", "Light/Switch", "Door Lock", "Switch", true, false, null).onRes);
        assertEquals(R.drawable.dz_door_open_fill, DomoticzIcons.getDeviceIcon("Door", "Light/Switch", "Switch", "Door Lock", true, false, null).onRes);
    }

    @Test
    public void deviceHelperReadsSwitchTypeAndCustomImage() throws Exception {
        assertEquals(R.drawable.dz_lock_fill, DomoticzIcons.getDeviceIcon(device("Light/Switch", "Switch", "Door Lock", "Locked", "Door", 0, "door")).onRes);
        assertEquals(R.drawable.dz_roller_shades_fill, DomoticzIcons.getDeviceIcon(device("Light/Switch", "Switch", "Blinds Percentage", "Open", "Blinds", 0, "blinds")).onRes);
        assertEquals(R.drawable.dz_wb_twilight_fill, DomoticzIcons.getDeviceIcon(device("Light/Switch", "Switch", "Dusk Sensor", "On", "Light", 0, "lightbulb")).onRes);
        assertEquals(R.drawable.dz_tv_fill, DomoticzIcons.getDeviceIcon(device("Light/Switch", "Switch", "On/Off", "On", "TV", 1, "lightbulb")).onRes);
    }

    @Test
    public void securityArmedFromStatusText() throws Exception {
        assertEquals(true, nl.hnogames.domoticzapi.Containers.DevicesInfo.isSecurityArmed("Arm Home"));
        assertEquals(true, nl.hnogames.domoticzapi.Containers.DevicesInfo.isSecurityArmed("Arm Away"));
        assertEquals(true, nl.hnogames.domoticzapi.Containers.DevicesInfo.isSecurityArmed("Armed Away"));
        assertEquals(false, nl.hnogames.domoticzapi.Containers.DevicesInfo.isSecurityArmed("Normal"));
        assertEquals(false, nl.hnogames.domoticzapi.Containers.DevicesInfo.isSecurityArmed("Disarm"));
        assertEquals(false, nl.hnogames.domoticzapi.Containers.DevicesInfo.isSecurityArmed(null));
        assertEquals(true, device("Security", "Domoticz Security Panel", "", "Arm Home", "", 0, "security").isSecurityArmed());
        assertEquals(false, device("Security", "Domoticz Security Panel", "", "Normal", "", 0, "security").isSecurityArmed());
    }
}
