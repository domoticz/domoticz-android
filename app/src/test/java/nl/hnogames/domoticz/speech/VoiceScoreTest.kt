package nl.hnogames.domoticz.speech

import nl.hnogames.domoticz.ui.device.DeviceFamily
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class VoiceScoreTest {
    private val en = Locale.ENGLISH
    private val fillers = setOf("the", "please")

    private fun tokens(s: String, locale: Locale = en) = VoiceText.tokens(VoiceText.fold(s, locale))

    private fun cand(
        idx: Int, name: String, kind: VoiceTargetKind = VoiceTargetKind.DEVICE, refused: VoiceRefusal? = null,
    ) = VoiceCandidate(VoiceKey(kind, idx), name, DeviceFamily.TOGGLE, refused, null)

    private fun rank(heard: String, vararg c: VoiceCandidate, locale: Locale = en) =
        VoiceScore.rank(tokens(heard, locale), c.toList(), locale, fillers)

    @Test fun exactWins() {
        val r = rank("kitchen light", cand(1, "Kitchen light"), cand(2, "Kitchen lamp"))
        assertEquals(1.0, r[0].score, 0.0)
        assertEquals(1, r[0].candidate.key.idx)
        assertTrue(VoiceScore.decide(r) is VoiceDecision.Run)
    }

    @Test fun differentNumberNeverRuns() {
        val r = rank("bedroom lamp 2", cand(1, "Bedroom lamp 1"))
        assertTrue(r[0].score < VoiceScore.RUN)
        assertTrue(VoiceScore.decide(r) is VoiceDecision.Ask)
        assertTrue(VoiceScore.score(tokens("lamp 10"), tokens("lamp 1"), fillers) < VoiceScore.RUN)
        assertTrue(VoiceScore.score(tokens("bedroom lamp"), tokens("bedroom lamp 1"), fillers) < VoiceScore.RUN)
        assertTrue(VoiceScore.score(tokens("bedroom lamp 1"), tokens("bedroom lamp"), fillers) < VoiceScore.RUN)
        assertTrue(VoiceScore.decide(rank("bedroom lamp 1", cand(1, "Bedroom lamp 1"))) is VoiceDecision.Run)
    }

    @Test fun wordOrderIgnored() {
        val s = VoiceScore.score(tokens("light kitchen"), tokens("kitchen light"), fillers)
        assertTrue(s >= VoiceScore.RUN)
        assertTrue(s <= 0.99)
    }

    @Test fun fillersIgnored() {
        assertEquals(1.0, VoiceScore.score(tokens("the kitchen light please"), tokens("kitchen light"), fillers), 0.0)
    }

    @Test fun diacriticsIgnored() {
        assertEquals("cafe", VoiceText.fold("Café", en))
        assertEquals(1.0, VoiceScore.score(tokens("cafe"), tokens("Café"), fillers), 0.0)
    }

    @Test fun marginTooSmallAsks() {
        val a = VoiceRanked(cand(1, "a"), 0.90)
        val b = VoiceRanked(cand(2, "b"), 0.85)
        assertTrue(VoiceScore.decide(listOf(a, b)) is VoiceDecision.Ask)
        val c = VoiceRanked(cand(3, "c"), 0.80)
        assertTrue(VoiceScore.decide(listOf(a, c)) is VoiceDecision.Run)
    }

    @Test fun belowAskIsNone() {
        assertEquals(VoiceDecision.None, VoiceScore.decide(listOf(VoiceRanked(cand(1, "a"), 0.5))))
        assertEquals(VoiceDecision.None, VoiceScore.decide(emptyList()))
    }

    @Test fun twoExactSameNameAsks() {
        val r = rank("lamp", cand(1, "Lamp"), cand(2, "Lamp"))
        val d = VoiceScore.decide(r) as VoiceDecision.Ask
        assertEquals(2, d.choices.size)
    }

    @Test fun shortNameFuzzyNeverRuns() {
        val s = VoiceScore.score(tokens("tvs"), tokens("tv"), fillers)
        assertTrue(s <= 0.84)
        assertFalse(VoiceScore.decide(rank("tvs", cand(1, "tv"))) is VoiceDecision.Run)
        assertTrue(VoiceScore.decide(rank("tv", cand(1, "tv"))) is VoiceDecision.Run)
    }

    @Test fun sameTargetTwoAliasesNoSelfMargin() {
        val r = rank("lamp", cand(1, "Lamp (Hue)"))
        assertEquals(1, r.size)
        assertEquals(1.0, r[0].score, 0.0)
        assertTrue(VoiceScore.decide(r) is VoiceDecision.Run)
    }

    @Test fun deviceBeatsRoomOnExactTie() {
        val r = rank("kitchen", cand(1, "Kitchen", VoiceTargetKind.ROOM), cand(7, "Kitchen", VoiceTargetKind.DEVICE))
        val d = VoiceScore.decide(r) as VoiceDecision.Run
        assertEquals(VoiceTargetKind.DEVICE, d.c.candidate.key.kind)
        val g = rank("kitchen", cand(1, "Kitchen", VoiceTargetKind.ROOM), cand(7, "Kitchen", VoiceTargetKind.GROUP))
        assertTrue(VoiceScore.decide(g) is VoiceDecision.Run)
    }

    @Test fun sceneRoomTieAsks() {
        val r = rank("kitchen", cand(1, "Kitchen", VoiceTargetKind.ROOM), cand(7, "Kitchen", VoiceTargetKind.SCENE))
        assertTrue(VoiceScore.decide(r) is VoiceDecision.Ask)
    }

    @Test fun lockBestMatch_refuses_doesNotFallThrough() {
        val r = rank("front door", cand(1, "Front door", refused = VoiceRefusal.LOCK), cand(2, "Front door light"))
        val d = VoiceScore.decide(r) as VoiceDecision.Refused
        assertEquals(VoiceRefusal.LOCK, d.reason)
        assertEquals(1, d.c.candidate.key.idx)
    }

    @Test fun lockWinsAnExactTie() {
        val r = rank("door", cand(2, "Door"), cand(1, "Door", refused = VoiceRefusal.LOCK))
        assertTrue(VoiceScore.decide(r) is VoiceDecision.Refused)
    }

    @Test fun decimalAndSymbols() {
        assertEquals("set 21.5 °", VoiceText.fold("Set 21.5°", en))
        assertEquals("dim 50 %", VoiceText.fold("Dim 50%", en))
        assertEquals("lamp 1 left", VoiceText.fold("lamp_1 - left.", en))
        assertEquals("a b", VoiceText.fold("a,b", en))
        assertEquals("1,5", VoiceText.fold("1,5", en))
    }

    @Test fun aliasesDropBracketedPart() {
        assertEquals(listOf("lamp hue", "lamp"), VoiceText.aliases("Lamp (Hue)", en))
        assertEquals(listOf("lamp"), VoiceText.aliases("Lamp", en))
        assertEquals(listOf("lamp"), VoiceText.aliases("Lamp [1]", en).takeLast(1))
    }

    @Test fun turkishDottedAndDotlessI() {
        val tr = Locale("tr")
        assertEquals("istanbul", VoiceText.fold("İSTANBUL", tr))
        assertEquals("ısparta", VoiceText.fold("ISPARTA", tr))
        assertEquals("ısık", VoiceText.fold("ISIK", tr))
        assertEquals("1.0", VoiceScore.score(tokens("ISIK", tr), tokens("ısık", tr), fillers).toString())
    }
}
