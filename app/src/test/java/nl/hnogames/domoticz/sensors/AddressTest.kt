package nl.hnogames.domoticz.sensors

import nl.hnogames.domoticz.sensors.source.Fix
import nl.hnogames.domoticz.sensors.source.LocationSource
import nl.hnogames.domoticz.sensors.source.PhoneSource
import nl.hnogames.domoticz.sensors.source.RunAddress
import nl.hnogames.domoticz.sensors.source.SensorReader
import nl.hnogames.domoticz.sensors.source.within
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AddressTest {
    private val none = object : PhoneSource {
        override fun battery() = null
        override fun network() = null
        override fun freeBytes() = null
        override fun ringerMode() = null
        override fun interruptionFilter() = null
        override fun powerSaving() = null
        override fun nextAlarm() = null
    }

    private var lookups = 0
    private var fix = Fix(10.0, 20.0, 10f, 0)

    private fun reader(answer: () -> String?) = SensorReader(
        object : PhoneSource by none {},
        location = object : LocationSource {
            override fun fix() = this@AddressTest.fix
        },
        addresses = RunAddress({
            lookups++
            answer()
        }),
    )

    private fun value(reader: SensorReader, since: String? = null) =
        reader.read(PhoneSensor.ADDRESS, since)?.let { SensorEncoder.encode(PhoneSensor.ADDRESS, it) }

    @Test
    fun anAddressIsOneLineOfAtMost100CharactersWithWhereItWasLookedUp() {
        val value = value(reader { "a".repeat(150) })!!
        assertEquals(100, value.svalue.length)
        assertEquals("10.00000, 20.00000", value.addressAt)
    }

    @Test
    fun aFailureATimeoutAndAnEmptyAnswerGiveNoReading() {
        assertNull(value(reader { throw java.io.IOException() }))
        assertNull(value(reader { within(20) { Thread.sleep(2_000); "late" } }))
        assertNull(value(reader { "" }))
        assertNull(value(reader { null }))
    }

    @Test
    fun nothingIsLookedUpWithin100MetresOfTheSentAddress() {
        assertNull(value(reader { "Street 1" }, "10.00050, 20.00000"))
        assertEquals(0, lookups)
        assertEquals("Street 1", value(reader { "Street 1" }, "10.00100, 20.00000")!!.svalue)
        assertEquals(1, lookups)
    }

    @Test
    fun aRunLooksUpOnce() {
        val reader = reader { "Street 1" }
        value(reader)
        value(reader)
        assertEquals(1, lookups)
    }
}
