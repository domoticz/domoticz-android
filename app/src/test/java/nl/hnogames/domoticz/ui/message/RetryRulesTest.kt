package nl.hnogames.domoticz.ui.message

import nl.hnogames.domoticzapi.DomoticzValues
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class RetryRulesTest {
    private val lamp = RetryDevice(
        "Lamp", false, DomoticzValues.Device.Type.Value.ON_OFF, DomoticzValues.Device.Type.Name.ON_OFF,
        "Light/Switch", "Switch", false, 0, 0.0, null, 0, "Off", false,
    )

    @Test
    fun onlyACommandWhichWasNotSentIsOfferedAgain() {
        for (kind in CommandFailure.Kind.values()) {
            assertEquals(kind.name, kind == CommandFailure.Kind.NOT_SENT,
                RetryRules.offered(RetryCommand.SWITCH, kind, lamp))
        }
    }

    @Test
    fun whatActsAgainOrIsGuardedIsNeverOffered() {
        fun offered(command: RetryCommand, device: RetryDevice) =
            RetryRules.offered(command, CommandFailure.Kind.NOT_SENT, device)
        val never = setOf(RetryCommand.PUSH, RetryCommand.BLIND_STOP)
        for (command in RetryCommand.values()) assertEquals(command.name, command !in never, offered(command, lamp))

        for (name in listOf(
            DomoticzValues.Device.Type.Name.DOORBELL, DomoticzValues.Device.Type.Name.PUSH_ON_BUTTON,
            DomoticzValues.Device.Type.Name.PUSH_OFF_BUTTON,
        )) assertFalse(name, offered(RetryCommand.SWITCH, lamp.copy(switchType = name)))
        for (type in listOf(DomoticzValues.Scene.Type.GROUP, DomoticzValues.Scene.Type.SCENE)) {
            assertFalse(type, offered(RetryCommand.FAVORITE, lamp.copy(type = type)))
        }
        assertFalse(offered(RetryCommand.SWITCH, lamp.copy(isProtected = true)))
        assertFalse(offered(RetryCommand.SWITCH, lamp.copy(
            switchTypeVal = DomoticzValues.Device.Type.Value.DOORLOCK,
            switchType = DomoticzValues.Device.Type.Name.DOORLOCK)))
        assertFalse(offered(RetryCommand.MODE, lamp.copy(subType = DomoticzValues.Device.SubType.Name.SECURITYPANEL)))
    }

    private class Run(val before: RetryDevice) {
        var standing = RetryStanding.OPEN
        var found: ((RetryDevice?) -> Unit)? = null
        var failed: (() -> Unit)? = null
        var reads = 0
        var sent = 0
        var changed = 0
        var unread = 0
        val retry = Retry(before, { standing }, { f, e -> reads++; found = f; failed = e }, { sent++ },
            { changed++ }, { unread++ })

        fun outcome() = listOf(sent, changed, unread)
    }

    @Test
    fun nothingIsSentWithoutATapAndTwoTapsSendOnce() {
        val run = Run(lamp)
        assertEquals(0, run.reads)
        run.retry.tap()
        run.retry.tap()
        run.found!!(lamp.copy())
        run.retry.tap()
        assertEquals(1, run.reads)
        assertEquals(listOf(1, 0, 0), run.outcome())
    }

    @Test
    fun aChangedOrMissingDeviceIsNotSentTo() {
        for (now in listOf(lamp.copy(on = true), lamp.copy(level = 3), lamp.copy(name = "Other"), null)) {
            val run = Run(lamp)
            run.retry.tap()
            run.found!!(now)
            assertEquals(listOf(0, 1, 0), run.outcome())
        }
    }

    @Test
    fun aReadWhichFailsSendsNothing() {
        val run = Run(lamp)
        run.retry.tap()
        run.failed!!()
        assertEquals(listOf(0, 0, 1), run.outcome())
    }

    @Test
    fun leavingIsSilentAndANewerCommandIsTold() {
        for ((standing, told) in listOf(RetryStanding.GONE to 0, RetryStanding.OVERTAKEN to 1)) {
            val atTap = Run(lamp)
            atTap.standing = standing
            atTap.retry.tap()
            assertEquals(0, atTap.reads)
            assertEquals(listOf(0, told, 0), atTap.outcome())

            val whileReading = Run(lamp)
            whileReading.retry.tap()
            whileReading.standing = standing
            whileReading.found!!(lamp)
            assertEquals(listOf(0, told, 0), whileReading.outcome())
        }
    }

    @Test
    fun aNewerCommandForTheSameDeviceOvertakes() {
        val count = CommandCount()
        val first = count.next(1)
        assertTrue(count.newest(1, first))
        count.next(2)
        assertTrue(count.newest(1, first))
        count.next(1)
        assertFalse(count.newest(1, first))
    }

    @Test
    fun noNameIsInTheTextOfADevice() = assertEquals("RetryDevice", lamp.toString())

    @Test
    fun noSecondSendCarriesAPasscode() {
        val main = File("src/main/java/nl/hnogames/domoticz")
        val sites = mapOf(
            "fragments/Switches.java" to 6, "fragments/Dashboard.java" to 6, "fragments/Plan.java" to 6,
            "fragments/SensorCardsFragment.kt" to 1, "ui/ThermostatCommands.kt" to 3,
            "ui/device/color/ColorCommands.kt" to 3,
        )
        for ((path, count) in sites) {
            val source = File(main, path).readText()
            val calls = Regex("""TryAgain\.sending\([^;{]*?(\{[^}]*\}|\)\s*->[^;]*;)""").findAll(source)
                .map { it.value }.toList()
            assertEquals(path, count, source.split("TryAgain.sending(").size - 1)
            assertEquals(path, count, calls.size)
            calls.forEach { assertFalse("$path: $it", it.contains("password")) }
        }
    }
}
