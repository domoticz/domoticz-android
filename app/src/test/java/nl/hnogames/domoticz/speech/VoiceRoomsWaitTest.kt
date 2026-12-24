package nl.hnogames.domoticz.speech

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceRoomsWaitTest {
    private val timers = ArrayList<Pair<Long, () -> Unit>>()
    private val built = ArrayList<String?>()
    private var now = 0L
    private var deadline: Long? = null
    private val wait = VoiceRoomsWait<String>(
        { delay, task -> timers.add(delay to task) }, { VoiceRoomsWait.grace(deadline, now) }, { built.add(it) },
    )

    @Test
    fun slowDevicesStillGetTheCatalogWithinTheBudgetOfTheCaller() {
        deadline = VoiceCatalogLoader.MAX_WAIT_MS
        now = 1_500
        wait.othersReady()
        val builtAt = now + timers.single().first
        assertTrue(builtAt + VoiceRoomsWait.BUILD_MARGIN_MS <= VoiceCatalogLoader.MAX_WAIT_MS)
    }

    @Test
    fun theGraceEndsBeforeTheBudgetAndIsNeverNegative() {
        assertEquals(VoiceRoomsWait.WAIT_MS, VoiceRoomsWait.grace(null, 0))
        assertEquals(VoiceRoomsWait.WAIT_MS, VoiceRoomsWait.grace(3_000, 0))
        assertEquals(300L, VoiceRoomsWait.grace(3_000, 2_200))
        assertEquals(0L, VoiceRoomsWait.grace(3_000, 2_900))
    }

    @Test
    fun aRoomsRequestThatThrowsDoesNotFailTheCatalog() {
        wait.othersReady()
        wait.request { throw IllegalStateException("no connection") }
        assertEquals(listOf<String?>(null), built)
    }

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
