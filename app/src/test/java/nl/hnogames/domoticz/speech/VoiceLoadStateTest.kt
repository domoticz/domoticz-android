package nl.hnogames.domoticz.speech

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceLoadStateTest {
    private fun cat(id: String, at: Long) = VoiceCatalog(id, emptyList(), at)

    @Test fun coldStartDiskReadSurvivesTheFetchStartedRightAfter() {
        val s = VoiceLoadState()
        val ticket = s.diskTicket() // get(): readDisk first
        assertTrue(s.needsFetch("a", 0))
        val gen = s.beginFetch("a", 0) // then fetch
        assertTrue(s.diskValid(ticket))
        assertTrue(s.fetchValid(gen))
    }

    @Test fun invalidateVoidsDiskReadAndFetch() {
        val s = VoiceLoadState()
        val ticket = s.diskTicket()
        val gen = s.beginFetch("a", 0)
        s.invalidate()
        assertFalse(s.diskValid(ticket))
        assertFalse(s.fetchValid(gen))
        assertFalse(s.finishFetch(gen))
    }

    @Test fun laterFetchReplacesDiskAndDiskNeverOverwritesNewer() {
        val disk = cat("a", 10)
        val fetched = cat("a", 20)
        assertSame(disk, VoiceLoadState.mergeDisk(null, disk, "a"))
        assertSame(fetched, VoiceLoadState.mergeDisk(disk, fetched, "a"))
        assertSame(fetched, VoiceLoadState.mergeDisk(fetched, disk, "a"))
        assertSame(disk, VoiceLoadState.mergeDisk(cat("b", 99), disk, "a"))
    }

    @Test fun aPlansFailureAfterInvalidateKeepsThatServersRooms() {
        val s = VoiceLoadState()
        val rooms = listOf(VoiceRoom(2, "Kitchen"))
        s.keep(VoiceCatalog("a", emptyList(), 20, rooms = rooms))
        s.keep(VoiceCatalog("a", emptyList(), 10))
        s.invalidate()
        assertEquals(rooms, VoiceCatalogBuilder.rooms(null, s.kept("a"), "a"))
        assertNull(s.kept("b"))
    }

    @Test fun anotherUsersFetchDiskReadAndRoomsAreDropped() {
        val s = VoiceLoadState()
        assertTrue(s.own("admin"))
        assertFalse(s.own("admin"))
        s.keep(cat("a", 1))
        val ticket = s.diskTicket()
        val gen = s.beginFetch("a", 0)
        assertTrue(s.own("viewer"))
        assertFalse(s.diskValid(ticket))
        assertFalse(s.finishFetch(gen))
        assertNull(s.kept("a"))
        assertTrue(s.needsFetch("a", 0))
    }

    @Test fun forgetVoidsAFetchAlsoWhenTheKeyIsTheSame() {
        val s = VoiceLoadState()
        s.own("admin")
        s.keep(cat("a", 1))
        val gen = s.beginFetch("a", 0)
        s.forget()
        assertFalse(s.finishFetch(gen))
        assertNull(s.kept("a"))
    }

    @Test fun newerFetchVoidsOlderOne() {
        val s = VoiceLoadState()
        val g1 = s.beginFetch("a", 0)
        val g2 = s.beginFetch("b", 1)
        assertFalse(s.finishFetch(g1))
        assertTrue(s.finishFetch(g2))
    }

    @Test fun lostFetchStopsBlockingAfterTheDeadline() {
        val s = VoiceLoadState()
        s.beginFetch("a", 1_000)
        assertFalse(s.needsFetch("a", 1_000 + VoiceLoadState.FETCH_TIMEOUT_MS - 1))
        assertTrue(s.needsFetch("a", 1_000 + VoiceLoadState.FETCH_TIMEOUT_MS))
        assertTrue(s.needsFetch("b", 1_001))
    }

    @Test fun failOnlyEndsTheMatchingFetch() {
        val s = VoiceLoadState()
        val gen = s.beginFetch("a", 0)
        assertFalse(s.failFetch(gen, "b"))
        assertTrue(s.failFetch(gen, "a"))
        assertTrue(s.needsFetch("a", 1))
        assertEquals(false, s.failFetch(gen, "a"))
    }
}
