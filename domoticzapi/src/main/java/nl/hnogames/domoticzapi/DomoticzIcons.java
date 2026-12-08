
package nl.hnogames.domoticzapi;

import android.os.Build;
import android.service.controls.DeviceTypes;

import androidx.annotation.RequiresApi;

/**
 * Created by m.heinis on 8/5/2016.
 */
public class DomoticzIcons {

    /**
     * An on/off pair of drawable resources for a device. Both are Material Symbols vectors:
     * the filled variant (or the "active" glyph) for on, the outlined variant (or the "idle" glyph) for off.
     */
    public static final class DeviceIcon {
        public final int onRes;
        public final int offRes;

        public DeviceIcon(int onRes, int offRes) {
            this.onRes = onRes;
            this.offRes = offRes;
        }

        public int forState(boolean on) {
            return on ? onRes : offRes;
        }
    }

    /** Same glyph, filled for on and outlined for off. */
    private static DeviceIcon same(int fill, int outline) {
        return new DeviceIcon(fill, outline);
    }

    /**
     * Returns the on/off icon pair for a device. The pair covers both states, so the caller picks
     * {@link DeviceIcon#onRes} or {@link DeviceIcon#offRes} from the device state; {@code state} is accepted for
     * signature parity with {@link #getDrawableIcon} and is not needed to choose the pair.
     */
    @SuppressWarnings({"SpellCheckingInspection", "unused"})
    public static DeviceIcon getDeviceIcon(String imgType, String Type, String switchType, boolean state, boolean useCustomImage, String customImage) {
        if (useCustomImage && customImage != null && customImage.length() > 0) {
            DeviceIcon custom = getCustomDeviceIcon(customImage);
            if (custom != null) return custom;
        }
        return getStandardDeviceIcon(imgType, Type, switchType);
    }

    @SuppressWarnings("SpellCheckingInspection")
    private static DeviceIcon getCustomDeviceIcon(String customImage) {
        switch (customImage) {
            case "Irrigation":
                return same(R.drawable.dz_sprinkler_fill, R.drawable.dz_sprinkler);
            case "Alarm":
                return same(R.drawable.dz_notifications_active_fill, R.drawable.dz_notifications_off);
            case "Freezing":
                return same(R.drawable.dz_ac_unit_fill, R.drawable.dz_ac_unit);
            case "Amplifier":
            case "Speaker":
            case "GoogleDevsHomeMini":
                return same(R.drawable.dz_speaker_fill, R.drawable.dz_speaker);
            case "Computer":
            case "ComputerPC":
                return same(R.drawable.dz_computer_fill, R.drawable.dz_computer);
            case "Cooling":
                return same(R.drawable.dz_mode_cool_fill, R.drawable.dz_mode_cool);
            case "Door":
                return same(R.drawable.dz_door_open_fill, R.drawable.dz_door_front);
            case "Fan":
                return same(R.drawable.dz_mode_fan_fill, R.drawable.dz_mode_fan_off);
            case "Generic":
                return same(R.drawable.dz_toggle_on_fill, R.drawable.dz_toggle_off);
            case "Heating":
                return same(R.drawable.dz_mode_heat_fill, R.drawable.dz_mode_heat);
            case "Light":
                return same(R.drawable.dz_lightbulb_fill, R.drawable.dz_lightbulb);
            case "Media":
                return same(R.drawable.dz_play_circle_fill, R.drawable.dz_pause_circle);
            case "Phone":
                return same(R.drawable.dz_smartphone_fill, R.drawable.dz_smartphone);
            case "TV":
                return same(R.drawable.dz_tv_fill, R.drawable.dz_tv_off);
            case "WallSocket":
                return same(R.drawable.dz_outlet_fill, R.drawable.dz_outlet);
            case "Water":
                return same(R.drawable.dz_water_drop_fill, R.drawable.dz_water_drop);
            case "Printer":
                return same(R.drawable.dz_print_fill, R.drawable.dz_print);
            case "Harddisk":
                return same(R.drawable.dz_hard_drive_fill, R.drawable.dz_hard_drive);
            case "Fireplace":
                return same(R.drawable.dz_fireplace_fill, R.drawable.dz_fireplace);
            case "ChristmasTree":
                return same(R.drawable.dz_park_fill, R.drawable.dz_park);
        }
        if (customImage.contains("robot-vacuum"))
            return same(R.drawable.dz_vacuum_fill, R.drawable.dz_vacuum);
        return null;
    }

    @SuppressWarnings("SpellCheckingInspection")
    private static DeviceIcon getStandardDeviceIcon(String imgType, String Type, String switchType) {
        if (imgType == null) imgType = "";
        if (Type == null) Type = "";
        if (switchType == null) switchType = "";

        if (switchType.equals(DomoticzValues.Device.Type.Name.DOORLOCK) || switchType.equals(DomoticzValues.Device.Type.Name.DOORLOCKINVERTED))
            return same(R.drawable.dz_lock_fill, R.drawable.dz_lock_open);

        switch (imgType.toLowerCase()) {
            case "scene":
                return same(R.drawable.dz_auto_awesome_fill, R.drawable.dz_auto_awesome);
            case "group":
                return same(R.drawable.dz_light_group_fill, R.drawable.dz_light_group);
            case "push":
            case "pushoff":
                return same(R.drawable.dz_touch_app_fill, R.drawable.dz_touch_app);
            case "wind":
                return same(R.drawable.dz_air_fill, R.drawable.dz_air);
            case "doorbell":
                return same(R.drawable.dz_doorbell_fill, R.drawable.dz_doorbell);
            case "irrigation":
                return same(R.drawable.dz_sprinkler_fill, R.drawable.dz_sprinkler);
            case "door":
                return same(R.drawable.dz_door_open_fill, R.drawable.dz_door_front);
            case "lightbulb":
                if (switchType.equals(DomoticzValues.Device.Type.Name.DUSKSENSOR))
                    return same(R.drawable.dz_wb_twilight_fill, R.drawable.dz_bedtime);
                return same(R.drawable.dz_lightbulb_fill, R.drawable.dz_lightbulb);
            case "dimmer":
                return same(R.drawable.dz_lightbulb_fill, R.drawable.dz_lightbulb);
            case "siren":
            case "alert":
                return same(R.drawable.dz_campaign_fill, R.drawable.dz_campaign);
            case "smoke":
                return same(R.drawable.dz_detector_alarm_fill, R.drawable.dz_detector_smoke);
            case "uv":
                return same(R.drawable.dz_sunny_fill, R.drawable.dz_sunny);
            case "lux":
                return same(R.drawable.dz_light_mode_fill, R.drawable.dz_light_mode);
            case "contact":
                return same(R.drawable.dz_sensor_door_fill, R.drawable.dz_sensor_door);
            case "current":
                return same(R.drawable.dz_bolt_fill, R.drawable.dz_bolt);
            case "logitechmediaserver":
            case "media":
                return same(R.drawable.dz_play_circle_fill, R.drawable.dz_pause_circle);
            case "blinds":
                if (switchType.contains("Percentage"))
                    return same(R.drawable.dz_roller_shades_fill, R.drawable.dz_roller_shades_closed);
                return same(R.drawable.dz_blinds_fill, R.drawable.dz_blinds_closed);
            case "motion":
                return same(R.drawable.dz_motion_sensor_active_fill, R.drawable.dz_motion_sensor_idle);
            case "security":
                return same(R.drawable.dz_shield_lock_fill, R.drawable.dz_shield);
            case "override_mini":
                return same(R.drawable.dz_mode_heat_fill, R.drawable.dz_mode_cool);
            case "temperature":
                return same(R.drawable.dz_device_thermostat_fill, R.drawable.dz_device_thermostat);
            case "counter":
                if (Type.contains("Smart Meter")) {
                    if (switchType.contains("Gas"))
                        return same(R.drawable.dz_gas_meter_fill, R.drawable.dz_gas_meter);
                    return same(R.drawable.dz_electric_meter_fill, R.drawable.dz_electric_meter);
                }
                return same(R.drawable.dz_speed_fill, R.drawable.dz_speed);
            case "visibility":
                return same(R.drawable.dz_visibility_fill, R.drawable.dz_visibility);
            case "radiation":
                return same(R.drawable.dz_solar_power_fill, R.drawable.dz_solar_power);
            case "moisture":
                return same(R.drawable.dz_humidity_percentage_fill, R.drawable.dz_humidity_percentage);
            case "rain":
                return same(R.drawable.dz_rainy_fill, R.drawable.dz_rainy);
            case "leaf":
                return same(R.drawable.dz_potted_plant_fill, R.drawable.dz_potted_plant);
            case "hardware":
                return same(R.drawable.dz_memory_fill, R.drawable.dz_memory);
            case "fan":
                return same(R.drawable.dz_mode_fan_fill, R.drawable.dz_mode_fan_off);
            case "speaker":
                return same(R.drawable.dz_speaker_fill, R.drawable.dz_speaker);
            case "text":
                return same(R.drawable.dz_notes_fill, R.drawable.dz_notes);
            case "gauge":
                return same(R.drawable.dz_speed_fill, R.drawable.dz_speed);
            case "mode":
                return same(R.drawable.dz_thermostat_auto_fill, R.drawable.dz_thermostat_auto);
            case "clock":
                return same(R.drawable.dz_schedule_fill, R.drawable.dz_schedule);
            case "utility":
                return same(R.drawable.dz_monitoring_fill, R.drawable.dz_monitoring);
            case "scale":
                return same(R.drawable.dz_scale_fill, R.drawable.dz_scale);
        }
        switch (Type.toLowerCase()) {
            case "heating":
                return same(R.drawable.dz_mode_heat_fill, R.drawable.dz_mode_heat);
            case "thermostat":
                return same(R.drawable.dz_thermostat_fill, R.drawable.dz_thermostat);
        }
        return same(R.drawable.dz_category_fill, R.drawable.dz_category);
    }

    @SuppressWarnings("SpellCheckingInspection")
    public static int getDrawableIcon(String imgType, String Type, String switchType, boolean State, boolean useCustomImage, String CustomImage) {
        int standardImage = getDrawableIcon(imgType, Type, switchType, State);

        if (useCustomImage && CustomImage != null && CustomImage.length() > 0) {
            switch (CustomImage) {
                case "Irrigation":
                    return R.drawable.drop;
                case "Alarm":
                    return R.drawable.alarm;
                case "Freezing":
                    return R.drawable.cold;
                case "Amplifier":
                    return R.drawable.loudspeakers;
                case "Computer":
                case "ComputerPC":
                    return R.drawable.computer;
                case "Cooling":
                    return R.drawable.air_conditioning_indoor;
                case "Door":
                    return R.drawable.door_handle;
                case "Fan":
                    return R.drawable.ventilation;
                case "Generic":
                    return R.drawable.generic;
                case "Heating":
                    return R.drawable.heater;
                case "Light":
                    return R.drawable.bulb;
                case "Media":
                    return R.drawable.media;
                case "Phone":
                    return R.drawable.smartphone;
                case "Speaker":
                    return R.drawable.loudspeakers;
                case "TV":
                    return R.drawable.tv;
                case "WallSocket":
                    return R.drawable.socket_f;
                case "Water":
                    return R.drawable.drop;
                case "Printer":
                    return R.drawable.printer;
                case "GoogleDevsHomeMini":
                    return R.drawable.google_home;
                case "Harddisk":
                    return R.drawable.harddisk;
                case "Fireplace":
                    return R.drawable.flame;
                case "ChristmasTree":
                    return R.drawable.christmas;
            }

            if (CustomImage.contains("robot-vacuum"))
                return R.drawable.vacuum_robot;
        }

        return standardImage;
    }

    @SuppressWarnings("SpellCheckingInspection")
    public static int getDrawableIcon(String imgType, String Type, String switchType, boolean State) {
        int test = R.drawable.defaultimage;
        if (imgType == null) imgType = "";
        switch (imgType.toLowerCase()) {
            case "scene":
            case "push":
            case "pushoff":
            case "group":
                return R.drawable.power_button;
            case "wind":
                return R.drawable.weather;
            case "doorbell":
                return R.drawable.doorbell;
            case "irrigation":
                return R.drawable.drop;
            case "door":
                return R.drawable.door_handle;
            case "lightbulb":
                if (switchType != null && switchType.length() > 0 && switchType.equals(DomoticzValues.Device.Type.Name.DUSKSENSOR))
                    if (State)
                        return R.drawable.sun;
                    else
                        return R.drawable.sun;
                else
                    return R.drawable.bulb;
            case "siren":
                return R.drawable.loudspeakers;
            case "smoke":
                return R.drawable.smoke;
            case "uv":
                return R.drawable.sun;
            case "contact":
                return R.drawable.socket_f;
            case "current":
                return R.drawable.power;
            case "logitechMediaServer":
            case "media":
                return R.drawable.media;
            case "blinds":
                return R.drawable.down;
            case "dimmer":
                if (switchType != null && switchType.length() > 0 && switchType.startsWith(DomoticzValues.Device.SubType.Name.RGB))
                    return R.drawable.bulb;
                else
                    return R.drawable.bulb;
            case "motion":
                return R.drawable.eye;
            case "security":
                return R.drawable.key;
            case "override_mini":
                if (State)
                    return R.drawable.heater;
                else
                    return R.drawable.air_conditioning_indoor;
            case "temperature":
                return R.drawable.temperature;
            case "counter":
                if (Type != null && Type.length() > 0 && Type.contains("Smart Meter")) {
                    if (switchType != null && switchType.length() > 0 && switchType.contains("Gas"))
                        return R.drawable.electric_range;
                    else
                        return R.drawable.power;
                } else
                    return R.drawable.up;
            case "visibility":
                return R.drawable.eye;
            case "radiation":
                return R.drawable.power;
            case "moisture":
            case "rain":
                return R.drawable.drop;
            case "leaf":
                return R.drawable.houseplant;
            case "hardware":
                return R.drawable.computer;
            case "fan":
                return R.drawable.ventilation;
            case "speaker":
                return R.drawable.loudspeakers;
            case "text":
                return R.drawable.computer;
            case "alert":
                return R.drawable.loudspeakers;
            case "gauge":
            case "mode":
                return R.drawable.thermostat;
            case "clock":
                return R.drawable.clock_b;
            case "utility":
            case "scale":
                return R.drawable.solar_panel;
            case "lux":
                return R.drawable.sun;
        }
        switch (Type.toLowerCase()) {
            case "heating":
                return R.drawable.heater;
            case "thermostat":
                return R.drawable.thermostat;
        }
        return test;
    }

    @RequiresApi(api = Build.VERSION_CODES.R)
    @SuppressWarnings("SpellCheckingInspection")
    public static int getDrawableIconForGoogle(String imgType, String Type, String switchType, boolean State, boolean useCustomImage, String CustomImage) {
        int standardImage = getDrawableIconForGoogle(imgType, Type, switchType, State);
        if (useCustomImage && CustomImage != null && CustomImage.length() > 0) {
            switch (CustomImage) {
                case "Alarm":
                    return DeviceTypes.TYPE_GENERIC_ARM_DISARM;
                case "Freezing":
                case "Cooling":
                    return DeviceTypes.TYPE_GENERIC_TEMP_SETTING;
                case "Amplifier":
                case "GoogleDevsHomeMini":
                case "Water":
                case "Printer":
                case "Speaker":
                case "Phone":
                case "Harddisk":
                case "Generic":
                    return DeviceTypes.TYPE_GENERIC_ON_OFF;
                case "Computer":
                case "ComputerPC":
                    return DeviceTypes.TYPE_DISPLAY;
                case "ChristmasTree":
                case "Light":
                    return DeviceTypes.TYPE_LIGHT;
                case "Door":
                    return DeviceTypes.TYPE_DOOR;
                case "Fan":
                    return DeviceTypes.TYPE_FAN;
                case "Fireplace":
                case "Heating":
                    return DeviceTypes.TYPE_HEATER;
                case "Media":
                case "TV":
                    return DeviceTypes.TYPE_TV;
                case "WallSocket":
                    return DeviceTypes.TYPE_OUTLET;
            }
        }

        return standardImage;
    }

    @RequiresApi(api = Build.VERSION_CODES.R)
    @SuppressWarnings("SpellCheckingInspection")
    public static int getDrawableIconForGoogle(String imgType, String Type, String switchType, boolean State) {
        int test = R.drawable.defaultimage;
        switch (imgType.toLowerCase()) {
            case "scene":
            case "dimmer":
            case "lightbulb":
            case "group":
                return DeviceTypes.TYPE_LIGHT;
            case "wind":
                return DeviceTypes.TYPE_GENERIC_TEMP_SETTING;
            case "doorbell":
                return DeviceTypes.TYPE_DOORBELL;
            case "door":
                return DeviceTypes.TYPE_DOOR;
            case "push":
            case "lux":
            case "scale":
            case "utility":
            case "mode":
            case "clock":
            case "gauge":
            case "alert":
            case "speaker":
            case "contact":
            case "siren":
            case "pushoff":
                return DeviceTypes.TYPE_GENERIC_ON_OFF;
            case "smoke":
            case "text":
            case "leaf":
            case "moisture":
            case "rain":
            case "radiation":
            case "visibility":
            case "counter":
            case "motion":
            case "uv":
                return DeviceTypes.TYPE_UNKNOWN;
            case "logitechMediaServer":
            case "media":
                return DeviceTypes.TYPE_TV;
            case "blinds":
                return DeviceTypes.TYPE_BLINDS;
            case "security":
                return DeviceTypes.TYPE_SECURITY_SYSTEM;
            case "temperature":
            case "override_mini":
                return DeviceTypes.TYPE_HEATER;
            case "hardware":
                return DeviceTypes.TYPE_DISPLAY;
            case "fan":
                return DeviceTypes.TYPE_FAN;
            case "current":
                return DeviceTypes.TYPE_OUTLET;
        }
        switch (Type.toLowerCase()) {
            case "heating":
                return DeviceTypes.TYPE_HEATER;
            case "thermostat":
                return DeviceTypes.TYPE_THERMOSTAT;
        }
        return test;
    }
}
