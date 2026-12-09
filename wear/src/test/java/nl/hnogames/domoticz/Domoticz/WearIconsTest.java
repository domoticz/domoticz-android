package nl.hnogames.domoticz.Domoticz;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.json.JSONObject;
import org.junit.Test;

import nl.hnogames.domoticz.R;
import nl.hnogames.domoticz.containers.DevicesInfo;

public class WearIconsTest {

    private static DevicesInfo device(String type, String subType, String switchType, String status,
                                      String data, String image, int customImage, String typeImg) throws Exception {
        JSONObject o = new JSONObject();
        o.put("idx", "1");
        o.put("Name", "Test");
        o.put("Type", type);
        o.put("SubType", subType);
        o.put("SwitchType", switchType);
        o.put("Status", status);
        o.put("Data", data);
        o.put("Image", image);
        o.put("CustomImage", customImage);
        o.put("TypeImg", typeImg);
        return new DevicesInfo(o);
    }

    private static DevicesInfo simple(String status, String data, String switchType, String typeImg, String subType) throws Exception {
        return device("Light/Switch", subType, switchType, status, data, "Light", 0, typeImg);
    }

    @Test
    public void p1GasMeterShowsGasIcon() throws Exception {
        Domoticz.DeviceIcon i = Domoticz.getDeviceIcon(device("P1 Smart Meter", "Gas", "Energy", "", "", "Counter", 0, "counter"));
        assertEquals(R.drawable.dz_gas_meter_fill, i.onRes);
        assertEquals(R.drawable.dz_gas_meter, i.offRes);
    }

    @Test
    public void p1ElectricMeterShowsElectricIcon() throws Exception {
        Domoticz.DeviceIcon i = Domoticz.getDeviceIcon(device("P1 Smart Meter", "Energy", "Energy", "", "", "Counter", 0, "counter"));
        assertEquals(R.drawable.dz_electric_meter_fill, i.onRes);
        assertEquals(R.drawable.dz_electric_meter, i.offRes);
    }

    @Test
    public void switchTypeGasWithoutSubTypeShowsElectric() {
        Domoticz.DeviceIcon i = Domoticz.getDeviceIcon("counter", "P1 Smart Meter", "Gas", null, true, false, null);
        assertEquals(R.drawable.dz_electric_meter_fill, i.onRes);
        assertEquals(R.drawable.dz_electric_meter, i.offRes);
    }

    @Test
    public void doorLockPairs() {
        for (String switchType : new String[]{"Door Lock", "Door Lock Inverted"}) {
            Domoticz.DeviceIcon i = Domoticz.getDeviceIcon("door", "Light/Switch", switchType, null, true, false, null);
            assertEquals(R.drawable.dz_lock_fill, i.onRes);
            assertEquals(R.drawable.dz_lock_open, i.offRes);
        }
    }

    @Test
    public void duskSensor() {
        Domoticz.DeviceIcon i = Domoticz.getDeviceIcon("lightbulb", "Light/Switch", "Dusk Sensor", null, true, false, null);
        assertEquals(R.drawable.dz_wb_twilight_fill, i.onRes);
        assertEquals(R.drawable.dz_bedtime, i.offRes);
    }

    @Test
    public void blindsPercentageUsesRollerShades() {
        Domoticz.DeviceIcon i = Domoticz.getDeviceIcon("blinds", "Light/Switch", "Blinds Percentage", null, true, false, null);
        assertEquals(R.drawable.dz_roller_shades_fill, i.onRes);
        assertEquals(R.drawable.dz_roller_shades_closed, i.offRes);
        Domoticz.DeviceIcon plain = Domoticz.getDeviceIcon("blinds", "Light/Switch", "Blinds", null, true, false, null);
        assertEquals(R.drawable.dz_blinds_fill, plain.onRes);
        assertEquals(R.drawable.dz_blinds_closed, plain.offRes);
    }

    @Test
    public void customImageUsedOnlyWhenPositive() throws Exception {
        DevicesInfo withCustom = device("Light/Switch", "Switch", "On/Off", "On", "On", "TV", 1, "lightbulb");
        DevicesInfo withoutCustom = device("Light/Switch", "Switch", "On/Off", "On", "On", "TV", 0, "lightbulb");
        assertEquals(R.drawable.dz_tv_fill, Domoticz.getDeviceIcon(withCustom).onRes);
        assertEquals(R.drawable.dz_tv_off, Domoticz.getDeviceIcon(withCustom).offRes);
        assertEquals(R.drawable.dz_lightbulb_fill, Domoticz.getDeviceIcon(withoutCustom).onRes);
    }

    @Test
    public void nullImgTypeGivesCategory() {
        Domoticz.DeviceIcon i = Domoticz.getDeviceIcon(null, null, null, null, true, false, null);
        assertEquals(R.drawable.dz_category_fill, i.onRes);
        assertEquals(R.drawable.dz_category, i.offRes);
    }

    @Test
    public void securityIsOnWhenArmed() throws Exception {
        assertTrue(Domoticz.isIconOn(simple("Arm Away", "Arm Away", "On/Off", "security", "Security Panel")));
        assertFalse(Domoticz.isIconOn(simple("Normal", "Normal", "On/Off", "security", "Security Panel")));
    }

    @Test
    public void unlockedDoorLockIsOff() throws Exception {
        assertFalse(Domoticz.isIconOn(simple("Unlocked", "Unlocked", "Door Lock", "door", "Switch")));
        assertFalse(Domoticz.isIconOn(simple("Unlocked", "Unlocked", "Door Lock Inverted", "door", "Switch")));
    }

    @Test
    public void onOffFollowsStatus() throws Exception {
        assertFalse(Domoticz.isIconOn(simple("Off", "Off", "On/Off", "lightbulb", "Switch")));
        assertTrue(Domoticz.isIconOn(simple("On", "On", "On/Off", "lightbulb", "Switch")));
    }
}
