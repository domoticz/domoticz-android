package nl.hnogames.domoticz.ui.triggers

import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.triggers.TriggerPrefs
import nl.hnogames.domoticz.triggers.TriggerStore
import nl.hnogames.domoticzapi.Containers.ServerInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TriggerEntryEditorTest {
    private val raw = HashMap<String, String>()
    private val store = TriggerStore(object : TriggerPrefs {
        override fun getString(key: String): String? = raw[key]
        override fun putString(key: String, value: String) {
            raw[key] = value
        }
    }, Gson())
    private val prefs = object : TriggerListPrefs {
        override fun <T : Any> load(kind: TriggerKind): List<T>? = if (store.contains(kind)) store.load<T>(kind) else null
        override fun <T : Any> save(kind: TriggerKind, list: List<T>, carried: List<JsonObject>) = store.save(kind, list, carried)
        override fun rawEntries(kind: TriggerKind): List<JsonObject> = store.rawEntries(kind)
    }
    private val effects = object : TriggerSideEffects {
        override fun beforeSave(kind: TriggerKind) {}
        override fun afterSave(kind: TriggerKind) {}
        override fun masterChanged(kind: TriggerKind, on: Boolean) {}
    }
    private val home = ServerInfo().apply { serverName = "Home"; serverUniqueId = "id-home"; remoteServerUrl = "h"; remoteServerPort = "1" }
    private val repo = TriggerRepository(prefs, effects, { listOf(home) }, { home })
    private val editor = TriggerEntryEditor(repo)
    private val key = TriggerKey("q1")

    private fun seed(json: String) {
        raw[TriggerKind.QR.prefKey] = "[$json]"
    }

    private fun stored() = JsonParser.parseString(raw[TriggerKind.QR.prefKey]!!).asJsonArray[0].asJsonObject

    @Test fun renameSavesAndKeepsUnknownFields() {
        seed("""{"id":"q1","name":"Old","future":1}""")
        val out = editor.apply(TriggerKind.QR, key, TriggerEdit.Rename("  New "))
        assertTrue(out is TriggerEntryEditor.Outcome.Saved)
        assertEquals("New", stored().get("name").asString)
        assertEquals(1, stored().get("future").asInt)
    }

    @Test fun blankRenameIsRefusedAndNothingWritten() {
        seed("""{"id":"q1","name":"Old"}""")
        val before = raw.toMap()
        assertEquals(TriggerEntryEditor.Outcome.Refused(TriggerRefusal.BLANK_NAME), editor.apply(TriggerKind.QR, key, TriggerEdit.Rename(" ")))
        assertEquals(before, raw.toMap())
    }

    @Test fun beaconRenameToTheNameOfAnotherBeaconIsRefusedAndNothingWritten() {
        raw[TriggerKind.BEACON.prefKey] = """[{"id":"u1","name":"Door"},{"id":"u2","name":"Gate"}]"""
        val before = raw.toMap()
        assertEquals(
            TriggerEntryEditor.Outcome.Refused(TriggerRefusal.DUPLICATE_NAME),
            editor.apply(TriggerKind.BEACON, TriggerKey("u2"), TriggerEdit.Rename(" Door ")),
        )
        assertEquals(before, raw.toMap())
        // its own name, another name and the same name of another kind are fine
        assertTrue(editor.apply(TriggerKind.BEACON, TriggerKey("u2"), TriggerEdit.Rename("Shed")) is TriggerEntryEditor.Outcome.Saved)
        assertTrue(editor.apply(TriggerKind.BEACON, TriggerKey("u1"), TriggerEdit.Rename("Door ")) !is TriggerEntryEditor.Outcome.Refused)
    }

    @Test fun voiceRenameToThePhraseOrNameOfAnotherEntryIsRefusedAndNothingWritten() {
        raw[TriggerKind.SPEECH.prefKey] = """[{"id":"lights on","name":"lights on"},{"id":"good night","name":"Night"}]"""
        val before = raw.toMap()
        val key = TriggerKey("good night")
        // another entry's phrase (spoken form) and another entry's name, whatever the case or spacing
        assertEquals(TriggerEntryEditor.Outcome.Refused(TriggerRefusal.DUPLICATE_NAME), editor.apply(TriggerKind.SPEECH, key, TriggerEdit.Rename(" Lights  ON ")))
        assertEquals(before, raw.toMap())
        // its own phrase and a free name are fine
        assertTrue(editor.apply(TriggerKind.SPEECH, key, TriggerEdit.Rename("Good night")) is TriggerEntryEditor.Outcome.Saved)
        assertTrue(editor.apply(TriggerKind.SPEECH, key, TriggerEdit.Rename("Sleep")) is TriggerEntryEditor.Outcome.Saved)
    }

    @Test fun enablingWithoutDeviceStartsTheLinkChainAndWritesNothing() {
        seed("""{"id":"q1","name":"Old"}""")
        val before = raw.toMap()
        assertEquals(TriggerEntryEditor.Outcome.NeedsLink, editor.apply(TriggerKind.QR, key, TriggerEdit.SetEnabled(true)))
        assertEquals(before, raw.toMap())
    }

    @Test fun finishedChainLinksEnablesAndStoresPassword() {
        seed("""{"id":"q1","name":"Old"}""")
        val out = editor.link(TriggerKind.QR, key, LinkResult("t", 9, "Lamp", false, "Level 2", "pw"))
        assertTrue(out is TriggerEntryEditor.Outcome.Saved)
        val o = stored()
        assertEquals(9, o.get("switchIdx").asInt)
        assertEquals("Level 2", o.get("value").asString)
        assertEquals("pw", o.get("switchPassword").asString)
        assertTrue(o.get("enabled").asBoolean)
    }

    @Test fun goneEntryReportsGone() {
        seed("""{"id":"other"}""")
        assertEquals(TriggerEntryEditor.Outcome.Gone, editor.apply(TriggerKind.QR, key, TriggerEdit.Rename("x")))
    }

    @Test fun unlinkDisablesAndClearsDevice() {
        seed("""{"id":"q1","name":"N","switchIdx":4,"switchName":"Lamp","enabled":true,"switchPassword":"p"}""")
        editor.apply(TriggerKind.QR, key, TriggerEdit.Unlink)
        val o = stored()
        assertEquals(0, o.get("switchIdx").asInt)
        assertEquals(false, o.get("enabled").asBoolean)
        assertEquals("", o.get("switchPassword").asString)
    }
}
