package nl.hnogames.domoticz.speech

import nl.hnogames.domoticz.containers.SpeechInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class SpeechMatcherTest {
    private val en = SpeechMatcher("on", "off", Locale.ENGLISH)

    private fun cmd(id: String, name: String = id, enabled: Boolean = true) = SpeechInfo().apply {
        this.id = id
        this.name = name
        this.isEnabled = enabled
    }

    private fun matched(m: SpeechMatch): SpeechMatch.Matched {
        assertTrue("expected Matched but was $m", m is SpeechMatch.Matched)
        return m as SpeechMatch.Matched
    }

    @Test
    fun exactIdIsToggle() {
        val c = cmd("lamp")
        val m = matched(en.match(listOf("lamp"), listOf(c)))
        assertSame(c, m.info)
        assertEquals(SpeechAction.TOGGLE, m.action)
    }

    @Test
    fun onAndOff() {
        val c = cmd("x")
        assertEquals(SpeechAction.ON, matched(en.match(listOf("x on"), listOf(c))).action)
        assertEquals(SpeechAction.OFF, matched(en.match(listOf("x off"), listOf(c))).action)
    }

    @Test
    fun nameContainingOnWordIsNotMangled() {
        val c = cmd("salon")
        val m = matched(en.match(listOf("salon on"), listOf(c)))
        assertSame(c, m.info)
        assertEquals(SpeechAction.ON, m.action)
    }

    @Test
    fun dutchWords() {
        val nl = SpeechMatcher("aan", "uit", Locale("nl"))
        val m = matched(nl.match(listOf("aanrecht aan"), listOf(cmd("aanrecht"))))
        assertEquals(SpeechAction.ON, m.action)
    }

    @Test
    fun registeredOnPhraseWinsAsToggle() {
        val lamp = cmd("lamp")
        val lampOn = cmd("lamp on")
        val m = matched(en.match(listOf("lamp on"), listOf(lamp, lampOn)))
        assertSame(lampOn, m.info)
        assertEquals(SpeechAction.TOGGLE, m.action)
    }

    @Test
    fun secondAlternativeMatches() {
        val c = cmd("kitchen")
        val m = matched(en.match(listOf("chicken", "kitchen"), listOf(c)))
        assertSame(c, m.info)
    }

    @Test
    fun enabledDuplicateWins() {
        val d = cmd("lamp", enabled = false)
        val e = cmd("lamp", enabled = true)
        assertSame(e, matched(en.match(listOf("lamp"), listOf(d, e))).info)
    }

    @Test
    fun onlyDisabledGivesDisabled() {
        val d = cmd("lamp", enabled = false)
        val m = en.match(listOf("lamp off"), listOf(d))
        assertTrue(m is SpeechMatch.Disabled)
        assertSame(d, (m as SpeechMatch.Disabled).info)
    }

    @Test
    fun caseAndPunctuation() {
        val m = matched(en.match(listOf("  Lamp   On. "), listOf(cmd("lamp"))))
        assertEquals(SpeechAction.ON, m.action)
    }

    @Test
    fun emptyAndNull() {
        assertEquals(SpeechMatch.NotFound("", emptyList()), en.match(emptyList(), listOf(cmd("a"))))
        assertEquals(SpeechMatch.NotFound("", emptyList()), en.match(null, listOf(cmd("a"))))
    }

    @Test
    fun suggestionsForNearMiss() {
        val c = cmd("kitchen")
        val m = en.match(listOf("kitchin on"), listOf(c, cmd("garage"), cmd("kitchen off", enabled = false)))
        assertTrue(m is SpeechMatch.NotFound)
        m as SpeechMatch.NotFound
        assertEquals("kitchin on", m.heard)
        assertEquals(listOf(c), m.suggestions)
    }

    @Test
    fun renamedCommandMatchesOnName() {
        val c = cmd("original phrase", name = "Living Room")
        val m = matched(en.match(listOf("living room off"), listOf(c)))
        assertSame(c, m.info)
        assertEquals(SpeechAction.OFF, m.action)
    }
}
