package nl.hnogames.domoticz.Domoticz;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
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

    @Test
    public void imgTypeTableMatchesPhoneMapping() {
        for (Object[] row : IMG_TYPE_ICONS) {
            Domoticz.DeviceIcon i = Domoticz.getDeviceIcon((String) row[0], "Light/Switch", "On/Off", null, true, false, null);
            assertEquals("fill for " + row[0], (int) (Integer) row[1], i.onRes);
            assertEquals("outline for " + row[0], (int) (Integer) row[2], i.offRes);
            Domoticz.DeviceIcon upper = Domoticz.getDeviceIcon(((String) row[0]).toUpperCase(), "Light/Switch", "On/Off", null, true, false, null);
            assertEquals("case-insensitive " + row[0], i.onRes, upper.onRes);
        }
    }

    @Test
    public void customImageTableMatchesPhoneMapping() {
        for (Object[] row : CUSTOM_IMAGE_ICONS) {
            Domoticz.DeviceIcon i = Domoticz.getDeviceIcon("lightbulb", "Light/Switch", "On/Off", null, true, true, (String) row[0]);
            assertEquals("fill for " + row[0], (int) (Integer) row[1], i.onRes);
            assertEquals("outline for " + row[0], (int) (Integer) row[2], i.offRes);
        }
    }

    @Test
    public void unknownCustomImageFallsBackToImgType() {
        Domoticz.DeviceIcon i = Domoticz.getDeviceIcon("lightbulb", "Light/Switch", "On/Off", null, true, true, "NoSuchImage");
        assertEquals(R.drawable.dz_lightbulb_fill, i.onRes);
    }

    private static JSONObject bare(String switchType, String typeImg) throws Exception {
        JSONObject o = new JSONObject();
        o.put("idx", "1");
        o.put("Name", "Test");
        o.put("Type", "Light/Switch");
        o.put("SubType", "Switch");
        o.put("SwitchType", switchType);
        o.put("Image", "Light");
        o.put("TypeImg", typeImg);
        return o;
    }

    @Test
    public void isIconOnWithNullStatusAndNullData() throws Exception {
        assertFalse(Domoticz.isIconOn(new DevicesInfo(bare("On/Off", "lightbulb"))));
        assertFalse(Domoticz.isIconOn(new DevicesInfo(bare("Door Lock", "door"))));
        assertFalse(Domoticz.isIconOn(new DevicesInfo(bare("On/Off", "security"))));
    }

    @Test
    public void isIconOnWithNullData() throws Exception {
        JSONObject o = bare("On/Off", "lightbulb");
        o.put("Status", "On");
        assertTrue(Domoticz.isIconOn(new DevicesInfo(o)));
        o.put("TypeImg", "security");
        assertFalse(Domoticz.isIconOn(new DevicesInfo(o)));
    }

    @Test
    public void isIconOnWithNullStatus() throws Exception {
        JSONObject o = bare("Door Lock", "door");
        o.put("Data", "Locked");
        assertFalse(Domoticz.isIconOn(new DevicesInfo(o)));
    }

    /** imgType (TypeImg) rows; must stay identical to the phone table in DomoticzIconsTest. */
    private static final Object[][] IMG_TYPE_ICONS = {
            {"scene", R.drawable.dz_auto_awesome_fill, R.drawable.dz_auto_awesome},
            {"group", R.drawable.dz_light_group_fill, R.drawable.dz_light_group},
            {"push", R.drawable.dz_touch_app_fill, R.drawable.dz_touch_app},
            {"pushoff", R.drawable.dz_touch_app_fill, R.drawable.dz_touch_app},
            {"wind", R.drawable.dz_air_fill, R.drawable.dz_air},
            {"doorbell", R.drawable.dz_doorbell_fill, R.drawable.dz_doorbell},
            {"irrigation", R.drawable.dz_sprinkler_fill, R.drawable.dz_sprinkler},
            {"door", R.drawable.dz_door_open_fill, R.drawable.dz_door_front},
            {"lightbulb", R.drawable.dz_lightbulb_fill, R.drawable.dz_lightbulb},
            {"dimmer", R.drawable.dz_lightbulb_fill, R.drawable.dz_lightbulb},
            {"siren", R.drawable.dz_campaign_fill, R.drawable.dz_campaign},
            {"alert", R.drawable.dz_campaign_fill, R.drawable.dz_campaign},
            {"smoke", R.drawable.dz_detector_alarm_fill, R.drawable.dz_detector_smoke},
            {"uv", R.drawable.dz_sunny_fill, R.drawable.dz_sunny},
            {"lux", R.drawable.dz_light_mode_fill, R.drawable.dz_light_mode},
            {"contact", R.drawable.dz_sensor_door_fill, R.drawable.dz_sensor_door},
            {"current", R.drawable.dz_bolt_fill, R.drawable.dz_bolt},
            {"logitechmediaserver", R.drawable.dz_play_circle_fill, R.drawable.dz_pause_circle},
            {"media", R.drawable.dz_play_circle_fill, R.drawable.dz_pause_circle},
            {"blinds", R.drawable.dz_blinds_fill, R.drawable.dz_blinds_closed},
            {"motion", R.drawable.dz_motion_sensor_active_fill, R.drawable.dz_motion_sensor_idle},
            {"security", R.drawable.dz_shield_lock_fill, R.drawable.dz_shield},
            {"override_mini", R.drawable.dz_mode_heat_fill, R.drawable.dz_mode_cool},
            {"temperature", R.drawable.dz_device_thermostat_fill, R.drawable.dz_device_thermostat},
            {"counter", R.drawable.dz_speed_fill, R.drawable.dz_speed},
            {"visibility", R.drawable.dz_visibility_fill, R.drawable.dz_visibility},
            {"radiation", R.drawable.dz_solar_power_fill, R.drawable.dz_solar_power},
            {"moisture", R.drawable.dz_humidity_percentage_fill, R.drawable.dz_humidity_percentage},
            {"rain", R.drawable.dz_rainy_fill, R.drawable.dz_rainy},
            {"leaf", R.drawable.dz_potted_plant_fill, R.drawable.dz_potted_plant},
            {"hardware", R.drawable.dz_memory_fill, R.drawable.dz_memory},
            {"fan", R.drawable.dz_mode_fan_fill, R.drawable.dz_mode_fan_off},
            {"speaker", R.drawable.dz_speaker_fill, R.drawable.dz_speaker},
            {"text", R.drawable.dz_notes_fill, R.drawable.dz_notes},
            {"gauge", R.drawable.dz_speed_fill, R.drawable.dz_speed},
            {"mode", R.drawable.dz_thermostat_auto_fill, R.drawable.dz_thermostat_auto},
            {"clock", R.drawable.dz_schedule_fill, R.drawable.dz_schedule},
            {"utility", R.drawable.dz_monitoring_fill, R.drawable.dz_monitoring},
            {"scale", R.drawable.dz_scale_fill, R.drawable.dz_scale}
    };

    /** CustomImage rows; must stay identical to the phone table in DomoticzIconsTest. */
    private static final Object[][] CUSTOM_IMAGE_ICONS = {
            {"Irrigation", R.drawable.dz_sprinkler_fill, R.drawable.dz_sprinkler},
            {"Alarm", R.drawable.dz_notifications_active_fill, R.drawable.dz_notifications_off},
            {"Freezing", R.drawable.dz_ac_unit_fill, R.drawable.dz_ac_unit},
            {"Amplifier", R.drawable.dz_speaker_fill, R.drawable.dz_speaker},
            {"Speaker", R.drawable.dz_speaker_fill, R.drawable.dz_speaker},
            {"GoogleDevsHomeMini", R.drawable.dz_speaker_fill, R.drawable.dz_speaker},
            {"Computer", R.drawable.dz_computer_fill, R.drawable.dz_computer},
            {"ComputerPC", R.drawable.dz_computer_fill, R.drawable.dz_computer},
            {"Cooling", R.drawable.dz_mode_cool_fill, R.drawable.dz_mode_cool},
            {"Door", R.drawable.dz_door_open_fill, R.drawable.dz_door_front},
            {"Fan", R.drawable.dz_mode_fan_fill, R.drawable.dz_mode_fan_off},
            {"Generic", R.drawable.dz_toggle_on_fill, R.drawable.dz_toggle_off},
            {"Heating", R.drawable.dz_mode_heat_fill, R.drawable.dz_mode_heat},
            {"Light", R.drawable.dz_lightbulb_fill, R.drawable.dz_lightbulb},
            {"Media", R.drawable.dz_play_circle_fill, R.drawable.dz_pause_circle},
            {"Phone", R.drawable.dz_smartphone_fill, R.drawable.dz_smartphone},
            {"TV", R.drawable.dz_tv_fill, R.drawable.dz_tv_off},
            {"WallSocket", R.drawable.dz_outlet_fill, R.drawable.dz_outlet},
            {"Water", R.drawable.dz_water_drop_fill, R.drawable.dz_water_drop},
            {"Printer", R.drawable.dz_print_fill, R.drawable.dz_print},
            {"Harddisk", R.drawable.dz_hard_drive_fill, R.drawable.dz_hard_drive},
            {"Fireplace", R.drawable.dz_fireplace_fill, R.drawable.dz_fireplace},
            {"ChristmasTree", R.drawable.dz_park_fill, R.drawable.dz_park},
            {"my-robot-vacuum", R.drawable.dz_vacuum_fill, R.drawable.dz_vacuum}
    };

    @Test
    public void equalResourcePairsAreEqual() {
        Domoticz.DeviceIcon a = new Domoticz.DeviceIcon(1, 2);
        Domoticz.DeviceIcon b = new Domoticz.DeviceIcon(1, 2);
        assertEquals(a, b);
        assertEquals(a.hashCode(), b.hashCode());
    }

    @Test
    public void differentResourcePairsAreNotEqual() {
        Domoticz.DeviceIcon a = new Domoticz.DeviceIcon(1, 2);
        assertNotEquals(a, new Domoticz.DeviceIcon(2, 1));
        assertNotEquals(a, new Domoticz.DeviceIcon(1, 3));
        assertNotEquals(a, null);
        assertNotEquals(a, "x");
    }
}
