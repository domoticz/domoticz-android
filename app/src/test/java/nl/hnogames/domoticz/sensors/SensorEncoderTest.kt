package nl.hnogames.domoticz.sensors

import nl.hnogames.domoticz.sensors.source.PhoneMapping
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDateTime
import java.util.Locale

class SensorEncoderTest {
    private fun sent(sensor: PhoneSensor, reading: SensorReading): String? =
        SensorEncoder.encode(sensor, reading)?.let { "${it.nvalue}|${it.svalue}" }

    @Test
    fun everySensorSendsItsOwnForm() {
        val on = SensorReading.Flag(true)
        val off = SensorReading.Flag(false)
        assertEquals("0|83", sent(PhoneSensor.BATTERY_LEVEL, SensorReading.Percent(83)))
        assertEquals("1|", sent(PhoneSensor.CHARGING, on))
        assertEquals("0|", sent(PhoneSensor.CHARGING, off))
        assertEquals("0|Wi-Fi", sent(PhoneSensor.CONNECTION, SensorReading.Text(SensorText.WIFI)))
        assertEquals("0|Wireless", sent(PhoneSensor.CHARGER, SensorReading.Text(SensorText.WIRELESS)))
        assertEquals("0|31.5", sent(PhoneSensor.BATTERY_TEMPERATURE, SensorReading.Decimal(31.5)))
        assertEquals("0|-4.0", sent(PhoneSensor.BATTERY_TEMPERATURE, SensorReading.Decimal(-4.0)))
        assertEquals("0|Over voltage", sent(PhoneSensor.BATTERY_HEALTH, SensorReading.Text(SensorText.OVER_VOLTAGE)))
        assertEquals("0|48.2", sent(PhoneSensor.FREE_STORAGE, SensorReading.Decimal(48.24)))
        assertEquals("0|Vibrate", sent(PhoneSensor.RINGER, SensorReading.Text(SensorText.VIBRATE)))
        assertEquals("1|", sent(PhoneSensor.DO_NOT_DISTURB, on))
        assertEquals("0|", sent(PhoneSensor.POWER_SAVING, off))
        assertEquals("0|2026-12-27 07:00", sent(PhoneSensor.NEXT_ALARM, SensorReading.Alarm(LocalDateTime.of(2026, 12, 27, 7, 0))))
        assertEquals("0|None", sent(PhoneSensor.NEXT_ALARM, SensorReading.Alarm(null)))
    }

    @Test
    fun numbersAreWrittenTheSameInEveryLanguage() {
        val before = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("nl-NL"))
            assertEquals("0|31.5", sent(PhoneSensor.BATTERY_TEMPERATURE, SensorReading.Decimal(31.5)))
        } finally {
            Locale.setDefault(before)
        }
    }

    @Test
    fun whatCannotBeSentIsNotSent() {
        assertNull(sent(PhoneSensor.BATTERY_TEMPERATURE, SensorReading.Decimal(Double.NaN)))
        assertNull(sent(PhoneSensor.FREE_STORAGE, SensorReading.Decimal(Double.POSITIVE_INFINITY)))
        assertNull(sent(PhoneSensor.FREE_STORAGE, SensorReading.Decimal(-1.0)))
        assertNull(sent(PhoneSensor.BATTERY_LEVEL, SensorReading.Percent(101)))
        assertNull(sent(PhoneSensor.BATTERY_LEVEL, SensorReading.Percent(-1)))
        assertNull(sent(PhoneSensor.CHARGING, SensorReading.Percent(1)))
        assertNull(sent(PhoneSensor.NEXT_ALARM, SensorReading.Text(SensorText.NONE)))
    }

    @Test
    fun eachDoNotDisturbModeHasItsOwnText() {
        fun mode(filter: Int) = PhoneMapping.doNotDisturbMode(filter)
            ?.let { sent(PhoneSensor.DO_NOT_DISTURB_MODE, it) }
        assertEquals("0|Off", mode(1))
        assertEquals("0|Priority only", mode(2))
        assertEquals("0|Total silence", mode(3))
        assertEquals("0|Alarms only", mode(4))
        // Android does not know
        assertEquals(null, mode(0))
    }

    /** A device keeps its name and type after a release, and a stored choice its id. */
    @Test
    fun idsNamesAndTypesStayAsReleased() {
        assertEquals(
            listOf(
                "battery_level|Battery level|f306|null",
                "charging|Charging|f449|null",
                "connection|Connection type|f313|null",
                "charger|Charger type|f313|null",
                "battery_temperature|Battery temperature|5005|null",
                "battery_health|Battery health|f313|null",
                "free_storage|Free storage|f31f|1;GB",
                "ringer|Ringer mode|f313|null",
                "do_not_disturb|Do not disturb|f449|null",
                "do_not_disturb_mode|Do not disturb mode|f313|null",
                "power_saving|Power saving|f449|null",
                "unrestricted_battery|Unrestricted battery use|f449|null",
                "next_alarm|Next alarm|f313|null",
                "battery_state|Battery state|f313|null",
                "battery_power|Battery power|f31f|1;W",
                "charge_time_left|Charge time left|f31f|1;min",
                "battery_cycles|Battery cycles|f31f|1;cycles",
                "android_version|Android version|f313|null",
                "security_patch|Security patch|f313|null",
                "app_version|App version|f313|null",
                "app_data_received|App data received|f31f|1;MB",
                "app_data_sent|App data sent|f31f|1;MB",
                "app_memory|App memory|f31f|1;MB",
                "app_inactive|App inactive|f449|null",
                "app_standby_group|App standby group|f313|null",
                "last_restart|Last restart|f313|null",
                "time_zone|Time zone|f313|null",
                "work_profile|Work profile|f449|null",
                "free_memory_card_storage|Free SD card storage|f31f|1;GB",
                "mobile_data_received|Mobile data received|f31f|1;MB",
                "mobile_data_sent|Mobile data sent|f31f|1;MB",
                "total_data_received|Total data received|f31f|1;MB",
                "total_data_sent|Total data sent|f31f|1;MB",
                "doze|Doze|f449|null",
                "screen_on|Screen on|f449|null",
                "phone_locked|Phone locked|f449|null",
                "lock_screen_showing|Lock screen showing|f449|null",
                "screen_lock_set|Screen lock set|f449|null",
                "lock_screen_secured|PIN or SIM lock set|f449|null",
                "screen_brightness|Screen brightness|f306|null",
                "screen_timeout|Screen timeout|f31f|1;s",
                "screen_orientation|Screen orientation|f313|null",
                "screen_rotation|Screen rotation|f31f|1;°",
                "accent_colour|Accent colour|f313|null",
                "nfc|NFC|f449|null",
                "audio_mode|Audio mode|f313|null",
                "headphones|Audio output connected|f449|null",
                "microphone_muted|Microphone muted|f449|null",
                "music_playing|Media playing|f449|null",
                "speakerphone|Speakerphone|f449|null",
                "alarm_volume|Alarm volume|f306|null",
                "call_volume|Call volume|f306|null",
                "music_volume|Music volume|f306|null",
                "ring_volume|Ring volume|f306|null",
                "notification_volume|Notification volume|f306|null",
                "system_volume|System volume|f306|null",
                "accessibility_volume|Accessibility volume|f306|null",
                "dial_tone_volume|Dial tone volume|f306|null",
                "assistant_volume|Assistant volume|f306|null",
                "bluetooth|Bluetooth|f449|null",
                "wifi|Wi-Fi|f449|null",
                "wifi_speed|Wi-Fi speed|f31f|1;Mbps",
                "wifi_frequency|Wi-Fi frequency|f31f|1;MHz",
                "wifi_signal|Wi-Fi signal|f31f|1;dBm",
                "ip_address|IP address|f313|null",
                "ipv6_address|IPv6 address|f313|null",
                "mobile_operator|Mobile operator|f313|null",
                "mobile_data|Mobile data|f449|null",
                "data_roaming|Data roaming|f449|null",
                "mobile_signal|Mobile signal|f31f|1;dBm",
                "light|Light level|f601|null",
                "air_pressure|Air pressure|f31a|null",
                "proximity|Proximity|f31f|1;cm",
                "android_auto|Android Auto|f449|null",
                "car_fuel_level|Car fuel level|f306|null",
                "car_battery_level|Car battery level|f306|null",
                "car_range|Car range|f31f|1;km",
                "car_low_on_energy|Car low on energy|f449|null",
                "car_odometer|Car odometer|f31f|1;km",
                "fold_state|Fold state|f313|null",
                "coordinates|Coordinates|f313|null",
                "distance_to_home|Distance to home|f31f|1;km",
                "at_home|At home|f449|null",
                "current_place|Current place|f313|null",
                "address|Address|f313|null",
                "bluetooth_devices_connected|Bluetooth devices connected|f31f|1;devices",
                "beacon_scanning|Beacon scanning|f449|null",
                "mobile_network_type|Mobile network type|f313|null",
                "sim_2_operator|SIM 2 operator|f313|null",
                "call_state|Call state|f313|null",
                "steps|Steps|f31f|1;steps",
                "activity|Activity|f313|null",
                "sleep_confidence|Sleep confidence|f306|null",
                "sleep_duration|Sleep duration|f31f|1;min",
                "steps_today|Steps today|f31f|1;steps",
                "distance_today|Distance today|f31f|1;km",
                "floors_today|Floors today|f31f|1;floors",
                "elevation_today|Elevation today|f31f|1;m",
                "total_calories_today|Total calories today|f31f|1;kcal",
                "active_calories_today|Active calories today|f31f|1;kcal",
                "hydration_today|Hydration today|f31f|1;L",
                "last_sleep_duration|Last sleep duration|f31f|1;min",
                "last_deep_sleep|Last deep sleep|f31f|1;min",
                "last_light_sleep|Last light sleep|f31f|1;min",
                "last_rem_sleep|Last REM sleep|f31f|1;min",
                "last_awake_time|Last awake time|f31f|1;min",
                "last_fell_asleep|Last fell asleep|f313|null",
                "last_woke_up|Last woke up|f313|null",
                "last_weight|Last weight|f31f|1;kg",
                "last_lean_body_mass|Last lean body mass|f31f|1;kg",
                "last_bone_mass|Last bone mass|f31f|1;kg",
                "last_body_water|Last body water|f31f|1;kg",
                "last_height|Last height|f31f|1;cm",
                "last_basal_metabolic_rate|Last basal metabolic rate|f31f|1;kcal/day",
                "last_vo2_max|Last VO2 max|f31f|1;ml/kg/min",
                "last_body_fat|Last body fat|f306|null",
                "last_heart_rate|Last heart rate|f31f|1;bpm",
                "last_resting_heart_rate|Last resting heart rate|f31f|1;bpm",
                "last_heart_rate_variability|Last heart rate variability|f31f|1;ms",
                "last_breathing_rate|Last breathing rate|f31f|1;breaths/min",
                "last_oxygen_saturation|Last oxygen saturation|f306|null",
                "last_body_temperature|Last body temperature|5005|null",
                "last_systolic_pressure|Last systolic pressure|f31f|1;mmHg",
                "last_diastolic_pressure|Last diastolic pressure|f31f|1;mmHg",
                "last_blood_glucose|Last blood glucose|f31f|1;mmol/l",
                "watch_battery_level|Watch battery level|f306|null",
                "watch_charging|Watch charging|f449|null",
                "watch_on_wrist|Watch on wrist|f449|null",
                "watch_connected|Watch connected|f449|null",
            ),
            PhoneSensor.values().map {
                "${it.id}|${it.deviceLabel}|${Integer.toHexString(it.type.mappedType)}|${it.type.options}"
            },
        )
    }

    @Test
    fun aMeasuredPercentageKeepsOneDecimal() {
        fun sent(reading: SensorReading) = SensorEncoder.encode(PhoneSensor.LAST_BODY_FAT, reading)?.svalue
        assertEquals("18.3", sent(SensorReading.Decimal(18.25001)))
        assertEquals("100.0", sent(SensorReading.Decimal(100.0)))
        assertEquals("55", sent(SensorReading.Percent(55)))
        for (bad in listOf(-0.1, 100.1, Double.NaN)) assertNull(sent(SensorReading.Decimal(bad)))
    }

    @Test
    fun theTypesOfTheListenerSensors() {
        assertEquals(0xF601, SensorDeviceType.LUX.mappedType)
        assertEquals("Lux/Lux", SensorDeviceType.LUX.run { "$replyType/$replySubType" })
        assertEquals(0xF31A, SensorDeviceType.BAROMETER.mappedType)
        assertEquals("General/Barometer", SensorDeviceType.BAROMETER.run { "$replyType/$replySubType" })
    }

    @Test
    fun aUnitHoldsNothingWhichDomoticzWouldChange() {
        assertEquals("1;°", SensorDeviceType.custom("°").options)
        for (unit in listOf("", "a;b", "%", "a+b", "<s>", "a&b", "a\nb")) {
            assertTrue(unit, runCatching { SensorDeviceType.custom(unit) }.isFailure)
        }
    }

    @Test
    fun freeTextIsCleanedAndCut() {
        assertEquals("a b", SensorReading.Words.of(" \ta\u0000 b\n ")?.text)
        assertNull(SensorReading.Words.of(" \n "))
        assertNull(SensorReading.Words.of(null))
        assertEquals(100, SensorReading.Words.of("x".repeat(300))!!.text.length)
        // never half a character
        val emoji = "\uD83D\uDE00"
        assertEquals(emoji.repeat(100), SensorReading.Words.of(emoji.repeat(101))!!.text)
        assertFalse(SensorReading.Words.of("secret").toString().contains("secret"))
    }

    @Test
    fun thresholdsLookAtTheNumberOnly() {
        assertEquals(BigDecimal("1013.2"), SensorValue(0, "1013.2;1").number)
        assertNull(SensorValue(0, "Wi-Fi").number)
        fun moved(old: String, new: String, threshold: Double, relative: Double = 0.0) =
            SendPlan.moved(BigDecimal(old), BigDecimal(new), threshold, relative)
        assertFalse(moved("1013.2", "1013.6", 0.5))
        assertTrue(moved("1013.2", "1012.7", 0.5))
        // ten percent, and at least 5
        assertFalse(moved("10", "14", 5.0, 0.1))
        assertTrue(moved("10", "15", 5.0, 0.1))
        assertFalse(moved("1000", "1099", 5.0, 0.1))
        assertTrue(moved("1000", "900", 5.0, 0.1))
    }

    @Test
    fun idsAndDefaults() {
        assertEquals(PhoneSensor.values().size, PhoneSensor.values().map { it.id }.distinct().size)
        for (sensor in PhoneSensor.values()) assertEquals(sensor, PhoneSensor.of(sensor.id))
        assertEquals(
            listOf(PhoneSensor.BATTERY_LEVEL, PhoneSensor.CHARGING, PhoneSensor.CONNECTION),
            PhoneSensor.values().filter { it.defaultOn },
        )
        assertEquals(PhoneSensor.values().filter { !it.premium }, PhoneSensor.values().filter { it.defaultOn })
    }
}
