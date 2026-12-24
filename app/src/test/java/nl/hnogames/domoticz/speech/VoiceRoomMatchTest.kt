package nl.hnogames.domoticz.speech

import nl.hnogames.domoticz.ui.device.DeviceFamily
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class VoiceRoomMatchTest {
    private val en = Locale.ENGLISH
    private val patterns = mapOf(
        VoiceIntent.ON to listOf("turn on {name}", "turn {name} on"),
        VoiceIntent.OFF to listOf("turn off {name}", "turn {name} off"),
        VoiceIntent.LEVEL to listOf("set {name} to {value}"),
    )
    private val rooms = mapOf(
        VoiceRoomScope.LIGHTS to listOf("{name} lights", "lights in {name}", "all lights in {name}", "all {name} lights"),
        VoiceRoomScope.ALL to listOf("everything in {name}"),
    )
    private val plain = VoiceGrammar(patterns, setOf("the", "please"), "on", "off", en, VoiceTestWords.words, VoiceTestWords.units)
    private val grammar = VoiceGrammar(patterns, setOf("the", "please"), "on", "off", en, VoiceTestWords.words, VoiceTestWords.units, rooms)

    private val kitchen = VoiceRoom(2, "Kitchen")
    private val garage = VoiceRoom(3, "Garage")

    private fun cand(
        idx: Int, name: String, family: DeviceFamily = DeviceFamily.DIMMER, rooms: List<Int> = emptyList(),
        kind: VoiceTargetKind = VoiceTargetKind.DEVICE, refused: VoiceRefusal? = null,
    ) = VoiceCandidate(VoiceKey(kind, idx), name, family, refused, null, false, rooms)

    private val lamp = cand(1, "Ceiling", rooms = listOf(2))

    private fun plan(
        vararg heard: String, devices: List<VoiceCandidate> = listOf(lamp), places: List<VoiceRoom> = listOf(kitchen, garage),
        g: VoiceGrammar = grammar,
    ) = VoiceInterpreter.interpret(heard.toList(), g, VoiceCatalog(null, devices, 0L, rooms = places), en)

    private fun ran(p: VoicePlan) = (p as VoicePlan.Room).result as VoiceRoomPlan.Ready

    @Test fun anExactRoomRunsItsLights() {
        for (phrase in listOf("turn on the kitchen", "turn on the kitchen lights", "turn all lights in the kitchen on", "turn on all kitchen lights")) {
            val p = plan(phrase)
            assertEquals(phrase, VoiceRoomScope.LIGHTS, ran(p).scope)
            assertEquals(phrase, true, (p as VoicePlan.Room).on)
        }
        assertEquals(false, (plan("kitchen lights off") as VoicePlan.Room).on)
    }

    @Test fun everythingAndAFuzzyNameOnlyAsk() {
        val all = plan("turn off everything in the kitchen") as VoicePlan.Ask
        assertEquals(listOf(VoiceRoomChoice(kitchen, VoiceRoomScope.ALL)), all.rooms)
        assertTrue(all.choices.isEmpty())
        val fuzzy = plan("turn on the kitchin") as VoicePlan.Ask
        assertEquals(listOf(VoiceRoomChoice(kitchen, VoiceRoomScope.LIGHTS)), fuzzy.rooms)
    }

    @Test fun anExactDeviceGroupOrSceneWins() {
        val device = cand(5, "Kitchen")
        assertEquals(device.key, (plan("turn on kitchen", devices = listOf(lamp, device)) as VoicePlan.Run).steps.single().key)
        val group = cand(6, "Kitchen lights", DeviceFamily.GROUP, kind = VoiceTargetKind.GROUP)
        assertEquals(group.key, (plan("turn kitchen lights on", devices = listOf(lamp, group)) as VoicePlan.Run).steps.single().key)
        val scene = cand(7, "Kitchen", DeviceFamily.SCENE, kind = VoiceTargetKind.SCENE)
        assertEquals(scene.key, (plan("turn on kitchen", devices = listOf(lamp, scene)) as VoicePlan.Run).steps.single().key)
        val lock = cand(8, "Kitchen", DeviceFamily.SECURITY, refused = VoiceRefusal.LOCK)
        assertEquals(VoicePlan.Refused("Kitchen", VoiceRefusal.LOCK), plan("turn on kitchen", devices = listOf(lamp, lock)))
    }

    @Test fun tiesAsk() {
        val twin = VoiceRoom(4, "Kitchen")
        val two = plan("turn on kitchen", devices = listOf(lamp, cand(2, "Spot", rooms = listOf(4))), places = listOf(kitchen, twin))
        assertEquals(listOf(2, 4), (two as VoicePlan.Ask).rooms.map { it.room.idx })
        val alike = plan("turn on kitchin", devices = listOf(lamp, cand(5, "Kitchon"))) as VoicePlan.Ask
        assertEquals(listOf(5), alike.choices.map { it.key.idx })
        assertEquals(listOf(2), alike.rooms.map { it.room.idx })
    }

    @Test fun anEmptyRoomSaysSoButDoesNotHideADevice() {
        assertEquals(VoicePlan.Room(VoiceRoomPlan.Empty("Garage"), true), plan("turn on garage"))
        val door = cand(9, "Garage 1")
        assertEquals(door.key, (plan("turn on garage", devices = listOf(lamp, door)) as VoicePlan.Ask).choices.single().key)
    }

    @Test fun aValueIsRefusedForARoom() {
        assertEquals(VoicePlan.Room(VoiceRoomPlan.NoValue("Kitchen"), false), plan("set kitchen to 40 %"))
        assertTrue(plan("set kitchen to 40 %", devices = listOf(lamp, cand(5, "Kitchen"))) is VoicePlan.Run)
    }

    @Test fun aValueReachesADeviceNamedAfterTheRoomThatCanTakeIt() {
        val living = VoiceRoom(5, "Living room")
        val thermostat = cand(10, "Thermostat living room", DeviceFamily.THERMOSTAT)
        val g = VoiceGrammar(
            mapOf(VoiceIntent.SET to listOf("set {name} to {value}")), setOf("the", "please"), "on", "off", en,
            VoiceTestWords.words, VoiceTestWords.units, rooms,
        )
        val p = plan("set living room to 21", devices = listOf(thermostat), places = listOf(living), g = g)
        val reached = when (p) {
            is VoicePlan.Run -> p.steps.single().key
            is VoicePlan.Ask -> p.choices.single().key
            else -> null
        }
        assertEquals(p.toString(), thermostat.key, reached)
        // No device can take it: still the room's answer.
        val scene = cand(11, "Living room dinner", DeviceFamily.SCENE, kind = VoiceTargetKind.SCENE)
        assertEquals(
            VoicePlan.Room(VoiceRoomPlan.NoValue("Living room"), false),
            plan("set living room to 21", devices = listOf(scene), places = listOf(living), g = g),
        )
    }

    @Test fun offWithASceneOfTheRoomsNameAsksBeforeSwitchingTheRoom() {
        val scene = cand(7, "Kitchen", DeviceFamily.SCENE, kind = VoiceTargetKind.SCENE)
        val p = plan("turn off kitchen", devices = listOf(lamp, scene))
        assertEquals(p.toString(), listOf(VoiceRoomChoice(kitchen, VoiceRoomScope.LIGHTS)), (p as VoicePlan.Ask).rooms)
        assertEquals(scene.key, (plan("turn on kitchen", devices = listOf(lamp, scene)) as VoicePlan.Run).steps.single().key)
    }

    @Test fun withoutRoomPatternsRoomsChangeNothing() {
        val devices = listOf(lamp, cand(5, "Kitchen spot"), cand(6, "Garage door", DeviceFamily.BLINDS))
        val phrases = listOf(
            "turn on kitchen", "turn kitchen lights off", "turn off everything in the kitchen", "set kitchen to 40 %",
            "turn on ceiling", "garage on",
        )
        for (phrase in phrases) {
            assertEquals(phrase, plan(phrase, devices = devices, places = emptyList(), g = plain), plan(phrase, devices = devices, g = plain))
        }
        assertTrue(plan("turn on garage", g = plain) is VoicePlan.None)
    }
}
