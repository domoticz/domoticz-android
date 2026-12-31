package nl.hnogames.domoticz.sensors.source

import android.content.Context
import nl.hnogames.domoticz.sensors.health
import nl.hnogames.domoticz.sensors.HomeRule
import nl.hnogames.domoticz.sensors.LocationRule
import nl.hnogames.domoticz.sensors.PhoneSensor
import nl.hnogames.domoticz.sensors.PlaceRule
import nl.hnogames.domoticz.sensors.Position
import nl.hnogames.domoticz.sensors.SensorReading
import nl.hnogames.domoticz.sensors.SensorText
import nl.hnogames.domoticz.sensors.SensorStore
import nl.hnogames.domoticzapi.Utils.ServerMatch
import nl.hnogames.domoticzapi.Utils.ServerUtil
import java.time.ZoneId

/** Remembers that the phone told a battery current once. */
interface CurrentNote {
    fun seen(): Boolean
    fun note()
}

/** For as long as the process lives. */
class MemoryCurrentNote : CurrentNote {
    private var noted = false
    override fun seen() = noted
    override fun note() {
        noted = true
    }
}

/** Reads one sensor at a time, so that a phone which fails on one still gives the others. */
class SensorReader(
    private val source: PhoneSource,
    private val system: SystemSource = object : SystemSource {},
    private val screen: ScreenSource = object : ScreenSource {},
    private val audio: AudioSource = object : AudioSource {},
    private val network: NetworkSource = object : NetworkSource {},
    private val motion: MotionSource = object : MotionSource {},
    private val current: CurrentNote = MemoryCurrentNote(),
    private val location: LocationSource = object : LocationSource {},
    private val home: HomeSource = object : HomeSource {},
    private val places: PlaceSource = object : PlaceSource {},
    private val addresses: AddressSource = object : AddressSource {},
    private val events: EventSource = object : EventSource {},
    private val watch: WatchSource = object : WatchSource {},
    private val health: HealthSource = object : HealthSource {},
    private val zone: () -> ZoneId = ZoneId::systemDefault,
) {
    /** Whether there is a position; a location sensor can have nothing to say with one. */
    fun located(): Boolean = location.fix() != null

    /** What Domoticz said about home, asked for when first wanted. */
    fun homeAnswer(): HomeAnswer? = home.home()

    fun addressOutcome(): AddressLookup? = addresses.outcome()

    /** What the watch told, or why not; null when it was not asked. */
    fun watchState(): WatchState? = watch.state()

    /** The same phone with another answer about home. */
    fun withHome(home: HomeSource) = SensorReader(
        source, system, screen, audio, network, motion, current, location, home, places, addresses, events, watch, health, zone,
    )

    private fun fromHome(reading: (Fix, Position) -> SensorReading): SensorReading? {
        val fix = location.fix() ?: return null
        val at = home.home()?.home ?: return null
        return reading(fix, at)
    }

    private fun battery(): BatteryRaw? = source.battery()?.takeIf { it.present }

    private fun traffic(traffic: Traffic): SensorReading? = system.traffic(traffic)?.let(SystemMapping::megabytes)

    private fun volume(stream: VolumeStream): SensorReading? = audio.volume(stream)?.let(ScreenMapping::volume)

    private fun flag(on: Boolean?): SensorReading? = on?.let { SensorReading.Flag(it) }

    private fun motionOf(sensor: PhoneSensor): Motion? = when (sensor) {
        PhoneSensor.LIGHT -> Motion.LIGHT
        PhoneSensor.AIR_PRESSURE -> Motion.PRESSURE
        PhoneSensor.PROXIMITY -> Motion.PROXIMITY
        PhoneSensor.FOLD_STATE -> Motion.HINGE
        PhoneSensor.STEPS -> Motion.STEPS
        else -> null
    }

    /** To be called before reading several, so that the slow ones are waited for only once. */
    fun prepare(sensors: Collection<PhoneSensor>) {
        val motions = sensors.mapNotNull(::motionOf).toSet()
        try {
            if (motions.isNotEmpty()) motion.prepare(motions)
            watch.prepare(sensors)
            health.prepare(sensors)
        } catch (e: RuntimeException) {
            // some phones refuse a system service
        } catch (e: LinkageError) {
            // and some lack what their Android version should have
        }
    }

    /** No look-up while the phone is still by where the sent address was looked up, at [since]. */
    private fun address(since: String?): SensorReading? {
        val fix = location.fix() ?: return null
        val at = LocationRule.text(fix)
        val accuracy = fix.accuracy ?: 0f
        if (since != null && !LocationRule.moved(since, at, accuracy)) return null
        val line = SensorReading.Words.of(addresses.address(fix))?.text ?: return null
        return SensorReading.Place(line, accuracy, at)
    }

    /** The place which was told [before] is kept for a while, see [PlaceRule]. */
    private fun place(before: String?): SensorReading? {
        val fix = location.fix() ?: return null
        val all = places.places() ?: return null
        // more places can have one name: any of them can be the one which was told
        val kept = all.filter { SensorReading.Words.of(it.name)?.text == before }
        return SensorReading.Words.of(PlaceRule.current(all, fix, kept)?.name ?: AWAY)
    }

    /**
     * Null when the sensor cannot be read now. [addressAt] is where the address which was sent was looked up,
     * [before] is what was sent.
     */
    fun read(sensor: PhoneSensor, addressAt: String? = null, before: String? = null): SensorReading? = try {
        when (sensor) {
            PhoneSensor.BATTERY_LEVEL -> battery()?.let(PhoneMapping::level)
            PhoneSensor.CHARGING -> battery()?.let(PhoneMapping::charging)
            PhoneSensor.CONNECTION -> source.network()?.let(PhoneMapping::connection)
            PhoneSensor.CHARGER -> battery()?.let(PhoneMapping::charger)
            PhoneSensor.BATTERY_TEMPERATURE -> battery()?.let(PhoneMapping::temperature)
            PhoneSensor.BATTERY_HEALTH -> battery()?.let(PhoneMapping::health)
            PhoneSensor.FREE_STORAGE -> source.freeBytes()?.let(PhoneMapping::freeStorage)
            PhoneSensor.RINGER -> source.ringerMode()?.let(PhoneMapping::ringer)
            PhoneSensor.DO_NOT_DISTURB -> source.interruptionFilter()?.let(PhoneMapping::doNotDisturb)
            PhoneSensor.DO_NOT_DISTURB_MODE -> source.interruptionFilter()?.let(PhoneMapping::doNotDisturbMode)
            PhoneSensor.UNRESTRICTED_BATTERY -> flag(system.unrestrictedBattery())
            PhoneSensor.POWER_SAVING -> source.powerSaving()?.let { SensorReading.Flag(it) }
            PhoneSensor.NEXT_ALARM -> source.nextAlarm()?.let { PhoneMapping.alarm(it, zone()) }
            PhoneSensor.BATTERY_STATE -> battery()?.let(SystemMapping::batteryState)
            PhoneSensor.BATTERY_POWER -> battery()?.let { battery ->
                system.batteryCurrent()?.let {
                    if (SystemMapping.measures(it)) current.note()
                    SystemMapping.batteryPower(it, battery.voltage, battery.status, current.seen())
                }
            }
            PhoneSensor.CHARGE_TIME_LEFT -> system.chargeTime()?.let { millis ->
                battery()?.let { SystemMapping.chargeTime(it.status, millis, it.scale > 0 && it.level >= it.scale) }
            }
            PhoneSensor.BATTERY_CYCLES -> battery()?.let { SystemMapping.cycles(it.cycles) }
            PhoneSensor.ANDROID_VERSION -> SensorReading.Words.of(system.androidVersion())
            PhoneSensor.SECURITY_PATCH -> SensorReading.Words.of(system.securityPatch())
            PhoneSensor.APP_VERSION -> SensorReading.Words.of(system.appVersion())
            PhoneSensor.APP_DATA_RECEIVED -> traffic(Traffic.APP_RECEIVED)
            PhoneSensor.APP_DATA_SENT -> traffic(Traffic.APP_SENT)
            PhoneSensor.APP_MEMORY -> system.memory()?.let(SystemMapping::memory)
            PhoneSensor.APP_INACTIVE -> system.appInactive()?.let { SensorReading.Flag(it) }
            PhoneSensor.APP_STANDBY_GROUP -> system.standbyBucket()?.let(SystemMapping::standbyGroup)
            PhoneSensor.LAST_RESTART -> system.startedAt()?.let { SystemMapping.startedAt(it, zone()) }
            PhoneSensor.TIME_ZONE -> SensorReading.Words.of(zone().id)
            PhoneSensor.WORK_PROFILE -> system.workProfile()?.let { SensorReading.Flag(it) }
            PhoneSensor.FREE_MEMORY_CARD_STORAGE -> system.cardFreeBytes()?.let(PhoneMapping::freeStorage)
            PhoneSensor.MOBILE_DATA_RECEIVED -> traffic(Traffic.MOBILE_RECEIVED)
            PhoneSensor.MOBILE_DATA_SENT -> traffic(Traffic.MOBILE_SENT)
            PhoneSensor.TOTAL_DATA_RECEIVED -> traffic(Traffic.TOTAL_RECEIVED)
            PhoneSensor.TOTAL_DATA_SENT -> traffic(Traffic.TOTAL_SENT)
            PhoneSensor.DOZE -> flag(system.dozing())
            PhoneSensor.SCREEN_ON -> flag(screen.screenOn())
            PhoneSensor.PHONE_LOCKED -> flag(screen.deviceLocked())
            PhoneSensor.LOCK_SCREEN_SHOWING -> flag(screen.keyguardShowing())
            PhoneSensor.SCREEN_LOCK_SET -> flag(screen.deviceSecure())
            PhoneSensor.LOCK_SCREEN_SECURED -> flag(screen.keyguardSecure())
            PhoneSensor.SCREEN_BRIGHTNESS -> screen.brightness()?.let { ScreenMapping.brightness(it, screen.brightnessMax(), screen.brightnessMin()) }
            PhoneSensor.SCREEN_TIMEOUT -> screen.timeoutMillis()?.let(ScreenMapping::timeout)
            PhoneSensor.SCREEN_ORIENTATION -> screen.display()?.let(ScreenMapping::orientation)
            PhoneSensor.SCREEN_ROTATION -> screen.display()?.let(ScreenMapping::rotation)
            PhoneSensor.ACCENT_COLOUR -> screen.accentColor()?.let(ScreenMapping::color)
            PhoneSensor.NFC -> flag(screen.nfcOn())
            PhoneSensor.AUDIO_MODE -> audio.mode()?.let(ScreenMapping::audioMode)
            PhoneSensor.HEADPHONES -> audio.outputs()?.let(ScreenMapping::headphones)
            PhoneSensor.MICROPHONE_MUTED -> flag(audio.microphoneMuted())
            PhoneSensor.MUSIC_PLAYING -> flag(audio.musicPlaying())
            PhoneSensor.SPEAKERPHONE -> audio.mode()?.let { ScreenMapping.speakerphone(it, audio::speakerphone) }
            PhoneSensor.ALARM_VOLUME -> volume(VolumeStream.ALARM)
            PhoneSensor.CALL_VOLUME -> volume(VolumeStream.CALL)
            PhoneSensor.MUSIC_VOLUME -> volume(VolumeStream.MUSIC)
            PhoneSensor.RING_VOLUME -> volume(VolumeStream.RING)
            PhoneSensor.NOTIFICATION_VOLUME -> volume(VolumeStream.NOTIFICATION)
            PhoneSensor.SYSTEM_VOLUME -> volume(VolumeStream.SYSTEM)
            PhoneSensor.ACCESSIBILITY_VOLUME -> volume(VolumeStream.ACCESSIBILITY)
            PhoneSensor.DIAL_TONE_VOLUME -> volume(VolumeStream.DIAL_TONE)
            PhoneSensor.ASSISTANT_VOLUME -> volume(VolumeStream.ASSISTANT)
            PhoneSensor.BLUETOOTH -> flag(network.bluetoothOn())
            PhoneSensor.WIFI_ON -> flag(network.wifiOn())
            PhoneSensor.WIFI_SPEED -> network.wifi()?.let(NetworkMapping::wifiSpeed)
            PhoneSensor.WIFI_FREQUENCY -> network.wifi()?.let(NetworkMapping::wifiFrequency)
            PhoneSensor.WIFI_SIGNAL -> network.wifi()?.let(NetworkMapping::wifiSignal)
            PhoneSensor.IP_ADDRESS -> network.addresses()?.let(NetworkMapping::ipv4)
            PhoneSensor.IPV6_ADDRESS -> network.addresses()?.let(NetworkMapping::ipv6)
            PhoneSensor.MOBILE_OPERATOR -> SensorReading.Words.of(network.operatorName())
            PhoneSensor.MOBILE_DATA -> flag(network.mobileDataOn())
            PhoneSensor.DATA_ROAMING -> flag(network.dataRoamingOn())
            PhoneSensor.MOBILE_SIGNAL -> network.mobileSignals()?.let(NetworkMapping::mobileSignal)
            PhoneSensor.LIGHT -> motion.value(Motion.LIGHT)?.let(NetworkMapping::light)
            PhoneSensor.AIR_PRESSURE -> motion.value(Motion.PRESSURE)?.let(NetworkMapping::pressure)
            PhoneSensor.PROXIMITY -> motion.value(Motion.PROXIMITY)?.let(NetworkMapping::proximity)
            PhoneSensor.ANDROID_AUTO -> network.carConnection()?.let(NetworkMapping::car)
            PhoneSensor.CAR_FUEL_LEVEL, PhoneSensor.CAR_BATTERY_LEVEL, PhoneSensor.CAR_RANGE,
            PhoneSensor.CAR_LOW_ENERGY, PhoneSensor.CAR_ODOMETER,
            -> events.event(sensor)?.let { CarMapping.reading(sensor, it) }
            PhoneSensor.FOLD_STATE -> motion.value(Motion.HINGE)?.let(NetworkMapping::fold)
            PhoneSensor.COORDINATES -> location.fix()?.let { SensorReading.Place(LocationRule.text(it), it.accuracy ?: 0f) }
            PhoneSensor.ADDRESS -> address(addressAt)
            PhoneSensor.DISTANCE_HOME -> fromHome { fix, at -> SensorReading.Decimal(HomeRule.kilometres(fix, at)) }
            PhoneSensor.AT_HOME -> fromHome(HomeRule::atHome)
            PhoneSensor.CURRENT_PLACE -> place(before)
            PhoneSensor.BLUETOOTH_DEVICES -> network.bluetoothDevices()?.let { SensorReading.Whole(it.toLong()) }
            PhoneSensor.BEACON_SCANNING -> flag(network.beaconScanning())
            PhoneSensor.CALL_STATE -> network.callState()?.let(PhoneMapping::callState)
            PhoneSensor.STEPS -> motion.value(Motion.STEPS)?.let(NetworkMapping::steps)
            PhoneSensor.STEPS_TODAY, PhoneSensor.DISTANCE_TODAY, PhoneSensor.FLOORS_TODAY,
            PhoneSensor.ELEVATION_TODAY, PhoneSensor.TOTAL_CALORIES_TODAY, PhoneSensor.ACTIVE_CALORIES_TODAY,
            PhoneSensor.HYDRATION_TODAY, PhoneSensor.LAST_SLEEP_DURATION, PhoneSensor.LAST_DEEP_SLEEP,
            PhoneSensor.LAST_LIGHT_SLEEP, PhoneSensor.LAST_REM_SLEEP, PhoneSensor.LAST_AWAKE_TIME,
            PhoneSensor.LAST_FELL_ASLEEP, PhoneSensor.LAST_WOKE_UP,
            PhoneSensor.LAST_WEIGHT, PhoneSensor.LAST_LEAN_MASS,
            PhoneSensor.LAST_BONE_MASS, PhoneSensor.LAST_BODY_WATER,
            PhoneSensor.LAST_HEIGHT, PhoneSensor.LAST_BASAL_METABOLIC_RATE,
            PhoneSensor.LAST_VO2_MAX, PhoneSensor.LAST_BODY_FAT,
            PhoneSensor.LAST_HEART_RATE, PhoneSensor.LAST_RESTING_HEART_RATE,
            PhoneSensor.LAST_HEART_RATE_VARIABILITY, PhoneSensor.LAST_BREATHING_RATE,
            PhoneSensor.LAST_OXYGEN_SATURATION, PhoneSensor.LAST_BODY_TEMPERATURE,
            PhoneSensor.LAST_SYSTOLIC_PRESSURE, PhoneSensor.LAST_DIASTOLIC_PRESSURE,
            PhoneSensor.LAST_BLOOD_GLUCOSE,
            -> sensor.health?.let(health::reading)
            PhoneSensor.ACTIVITY -> events.event(sensor)?.let(MovementMapping::activity)
            PhoneSensor.SLEEP_CONFIDENCE -> events.event(sensor)?.let { SensorReading.Percent(it.toInt()) }
            PhoneSensor.SLEEP_DURATION -> events.event(sensor)?.let { SensorReading.Whole(it) }
            PhoneSensor.NETWORK_TYPE -> network.dataNetworkType()?.let(PhoneMapping::networkType)
            PhoneSensor.WATCH_BATTERY_LEVEL -> watch.state()?.answer?.battery?.let { SensorReading.Percent(it) }
            PhoneSensor.WATCH_CHARGING -> flag(watch.state()?.answer?.charging)
            PhoneSensor.WATCH_ON_WRIST -> flag(watch.state()?.answer?.onWrist)
            PhoneSensor.WATCH_CONNECTED -> flag(watch.state()?.connected)
            PhoneSensor.SIM_2_OPERATOR -> network.secondSimOperator()?.let {
                if (it.isEmpty()) SensorReading.Text(SensorText.NONE) else SensorReading.Words.of(it)
            }
        }
    } catch (e: RuntimeException) {
        // some phones refuse a system service
        null
    } catch (e: LinkageError) {
        // and some lack what their Android version should have
        null
    }

    /** What the last run knew about the chosen server. */
    private class PageHome(context: Context) : HomeSource {
        private val app = context.applicationContext

        override fun home(): HomeAnswer? {
            val chosen = SensorStore.of(app).state()?.server ?: return null
            val server = ServerMatch.find(ServerUtil(app).serverList.orEmpty(), chosen.id, chosen.name) ?: return null
            return LastRunHome.last(server.homeKey)
        }
    }

    companion object {
        private const val AWAY = "Away"

        /** A reader of this phone. Only a run gives sources which ask the phone or the server. */
        fun of(
            context: Context, location: LocationSource = LastRunLocation,
            home: HomeSource = PageHome(context),
            addresses: AddressSource = LastRunAddress,
            watch: WatchSource = LastRunWatch,
            health: HealthSource = LinkHealth(HealthConnect.link(context)),
        ) = SensorReader(
            AndroidPhoneSource(context), AndroidSystemSource(context), AndroidScreenSource(context),
            AndroidAudioSource(context), network = AndroidNetworkSource(context), motion = OneShotSensor(context),
            current = SensorStore.of(context).let { store ->
                object : CurrentNote {
                    override fun seen() = store.currentSeen()
                    override fun note() = store.noteCurrent()
                }
            },
            location = location,
            home = home,
            places = RoutinePlaces(context),
            addresses = addresses,
            watch = watch,
            health = health,
            events = SensorStore.of(context).let { store ->
                object : EventSource {
                    override fun event(sensor: PhoneSensor) = store.event(sensor)
                }
            },
        )
    }
}
