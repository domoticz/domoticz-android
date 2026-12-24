package nl.hnogames.domoticz.ui.triggers

import com.google.gson.Gson
import nl.hnogames.domoticz.speech.SpeechMatcher
import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.triggers.TriggerRunId
import nl.hnogames.domoticz.triggers.TriggerPrefs
import nl.hnogames.domoticz.triggers.TriggerStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class TriggerRepositoryTest {
    private val gson = Gson()
    private val events = ArrayList<String>()

    /** Raw string storage, the same way SharedPrefUtil stores the lists. */
    private val raw = HashMap<String, String>()
    private val store = TriggerStore(object : TriggerPrefs {
        override fun getString(key: String): String? = raw[key]
    }, gson)

    private val fakePrefs = object : TriggerListPrefs {
        @Suppress("UNCHECKED_CAST")
        override fun <T : Any> load(kind: TriggerKind): List<T>? = if (store.contains(kind)) store.load<T>(kind) else null
    }

    private val effects = object : TriggerSideEffects {
        override fun masterChanged(kind: TriggerKind, on: Boolean) { events.add("master ${kind.name} $on") }
    }

    private val repo = TriggerRepository(fakePrefs, effects, { emptyList() }, { null })

    @Test
    fun closedListsShowAsEmpty() {
        seed(TriggerKind.NFC, """{"id":"a","name":"A"}""")
        val closed = TriggerRepository(fakePrefs, effects, { emptyList() }, { null }, listsClosed = true)
        assertTrue(closed.rows(TriggerKind.NFC).isEmpty())
    }

    private fun seed(kind: TriggerKind, vararg json: String) {
        raw[kind.prefKey] = "[" + json.joinToString(",") + "]"
    }

    private val nfcA = """{"id":"a","name":"A","switchIdx":1,"futureField":"keep-a"}"""
    private val nfcB = """{"id":"b","name":"B","switchIdx":2,"futureField":{"x":1}}"""

    @Test fun rowsMapStoredEntries() {
        seed(TriggerKind.NFC, nfcA, nfcB)
        val rows = repo.rows(TriggerKind.NFC)
        assertEquals(listOf("A", "B"), rows.map { it.draft.name })
        assertNotNull(repo.draft(TriggerKind.NFC, TriggerKey("a")))
        assertNull(repo.draft(TriggerKind.NFC, TriggerKey("q")))
        assertTrue(repo.rows(TriggerKind.WIFI).isEmpty())
    }

    @Test fun sameUuidBeaconsKeepSeparateRunIds() {
        seed(TriggerKind.BEACON,
            """{"id":"u","name":"A","major":1,"minor":2}""",
            """{"id":"u","name":"B","major":1,"minor":3}""")
        val ids = repo.rows(TriggerKind.BEACON).map { it.draft.runId }
        assertEquals(listOf(TriggerRunId.beacon("u", 1, 2), TriggerRunId.beacon("u", 1, 3)), ids)
    }

    @Test fun masterChangeRunsEffect() {
        repo.masterChanged(TriggerKind.WIFI, true)
        assertEquals(listOf("master WIFI true"), events)
    }

    // B1: keys use the display locale of the app, not the device default. With a Turkish display language on an English phone
    // "ILIK" is "ılık" for the matcher; the repository must agree.
    @Test fun voiceKeysUseTheGivenNormalizerNotTheDefaultLocale() {
        val saved = Locale.getDefault()
        try {
            Locale.setDefault(Locale.ENGLISH)
            seed(TriggerKind.SPEECH, """{"id":"ILIK","name":"Warm"}""")
            val tr = SpeechMatcher("", "", Locale.forLanguageTag("tr"))::normalize
            val turkish = TriggerRepository(fakePrefs, effects, { emptyList() }, { null }, tr)
            assertEquals("ılık", turkish.rows(TriggerKind.SPEECH)[0].draft.key.id)
            assertEquals("ilik", repo.rows(TriggerKind.SPEECH)[0].draft.key.id)
            assertNotNull(turkish.draft(TriggerKind.SPEECH, TriggerKey("ılık")))
        } finally {
            Locale.setDefault(saved)
        }
    }
}
