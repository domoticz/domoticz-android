package nl.hnogames.domoticz.speech

import java.util.Locale
import kotlin.math.abs

/** What the ranking made of one candidate. */
data class VoiceRanked(val candidate: VoiceCandidate, val score: Double)

sealed class VoiceDecision {
    data class Run(val c: VoiceRanked) : VoiceDecision()
    data class Ask(val choices: List<VoiceRanked>) : VoiceDecision()
    data class Refused(val c: VoiceRanked, val reason: VoiceRefusal) : VoiceDecision()
    object None : VoiceDecision()
}

/** Pure scoring of a heard phrase against a name, and the decision that follows from the scores. */
object VoiceScore {
    const val RUN = 0.85
    const val MARGIN = 0.10
    const val ASK = 0.60
    private const val FUZZY_CAP = 0.99
    private const val SHORT_CAP = 0.84
    private const val SHORT_LENGTH = 3
    private const val TOKEN_MIN = 0.75
    private const val MAX_CHOICES = 3
    private const val EPS = 1e-9
    private val NUMBER = Regex("\\d+")

    /** 1.0 for the same words (fillers apart), else the better of the letter and the word similarity, below 1. */
    @JvmStatic
    fun score(heardTokens: List<String>, aliasTokens: List<String>, fillers: Set<String>): Double {
        val h = heardTokens.filter { it !in fillers }
        val a = aliasTokens.filter { it !in fillers }
        if (h.isEmpty() || a.isEmpty()) return 0.0
        if (h == a) return 1.0
        val joinedH = h.joinToString(" ")
        val joinedA = a.joinToString(" ")
        val charSim = sim(joinedH, joinedA)
        val tokenSim = a.sumOf { t ->
            val best = h.maxOf { sim(t, it) }
            if (best >= TOKEN_MIN) best else 0.0
        } / maxOf(a.size, h.size)
        var s = minOf(maxOf(charSim, tokenSim), FUZZY_CAP)
        if (joinedA.length <= SHORT_LENGTH) s = minOf(s, SHORT_CAP)
        if (numbers(joinedH) != numbers(joinedA)) s = minOf(s, SHORT_CAP)
        return s
    }

    private fun numbers(s: String): List<String> = NUMBER.findAll(s).map { it.value }.toList()

    private fun sim(a: String, b: String): Double {
        val max = maxOf(a.length, b.length)
        return if (max == 0) 1.0 else 1.0 - lev(a, b).toDouble() / max
    }

    private fun lev(a: String, b: String): Int {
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

    /**
     * Scores every candidate (its best alias counts), one entry per target, best first. On an equal score a refused
     * candidate comes first, then a device or group before a room.
     */
    @JvmStatic
    fun rank(heardTokens: List<String>, candidates: List<VoiceCandidate>, locale: Locale, fillers: Set<String>): List<VoiceRanked> {
        val best = LinkedHashMap<VoiceKey, VoiceRanked>()
        for (c in candidates) {
            val s = VoiceText.aliases(c.name, locale).maxOfOrNull { score(heardTokens, VoiceText.tokens(it), fillers) } ?: 0.0
            val old = best[c.key]
            if (old == null || s > old.score) best[c.key] = VoiceRanked(c, s)
        }
        return best.values.sortedWith(
            compareByDescending<VoiceRanked> { it.score }
                .thenBy { if (it.candidate.refused != null) 0 else 1 }
                .thenBy { if (it.candidate.key.kind == VoiceTargetKind.ROOM) 1 else 0 }
        )
    }

    /** Run when clearly the best, Ask when close, Refused when the best is a thing voice never operates, else None. */
    @JvmStatic
    fun decide(ranked: List<VoiceRanked>): VoiceDecision {
        val best = ranked.firstOrNull() ?: return VoiceDecision.None
        if (best.score < ASK) return VoiceDecision.None
        best.candidate.refused?.let { return VoiceDecision.Refused(best, it) }
        var rivals = ranked.drop(1)
        // an exact tie of a device or group with a room: the device wins
        val deviceish = best.candidate.key.kind != VoiceTargetKind.ROOM && best.candidate.key.kind != VoiceTargetKind.SCENE
        if (deviceish) {
            rivals = rivals.filter {
                !(abs(it.score - best.score) < EPS && it.candidate.key.kind == VoiceTargetKind.ROOM && it.candidate.refused == null)
            }
        }
        val second = rivals.firstOrNull()?.score ?: 0.0
        if (best.score >= RUN && best.score - second >= MARGIN - EPS) return VoiceDecision.Run(best)
        return VoiceDecision.Ask(ranked.filter { it.score >= ASK }.take(MAX_CHOICES))
    }
}
