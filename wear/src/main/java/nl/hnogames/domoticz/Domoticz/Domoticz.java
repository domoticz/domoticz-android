
package nl.hnogames.domoticz.Domoticz;

import java.util.ArrayList;
import java.util.List;

import nl.hnogames.domoticz.R;
import nl.hnogames.domoticz.containers.DevicesInfo;

/**
 * The icon mapping (DeviceIcon, getDeviceIcon, getCustomDeviceIcon, getStandardDeviceIcon) is a copy of
 * domoticzapi/src/main/java/nl/hnogames/domoticzapi/DomoticzIcons.java. The wear module does not depend on
 * :domoticzapi, so keep the two in sync by hand when either changes.
 */
public class Domoticz {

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

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof DeviceIcon)) return false;
            DeviceIcon other = (DeviceIcon) o;
            return onRes == other.onRes && offRes == other.offRes;
        }

        @Override
        public int hashCode() {
            return 31 * onRes + offRes;
        }
    }

    /** Same glyph, filled for on and outlined for off. */
    private static DeviceIcon same(int fill, int outline) {
        return new DeviceIcon(fill, outline);
    }

    /**
     * The icon pair from the raw fields, including the device's sub type. The switch type drives Door Lock, Dusk Sensor and Percentage blinds;
     * the sub type drives the P1 gas meter ("Gas"). Pass the matching getters of the device, never one for the other.
     * The {@code state} parameter is ignored; the pair covers both states.
     */
    @SuppressWarnings({"SpellCheckingInspection", "unused"})
    public static DeviceIcon getDeviceIcon(String imgType, String Type, String switchType, String subType, boolean state, boolean useCustomImage, String customImage) {
        if (useCustomImage && customImage != null && customImage.length() > 0) {
            DeviceIcon custom = getCustomDeviceIcon(customImage);
            if (custom != null) return custom;
        }
        return getStandardDeviceIcon(imgType, Type, switchType, subType);
    }

    /**
     * The icon pair for a device, choosing the right fields (Type, SwitchType, SubType, TypeImg, CustomImage, Image)
     * so every screen shows the same icon for the same device.
     */
    public static DeviceIcon getDeviceIcon(DevicesInfo device) {
        return getDeviceIcon(device.getTypeImg(), device.getType(), device.getSwitchType(), device.getSubType(),
                isIconOn(device), device.getUseCustomImage(), device.getImage());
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
    private static DeviceIcon getStandardDeviceIcon(String imgType, String Type, String switchType, String subType) {
        if (imgType == null) imgType = "";
        if (Type == null) Type = "";
        if (switchType == null) switchType = "";
        if (subType == null) subType = "";

        if (switchType.equals(Device.Type.Name.DOORLOCK) || switchType.equals(Device.Type.Name.DOORLOCKINVERTED))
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
                if (switchType.equals(Device.Type.Name.DUSKSENSOR))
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
                    if (subType.contains("Gas"))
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

    /**
     * Whether the icon should show its on state. Security panels are "on" when armed, door locks are "off" when
     * unlocked, everything else follows {@link DevicesInfo#getStatusBoolean()}.
     */
    public static boolean isIconOn(DevicesInfo device) {
        String data = device.getData() == null ? "" : device.getData().trim().toLowerCase();
        if ("security".equalsIgnoreCase(device.getTypeImg()) || Device.SubType.Name.SECURITYPANEL.equals(device.getSubType()))
            return data.startsWith("arm");
        String switchType = device.getSwitchType();
        if (Device.Type.Name.DOORLOCK.equals(switchType) || Device.Type.Name.DOORLOCKINVERTED.equals(switchType)) {
            if ("Unlocked".equalsIgnoreCase(device.getStatus() == null ? null : device.getStatus().trim()))
                return false;
        }
        return device.getStatusBoolean();
    }

    public List<Integer> getWearSupportedSwitchesValues() {
        List<Integer> switchesSupported = new ArrayList<>();
        switchesSupported.add(Device.Type.Value.ON_OFF);
        switchesSupported.add(Device.Type.Value.DIMMER);
        switchesSupported.add(Device.Type.Value.PUSH_ON_BUTTON);
        switchesSupported.add(Device.Type.Value.PUSH_OFF_BUTTON);
        switchesSupported.add(Device.Type.Value.MEDIAPLAYER);
        switchesSupported.add(Device.Type.Value.SMOKE_DETECTOR);
        switchesSupported.add(Device.Type.Value.X10SIREN);
        switchesSupported.add(Device.Type.Value.DOORCONTACT);
        switchesSupported.add(Device.Type.Value.DOORLOCK);
        switchesSupported.add(Device.Type.Value.DOORBELL);
        switchesSupported.add(Device.Type.Value.BLINDINVERTED);
        switchesSupported.add(Device.Type.Value.BLINDPERCENTAGE);
        switchesSupported.add(Device.Type.Value.BLINDPERCENTAGEINVERTED);
        switchesSupported.add(Device.Type.Value.BLINDPERCENTAGESTOP);
        switchesSupported.add(Device.Type.Value.BLINDSTOP);
        switchesSupported.add(Device.Type.Value.BLINDS);
        switchesSupported.add(Device.Type.Value.BLINDVENETIAN);
        switchesSupported.add(Device.Type.Value.BLINDVENETIANUS);
        switchesSupported.add(Device.Type.Value.MOTION);
        switchesSupported.add(Device.Type.Value.CONTACT);
        switchesSupported.add(Device.Type.Value.DUSKSENSOR);
        return switchesSupported;
    }

    public List<String> getWearSupportedSwitchesNames() {
        List<String> switchesSupported = new ArrayList<>();
        switchesSupported.add(Device.Type.Name.ON_OFF);
        switchesSupported.add(Device.Type.Name.PUSH_ON_BUTTON);
        switchesSupported.add(Device.Type.Name.PUSH_OFF_BUTTON);
        switchesSupported.add(Device.Type.Name.DIMMER);
        switchesSupported.add(Device.Type.Name.MEDIAPLAYER);
        switchesSupported.add(Device.Type.Name.SMOKE_DETECTOR);
        switchesSupported.add(Device.Type.Name.X10SIREN);
        switchesSupported.add(Device.Type.Name.DOORLOCK);
        switchesSupported.add(Device.Type.Name.DOORCONTACT);
        switchesSupported.add(Device.Type.Name.DOORBELL);
        switchesSupported.add(Device.Type.Name.BLINDINVERTED);
        switchesSupported.add(Device.Type.Name.BLINDPERCENTAGE);
        switchesSupported.add(Device.Type.Name.BLINDPERCENTAGEINVERTED);
        switchesSupported.add(Device.Type.Name.BLINDPERCENTAGESTOP);
        switchesSupported.add(Device.Type.Name.BLINDSTOP);
        switchesSupported.add(Device.Type.Name.BLINDS);
        switchesSupported.add(Device.Type.Name.BLINDVENETIAN);
        switchesSupported.add(Device.Type.Name.BLINDVENETIANUS);
        switchesSupported.add(Device.Type.Name.MOTION);
        switchesSupported.add(Device.Type.Name.CONTACT);
        switchesSupported.add(Device.Type.Name.DUSKSENSOR);
        return switchesSupported;
    }

    public interface Scene {
        interface Type {
            String GROUP = "Group";
            String SCENE = "Scene";
        }

        interface Action {
            int ON = 40;
            int OFF = 41;
        }
    }

    public interface Device {
        interface Switch {
            interface Action {
                int ON = 10;
                int OFF = 11;
            }
        }

        interface Dimmer {
            interface Action {
                int DIM_LEVEL = 20;
                int COLOR = 21;
            }
        }

        interface Blind {
            interface Action {
                int UP = 30;
                int STOP = 31;
                int ON = 33;
                int OFF = 34;
                int DOWN = 32;
            }
        }

        interface Thermostat {
            interface Action {
                int MIN = 50;
                int PLUS = 51;
            }
        }

        interface ModalSwitch {
            interface Action {
                int AUTO = 60;
                int ECONOMY = 61;
                int AWAY = 62;
                int DAY_OFF = 63;
                int CUSTOM = 64;
                int HEATING_OFF = 65;
            }
        }

        interface Type {
            @SuppressWarnings({"unused", "SpellCheckingInspection"})
            interface Value {
                int DOORBELL = 1;
                int CONTACT = 2;
                int BLINDS = 3;
                int SMOKE_DETECTOR = 5;
                int DIMMER = 7;
                int MOTION = 8;
                int PUSH_ON_BUTTON = 9;
                int PUSH_OFF_BUTTON = 10;
                int ON_OFF = 0;
                int SECURITY = 0;
                int X10SIREN = 4;
                int MEDIAPLAYER = 17;
                int DUSKSENSOR = 12;
                int DOORCONTACT = 11;
                int BLINDPERCENTAGE = 13;
                int BLINDVENETIAN = 15;
                int BLINDVENETIANUS = 14;
                int BLINDINVERTED = 6;
                int BLINDPERCENTAGEINVERTED = 16;
                int BLINDPERCENTAGESTOP = 21;
                int BLINDSTOP = 22;
                int SELECTOR = 18;
                int DOORLOCK = 19;
            }

            @SuppressWarnings({"unused", "SpellCheckingInspection"})
            interface Name {
                String DOORBELL = "Doorbell";
                String CONTACT = "Contact";
                String BLINDS = "Blinds";
                String SMOKE_DETECTOR = "Smoke Detector";
                String DIMMER = "Dimmer";
                String MOTION = "Motion Sensor";
                String PUSH_ON_BUTTON = "Push On Button";
                String PUSH_OFF_BUTTON = "Push Off Button";
                String ON_OFF = "On/Off";
                String SECURITY = "Security";
                String X10SIREN = "X10 Siren";
                String MEDIAPLAYER = "Media Player";
                String DUSKSENSOR = "Dusk Sensor";
                String DOORLOCK = "Door Lock";
                String DOORLOCKINVERTED = "Door Lock Inverted";
                String DOORCONTACT = "Door Contact";
                String BLINDPERCENTAGE = "Blinds Percentage";
                String BLINDVENETIAN = "Venetian Blinds EU";
                String BLINDVENETIANUS = "Venetian Blinds US";
                String BLINDINVERTED = "Blinds Inverted";
                String BLINDPERCENTAGEINVERTED = "Blinds Percentage Inverted";
                String BLINDPERCENTAGESTOP = "Blinds % + Stop";
                String BLINDSTOP = "Blinds + Stop";
                String TEMPHUMIDITYBARO = "Temp + Humidity + Baro";
                String WIND = "Wind";
                String SELECTOR = "Selector";
                String EVOHOME = "evohome";
            }
        }

        interface SubType {
            @SuppressWarnings({"unused", "SpellCheckingInspection"})
            interface Value {
                int RGB = 1;
                int SECURITYPANEL = 2;
                int EVOHOME = 3;
            }

            @SuppressWarnings({"unused", "SpellCheckingInspection"})
            interface Name {
                String RGB = "RGB";
                String SECURITYPANEL = "Security Panel";
                String EVOHOME = "Evohome";
            }
        }

        interface Favorite {
            int ON = 208;
            int OFF = 209;
        }
    }
}
