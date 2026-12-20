package nl.hnogames.domoticz.speech

import nl.hnogames.domoticz.ui.device.DeviceFamily
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

class VoiceIndexTest {
    private val en = Locale.ENGLISH

    private fun cand(idx: Int, name: String) =
        VoiceCandidate(VoiceKey(VoiceTargetKind.DEVICE, idx), name, DeviceFamily.TOGGLE, null, null)

    @Test fun aBracketedNameHasBothAliases() {
        val index = VoiceIndex(VoiceCatalog(null, listOf(cand(1, "Lamp (Hue)")), 0L), en)
        assertEquals(listOf(listOf("lamp", "hue"), listOf("lamp")), index.entries.single().aliasTokens)
    }

    @Test fun oneEntryPerCandidateInOrderAndFolded() {
        val c = listOf(cand(2, "Café Light"), cand(1, "Hall"), cand(3, "  "))
        val index = VoiceIndex(VoiceCatalog("s", c, 5L), en)
        assertEquals(c, index.entries.map { it.candidate })
        assertEquals(listOf(listOf("cafe", "light")), index.entries[0].aliasTokens)
        assertEquals(emptyList<List<String>>(), index.entries[2].aliasTokens)
    }
}
