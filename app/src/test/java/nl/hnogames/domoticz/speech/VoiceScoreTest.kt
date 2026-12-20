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

    @Test fun minusSignStaysBeforeADigit() {
        assertEquals("-18", VoiceText.fold("-18", en))
        assertEquals("set -18", VoiceText.fold("Set -18", en))
        assertEquals("set -18.5 °", VoiceText.fold("set -18.5°", en))
        assertEquals("set -5", VoiceText.fold("set_-5", en))
    }

    @Test fun minusSignInsideAWordStillSplits() {
        assertEquals("lamp 2", VoiceText.fold("Lamp-2", en))
        assertEquals("a 1", VoiceText.fold("a-1", en))
        assertEquals("1 2", VoiceText.fold("1-2", en))
        assertEquals("lamp 1 left", VoiceText.fold("lamp 1 - left", en))
        assertEquals("lamp 2", VoiceText.fold("lamp - 2", en))
        assertEquals("lamp", VoiceText.fold("lamp-", en))
        assertEquals("lamp x", VoiceText.fold("lamp -x", en))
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

    // the score() of before the length pruning, kept here as the reference
    private fun reference(heardTokens: List<String>, aliasTokens: List<String>): Double {
        fun lev(a: String, b: String): Int {
            var prev = IntArray(b.length + 1) { it }
            for (i in 1..a.length) {
                val cur = IntArray(b.length + 1)
                cur[0] = i
                for (j in 1..b.length) {
                    val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                    cur[j] = minOf(cur[j - 1] + 1, prev[j] + 1, prev[j - 1] + cost)
                }
                prev = cur
            }
            return prev[b.length]
        }
        fun sim(a: String, b: String): Double {
            val max = maxOf(a.length, b.length)
            return if (max == 0) 1.0 else 1.0 - lev(a, b).toDouble() / max
        }
        val h = heardTokens.filter { it !in fillers }
        val a = aliasTokens.filter { it !in fillers }
        if (h.isEmpty() || a.isEmpty()) return 0.0
        if (h == a) return 1.0
        val jh = h.joinToString(" ")
        val ja = a.joinToString(" ")
        val tokenSim = a.sumOf { t ->
            val best = h.maxOf { sim(t, it) }
            if (best >= 0.75) best else 0.0
        } / maxOf(a.size, h.size)
        var s = minOf(maxOf(sim(jh, ja), tokenSim), 0.99)
        if (ja.length <= 3) s = minOf(s, 0.84)
        if (Regex("\\d+").findAll(jh).map { it.value }.toList() != Regex("\\d+").findAll(ja).map { it.value }.toList()) s = minOf(s, 0.84)
        return s
    }

    @Test fun lengthPruningKeepsEveryScoreFromAskUp() {
        val words = listOf(
            "lamp", "lamps", "lam", "kitchen", "kitchens", "chicken", "light", "lights", "sight", "tv", "tvs", "hall",
            "hallway", "bedroom", "bed", "room", "living", "livingroom", "heater", "heat", "a1", "lamp 1", "lamp 2", "x",
            "garden", "gardening", "porch", "torch", "ceiling", "ceil", "desk", "disk", "fan", "van", "fans",
        )
        val phrases = words.flatMap { a -> listOf(listOf(a)) + words.map { b -> listOf(a, b) } }.map { p -> p.flatMap { tokens(it) } }
        var checked = 0
        for (h in phrases) for (a in phrases) {
            val old = reference(h, a)
            val new = VoiceScore.score(h, a, fillers)
            if (old >= VoiceScore.ASK) assertEquals("$h vs $a", old, new, 0.0)
            else assertTrue("$h vs $a: $new", new < VoiceScore.ASK)
            checked++
        }
        assertTrue(checked > 1000)
    }

    @Test fun numberCapStillApplies() {
        val r = rank("bedroom lamp 1", cand(1, "bedroom lamp 2"))
        assertEquals(0.84, r[0].score, 1e-9)
        assertFalse(VoiceScore.decide(r) is VoiceDecision.Run)
    }

    @Test fun aSignedNumberIsNotTheUnsignedOne() {
        for ((heard, name) in listOf("zone 1" to "Zone -1", "zone -1" to "Zone 1", "freezer 18" to "Freezer -18", "freezer -18" to "Freezer 18")) {
            val r = rank(heard, cand(1, name))
            assertEquals(heard, 0.84, r[0].score, 1e-9)
            assertFalse(heard, VoiceScore.decide(r) is VoiceDecision.Run)
        }
        assertTrue(VoiceScore.decide(rank("zone -1", cand(1, "Zone -1"))) is VoiceDecision.Run)
    }

    @Test fun unicodeMinusBeforeADigitIsKept() {
        for (g in listOf('\u2212', '\u2010', '\u2011', '\u2012', '\u2013', '\u2014', '\u2015', '\uFE63', '\uFF0D')) {
            assertEquals("set -18", VoiceText.fold("set ${g}18", en))
            assertFalse(VoiceText.signLost("set ${g}18", en))
        }
        assertEquals("a b 5", VoiceText.fold("a\u2212b 5", en))
    }

    @Test fun everyDashAndMinusGlyphBeforeADigitIsKeptOrFlagged() {
        val glyphs = listOf('\u2010', '\u2011', '\u2012', '\u2013', '\u2014', '\u2015', '\u2212', '\u207B', '\u208B', '\u2796', '\u02D7', '\uFE58', '\u2043', '\uFE63', '\uFF0D')
        for (g in glyphs) {
            assertTrue("U+%04X spaced".format(g.code), VoiceText.signLost("set freezer to $g 18", en))
            assertTrue("U+%04X glued".format(g.code), VoiceText.signLost("set freezer to${g}18", en))
            assertFalse("U+%04X kept".format(g.code), VoiceText.signLost("set freezer to ${g}18", en))
        }
    }

    @Test fun aDashBeforeADecimalPointLosesTheSign() {
        assertTrue(VoiceText.signLost("set freezer to -.5", en))
        assertTrue(VoiceText.signLost("set freezer to -,5", en))
        assertTrue(VoiceText.signLost("set freezer to - .5", en))
        assertFalse(VoiceText.signLost("set freezer to 0.5", en))
    }

    @Test fun signLostOnlyWhenADashBeforeADigitIsDropped() {
        assertTrue(VoiceText.signLost("set freezer to - 18", en))
        assertTrue(VoiceText.signLost("set freezer to-18", en))
        assertTrue(VoiceText.signLost("set freezer to \u2212 18", en))
        assertFalse(VoiceText.signLost("set freezer to -18", en))
        assertFalse(VoiceText.signLost("set freezer to 18", en))
        assertFalse(VoiceText.signLost("lamp - left", en))
    }

    @Test fun rankOverAnIndexEqualsRankOverCandidates() {
        val c = listOf(cand(1, "Lamp (Hue)"), cand(2, "Kitchen light"))
        val viaIndex = VoiceScore.rank(tokens("lamp"), VoiceIndex(VoiceCatalog(null, c, 0L), en).entries, fillers)
        assertEquals(VoiceScore.rank(tokens("lamp"), c, en, fillers), viaIndex)
    }

    @Test fun roughTimingOf1000CandidatesBy5Alternatives() {
        val c = (1..1000).map { cand(it, "Device number $it in room ${it % 17}") }
        val index = VoiceIndex(VoiceCatalog(null, c, 0L), en)
        val t0 = System.nanoTime()
        repeat(5) { VoiceScore.rank(tokens("turn on the kitchen light $it"), index.entries, fillers) }
        val ms = (System.nanoTime() - t0) / 1_000_000
        println("rank 1000 x 5: $ms ms")
        assertTrue("took $ms ms", ms < 5_000)
    }
}
