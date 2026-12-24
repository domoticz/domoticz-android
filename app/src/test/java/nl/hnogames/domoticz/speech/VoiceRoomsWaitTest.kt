package nl.hnogames.domoticz.speech

import org.junit.Assert.assertEquals
import org.junit.Test

class VoiceRoomsWaitTest {
    private val timers = ArrayList<Pair<Long, () -> Unit>>()
    private val built = ArrayList<String?>()
    private val wait = VoiceRoomsWait<String>({ delay, task -> timers.add(delay to task) }) { built.add(it) }

    @Test
    fun aHangingRoomsRequestIsGivenUpAfterTheBound() {
        wait.othersReady()
        assertEquals(emptyList<String?>(), built)
        assertEquals(VoiceRoomsWait.WAIT_MS, timers.single().first)
        timers.single().second()
        wait.answer("late")
        assertEquals(listOf<String?>(null), built)
    }

    @Test
    fun anAnswerBuildsOnceInEitherOrder() {
        wait.answer("rooms")
        assertEquals(emptyList<String?>(), built)
        wait.othersReady()
        wait.othersReady()
        assertEquals(listOf<String?>("rooms"), built)
        assertEquals(0, timers.size)
    }

    @Test
    fun aCatalogWithoutRoomsIsFreshOnlyShortly() {
        val now = 10_000_000L
        val c = VoiceCatalog("s", emptyList(), VoiceCatalogDisk.loadedAt(now, false))
        assertEquals(VoiceFreshness.FRESH, VoiceCatalogDisk.freshness(c, "s", now))
        assertEquals(VoiceFreshness.STALE, VoiceCatalogDisk.freshness(c, "s", now + VoiceCatalogDisk.ROOMS_RETRY_MS))
        assertEquals(now, VoiceCatalogDisk.loadedAt(now, true))
    }
}
