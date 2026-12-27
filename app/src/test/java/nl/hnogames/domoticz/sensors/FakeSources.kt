package nl.hnogames.domoticz.sensors

import nl.hnogames.domoticz.sensors.source.AudioSource
import nl.hnogames.domoticz.sensors.source.DisplayRaw
import nl.hnogames.domoticz.sensors.source.ScreenSource
import nl.hnogames.domoticz.sensors.source.SystemSource
import nl.hnogames.domoticz.sensors.source.Traffic
import nl.hnogames.domoticz.sensors.source.VolumeRaw
import nl.hnogames.domoticz.sensors.source.VolumeStream

internal class FakeSystem : SystemSource {
    override fun batteryCurrent() = -500_000
    override fun chargeTime() = 90_000L
    override fun androidVersion() = "16"
    override fun securityPatch() = "2026-12-05"
    override fun appVersion() = "9.9"
    override fun traffic(traffic: Traffic) = if (traffic == Traffic.MOBILE_SENT) -1L else 1_500_000L
    override fun memory() = 1000L
    override fun appInactive() = false
    override fun standbyBucket() = 10
    override fun startedAt() = 60_000L
    override fun workProfile() = true
    override fun cardFreeBytes() = 2_500_000_000L
    override fun dozing() = false
    override fun unrestrictedBattery() = true
}

internal class FakeScreen : ScreenSource {
    override fun screenOn() = true
    override fun deviceLocked() = false
    override fun keyguardShowing() = false
    override fun deviceSecure() = true
    override fun keyguardSecure() = true
    override fun brightness() = 128
    override fun brightnessMax() = 255
    override fun timeoutMillis() = 30_000
    override fun display() = DisplayRaw(1080, 2400, 1)
    override fun accentColor() = 0xFF12AB34.toInt()
    override fun nfcOn() = true
}

internal class FakeAudio : AudioSource {
    override fun mode() = 3
    override fun outputs() = listOf(2, 8)
    override fun microphoneMuted() = false
    override fun musicPlaying() = true
    override fun speakerphone() = false
    override fun volume(stream: VolumeStream) = VolumeRaw(1, 3)
}
