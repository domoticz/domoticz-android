package nl.hnogames.domoticz.sensors

import nl.hnogames.domoticzapi.Containers.HardwareInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random

class SensorIdentityTest {
    private val code = "a1b2c3"
    private val ref = DeviceRef(5, 2, "General", "Percentage")

    private fun listed(
        idx: Int = 5,
        hardwareIdx: Int = 2,
        hardwareName: String = "Phone sensors: Pixel [a1b2c3]",
        name: String = "Pixel Battery level",
        type: String = "General",
        subType: String = "Percentage",
    ) = ListedDevice(idx, hardwareIdx, hardwareName, name, type, subType)

    private fun check(vararg devices: ListedDevice) =
        SensorIdentity.check(ref, "Pixel Battery level", code, devices.toList())

    @Test
    fun aCodeIsSixLettersOrDigits() {
        assertTrue(SensorIdentity.newCode(Random(1)).matches(Regex("[a-z0-9]{6}")))
    }

    @Test
    fun namesCarryThePhoneAndTheCode() {
        assertEquals("Phone sensors: Pixel [a1b2c3]", SensorIdentity.hardwareName("Pixel", code))
        assertEquals("Pixel Battery level", SensorIdentity.deviceName("Pixel", PhoneSensor.BATTERY_LEVEL))
        assertEquals(code, SensorIdentity.codeOf(SensorIdentity.hardwareName("Pixel", code)))
    }

    @Test
    fun aPhoneNameIsMadeFitForADeviceName() {
        assertEquals("Ann's \"old\" [work] \uD83D\uDCF1", SensorIdentity.cleanName(" Ann's \"old\" [work] \uD83D\uDCF1 "))
        assertEquals("b x", SensorIdentity.cleanName("\$ <b>\n x"))
        assertEquals("Phone", SensorIdentity.cleanName("  \$<> "))
        assertEquals("x".repeat(40), SensorIdentity.cleanName("x".repeat(60)))
        // the 40th character is not cut in half
        assertEquals("x".repeat(39) + "\uD83D\uDCF1", SensorIdentity.cleanName("x".repeat(39) + "\uD83D\uDCF1yz"))
        val bracketed = SensorIdentity.hardwareName("Pixel [zzzzzz]", code)
        assertEquals(code, SensorIdentity.codeOf(bracketed))
    }

    @Test
    fun hardwareIsToldApartByItsCodeAlsoWithTheSamePhoneName() {
        val own = HardwareInfo(1, SensorIdentity.hardwareName("Pixel", code), 15)
        val twin = HardwareInfo(2, SensorIdentity.hardwareName("Pixel", "zzzzzz"), 15)
        val renamed = HardwareInfo(3, "My phone [garage]", 15)
        val all = listOf(renamed, twin, own)
        assertEquals(own, SensorIdentity.ownHardware(all, code))
        assertEquals(listOf(twin), SensorIdentity.foreignHardware(all, code))
        assertNull(SensorIdentity.ownHardware(listOf(twin, renamed), code))
    }

    @Test
    fun aDeviceStaysOwnAfterARename() {
        assertEquals(Ownership.OWN, check(listed()))
        assertEquals(Ownership.OWN, check(listed(name = "Battery")))
        assertEquals(Ownership.OWN, check(listed(hardwareName = "My phone")))
    }

    @Test
    fun theUsersOwnDeviceAtTheStoredIdxIsNotOwn() {
        // a restored database: same idx, hardware idx and type, but neither our code nor our name
        assertEquals(Ownership.DIFFERENT, check(listed(name = "Kitchen", hardwareName = "Dummy")))
    }

    @Test
    fun aNameLosesWhatTheServerWouldDecodeAgain() {
        assertEquals("100 pure", SensorIdentity.cleanName("100% pure"))
        assertEquals("A41B", SensorIdentity.cleanName("A%41+B"))
        assertEquals("Phone", SensorIdentity.cleanName("%+"))
    }

    @Test
    fun anotherDeviceAtTheSameIdxIsNotOwn() {
        assertEquals(Ownership.DIFFERENT, check(listed(hardwareIdx = 3)))
        assertEquals(Ownership.DIFFERENT, check(listed(type = "Temp")))
        assertEquals(Ownership.DIFFERENT, check(listed(subType = "Text")))
        assertEquals(Ownership.DIFFERENT, check(listed(hardwareName = "Phone sensors: Pixel [zzzzzz]")))
    }

    @Test
    fun aSceneNeverStandsInForADevice() {
        assertEquals(Ownership.MISSING, check())
        assertEquals(Ownership.MISSING, check(listed(type = "Scene"), listed(idx = 6)))
        assertEquals(Ownership.OWN, check(listed(type = "Group"), listed()))
    }

    @Test
    fun aDeviceWithALostReplyIsFoundByItsNameAndType() {
        val name = SensorIdentity.deviceName("Pixel", PhoneSensor.BATTERY_LEVEL)
        fun find(vararg devices: ListedDevice) =
            SensorIdentity.existingDevice(devices.toList(), 2, name, PhoneSensor.BATTERY_LEVEL)?.idx
        assertEquals(5, find(listed()))
        assertNull(find(listed(hardwareIdx = 3)))
        assertNull(find(listed(name = "other")))
        assertNull(find(listed(subType = "Text")))
        assertNull(find(listed(type = "Scene")))
    }
}
