package nl.hnogames.domoticz.speech

import nl.hnogames.domoticz.ui.routines.VoiceHelp
import nl.hnogames.domoticz.ui.routines.VoiceHelpLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

/** The room patterns as the English strings have them. */
class VoiceRoomWordsTest {
    private val lights = "{name} lights|lights in {name}|all lights in {name}|all {name} lights"
    private val all = "everything in {name}"
    private val on = "turn on {name}|{name} on"
    private val off = "turn off {name}|{name} off"

    private val grammar = VoiceTemplates.grammar(
        on, off, "", "", "the", "on", "off", Locale.ENGLISH, VoiceNumberWords.NONE, VoiceUnits.NONE, lights, all,
    )

    private fun scopes(words: String) = grammar.rooms(VoiceText.tokens(words)).map { it.first }

    @Test
    fun theStringsSayWhatOfTheRoomIsMeant() {
        assertTrue(VoiceRoomScope.ALL in scopes("everything in kitchen"))
        for (words in listOf("kitchen lights", "lights in kitchen", "all kitchen lights")) {
            assertTrue(words, VoiceRoomScope.LIGHTS in scopes(words))
            assertTrue(words, VoiceRoomScope.ALL !in scopes(words))
        }
    }

    @Test
    fun aLanguageWithoutRoomPatternsHasNoRooms() {
        val none = VoiceTemplates.grammar(on, off, "", "", "", "on", "off", Locale.ENGLISH, VoiceNumberWords.NONE, VoiceUnits.NONE)
        assertTrue(none.rooms(listOf("kitchen")).isEmpty())
    }

    @Test
    fun helpNamesTheUsersRooms() {
        assertEquals(
            VoiceHelpLine.Rooms("turn on Kitchen lights", "turn off everything in Attic"),
            VoiceHelp.roomLine(listOf("Kitchen", "Attic"), lights, all, on, off),
        )
        assertNull(VoiceHelp.roomLine(emptyList(), lights, all, on, off))
        assertNull(VoiceHelp.roomLine(listOf("Kitchen"), "", "", on, off))
    }

    @Test
    fun aRoomWithOnlyPlugsHasNoLights() {
        val room = VoiceRoom(2, "Office")
        val plug = VoiceCandidate(
            VoiceKey(VoiceTargetKind.DEVICE, 1), "Plug", nl.hnogames.domoticz.ui.device.DeviceFamily.TOGGLE, null, null, false, listOf(2),
        )
        val catalog = VoiceCatalog("s", listOf(plug), 0L, rooms = listOf(room))
        assertEquals(VoiceRoomPlan.Empty("Office", noLights = true), VoiceRooms.plan(catalog, room, VoiceRoomScope.LIGHTS, true))
    }
}
