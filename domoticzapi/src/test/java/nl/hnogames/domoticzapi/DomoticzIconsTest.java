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

    @Test
    public void imgTypeTableMatchesPhoneMapping() {
        for (Object[] row : IMG_TYPE_ICONS) {
            DomoticzIcons.DeviceIcon i = DomoticzIcons.getDeviceIcon((String) row[0], "Light/Switch", "On/Off", null, true, false, null);
            assertEquals("fill for " + row[0], (int) (Integer) row[1], i.onRes);
            assertEquals("outline for " + row[0], (int) (Integer) row[2], i.offRes);
            DomoticzIcons.DeviceIcon upper = DomoticzIcons.getDeviceIcon(((String) row[0]).toUpperCase(), "Light/Switch", "On/Off", null, true, false, null);
            assertEquals("case-insensitive " + row[0], i.onRes, upper.onRes);
        }
    }

    @Test
    public void customImageTableMatchesPhoneMapping() {
        for (Object[] row : CUSTOM_IMAGE_ICONS) {
            DomoticzIcons.DeviceIcon i = DomoticzIcons.getDeviceIcon("lightbulb", "Light/Switch", "On/Off", null, true, true, (String) row[0]);
            assertEquals("fill for " + row[0], (int) (Integer) row[1], i.onRes);
            assertEquals("outline for " + row[0], (int) (Integer) row[2], i.offRes);
        }
    }

    @Test
    public void unknownCustomImageFallsBackToImgType() {
        DomoticzIcons.DeviceIcon i = DomoticzIcons.getDeviceIcon("lightbulb", "Light/Switch", "On/Off", null, true, true, "NoSuchImage");
        assertEquals(R.drawable.dz_lightbulb_fill, i.onRes);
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
}
