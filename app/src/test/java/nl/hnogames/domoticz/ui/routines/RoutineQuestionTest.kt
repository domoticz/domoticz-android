package nl.hnogames.domoticz.ui.routines

import nl.hnogames.domoticz.routines.engine.LapsedNotice
import android.content.Intent
import nl.hnogames.domoticz.routines.StarterKind
import nl.hnogames.domoticz.routines.engine.RepairOrigin
import nl.hnogames.domoticz.routines.engine.RepairProblem
import nl.hnogames.domoticz.routines.engine.Routine
import nl.hnogames.domoticz.routines.engine.RoutineFixtures
import nl.hnogames.domoticz.routines.engine.RoutineLapsed
import nl.hnogames.domoticz.routines.engine.RoutineNotifications
import nl.hnogames.domoticz.routines.engine.RoutineRunLog
import nl.hnogames.domoticz.routines.engine.RoutineRunStore
import nl.hnogames.domoticz.routines.engine.StoredRepair
import nl.hnogames.domoticz.routines.engine.UpgradeResult
import nl.hnogames.domoticz.routines.engine.UpgradeWait
import nl.hnogames.domoticz.ui.routines.editor.DeviceRead
import nl.hnogames.domoticz.ui.routines.editor.ReviewRead
import nl.hnogames.domoticz.ui.routines.editor.RoutineMasterAsk
import nl.hnogames.domoticz.ui.routines.editor.RoutineMasterPlan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What is asked and told, and when. */
class RoutineQuestionTest {
    private fun routine(id: String = "r1", on: Boolean = true) = RoutineFixtures.routine(id).copy(enabled = on)

    @Test fun eachQuestionHasATagOfItsOwn() {
        // the confirm dialog is still there when the master question is shown, the list when the release question is
        val tags = listOf("enable_routine", "routine_master_on", "pick_claim", "release", "review_confirm", "review_master")
            .map { RoutineConfirmDialog.tagOf(it) }
        assertEquals(tags.size, tags.toSet().size)
        assertNotEquals(RoutineConfirmDialog.tagOf("review_confirm_bulk"), RoutineConfirmDialog.tagOf("review_master"))
    }

    @Test fun aMasterQuestionThatCouldNotBeShownIsKept() {
        val routines = listOf(routine())
        var asked: RoutineMasterPlan? = null
        val kept = RoutineMasterPlan.ask(setOf("r1"), routines, { false }) { asked = it; false }
        assertEquals(setOf("r1"), kept)
        assertEquals(listOf(StarterKind.NFC), asked?.off)
        assertEquals(emptySet<String>(), RoutineMasterPlan.ask(kept, routines, { false }) { true })
    }

    @Test fun nothingIsAskedWhenTheMastersAreOnOrTheRoutineIsGone() {
        val never = { _: RoutineMasterPlan -> error("nothing to ask") }
        assertTrue(RoutineMasterPlan.ask(setOf("r1"), listOf(routine()), { true }, never).isEmpty())
        assertTrue(RoutineMasterPlan.ask(setOf("gone"), listOf(routine()), { false }, never).isEmpty())
        assertTrue(RoutineMasterPlan.ask(setOf("r1"), listOf(routine(on = false)), { false }, never).isEmpty())
        assertTrue(RoutineMasterPlan.ask(emptySet(), listOf(routine()), { false }, never).isEmpty())
    }

    @Test fun thePayloadOfAYesNamesKnownKindsOnly() {
        assertEquals(listOf(StarterKind.NFC, StarterKind.WIFI), RoutineMasterAsk.kinds("NFC,WIFI,LATER,"))
        assertTrue(RoutineMasterAsk.kinds("").isEmpty())
    }

    @Test fun theEnableQuestionIsAboutTheRoutineAsItIsNow() {
        val read = routine(on = false)
        assertEquals(RoutineQuestionStep.ASK, RoutineQuestionStep.of(read, read, listOf(ReviewRead.GUARDED)))
        assertEquals(RoutineQuestionStep.READ_AGAIN, RoutineQuestionStep.of(read, read.copy(name = "Other"), listOf(ReviewRead.GUARDED)))
        assertEquals(RoutineQuestionStep.DROP, RoutineQuestionStep.of(read, null, listOf(ReviewRead.GUARDED)))
        assertEquals(RoutineQuestionStep.DROP, RoutineQuestionStep.of(read, read.copy(enabled = true), listOf(ReviewRead.GUARDED)))
    }

    @Test fun aDeviceThatCouldNotBeReadIsNotAllowedFromTheHub() {
        val read = routine(on = false)
        fun step(vararg reads: ReviewRead?) = RoutineQuestionStep.of(read, read, reads.toList())
        assertEquals(RoutineQuestionStep.REFUSE, step(ReviewRead.UNREADABLE))
        assertEquals(RoutineQuestionStep.REFUSE, step(ReviewRead.ORDINARY, ReviewRead.UNREADABLE))
        assertEquals(RoutineQuestionStep.REFUSE, step(null))
        assertEquals(RoutineQuestionStep.ASK, step(ReviewRead.ORDINARY, ReviewRead.GUARDED))
        assertEquals(RoutineQuestionStep.ASK, step())
        assertEquals(RoutineQuestionStep.DROP, RoutineQuestionStep.of(read, null, listOf(ReviewRead.UNREADABLE)))
    }

    @Test fun whyADeviceCouldNotBeReadIsToldApart() {
        assertEquals(UnreadCause.NO_SERVER, UnreadCause.of(DeviceRead.NoServer))
        assertEquals(UnreadCause.DEVICE_GONE, UnreadCause.of(DeviceRead.Missing))
        assertEquals(UnreadCause.NOT_READ, UnreadCause.of(DeviceRead.Offline))
        fun told(vararg reads: Pair<ReviewRead?, UnreadCause?>) =
            UnreadCause.told(reads.map { it.first }, reads.map { it.second })
        val gone = ReviewRead.UNREADABLE to UnreadCause.DEVICE_GONE
        val offline = ReviewRead.UNREADABLE to UnreadCause.NOT_READ
        val fine = ReviewRead.ORDINARY to null
        assertEquals(UnreadCause.DEVICE_GONE to listOf(2), told(fine, offline, gone))
        assertEquals(UnreadCause.NOT_READ to listOf(0, 2), told(offline, fine, ReviewRead.UNREADABLE to null))
        assertEquals(UnreadCause.NO_SERVER to listOf(1), told(gone, ReviewRead.UNREADABLE to UnreadCause.NO_SERVER))
    }

    @Test fun theNotificationOpensTheStartersOnlyPastTheLock() {
        assertTrue(RoutinesOpenGate.fromIntent(true, Intent.FLAG_ACTIVITY_NEW_TASK))
        assertFalse(RoutinesOpenGate.fromIntent(true, Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY))
        assertFalse(RoutinesOpenGate.fromIntent(false, 0))
        assertTrue(RoutinesOpenGate.open(pending = true, finishing = false, destroyed = false, authPending = false))
        assertFalse(RoutinesOpenGate.open(pending = true, finishing = false, destroyed = false, authPending = true))
        assertFalse(RoutinesOpenGate.open(pending = false, finishing = false, destroyed = false, authPending = false))
        assertFalse(RoutinesOpenGate.open(pending = true, finishing = true, destroyed = false, authPending = false))
        assertFalse(RoutinesOpenGate.open(pending = true, finishing = false, destroyed = true, authPending = false))
    }

    @Test fun whoCameFromTheNoticeSeesTheStateAlsoAfterTheStartersWereConverted() {
        assertTrue(RoutinesEntry.statusInstead(fromNotice = true, wasStatus = false) { false })
        assertTrue(RoutinesEntry.statusInstead(fromNotice = false, wasStatus = true) { false })
        assertTrue(RoutinesEntry.statusInstead(fromNotice = false, wasStatus = false) { true })
        assertFalse(RoutinesEntry.statusInstead(fromNotice = false, wasStatus = false) { false })
    }

    @Test fun theStatusScreenOffersWhatHelps() {
        fun action(notice: RoutineNotice?, damaged: Boolean = false) = RoutineNotice.statusAction(notice, damaged)
        assertEquals(StatusAction.SERVER_SETTINGS, action(RoutineNotice.Waiting(UpgradeWait.NO_SERVER)))
        assertEquals(StatusAction.SERVER_SETTINGS, action(RoutineNotice.Waiting(UpgradeWait.SERVERS_UNREADABLE)))
        assertEquals(StatusAction.RETRY, action(RoutineNotice.Waiting(UpgradeWait.ROUTINES_UNREADABLE)))
        assertEquals(StatusAction.REMOVE_DAMAGED, action(RoutineNotice.Waiting(UpgradeWait.ROUTINES_UNREADABLE), true))
        assertEquals(StatusAction.NONE, action(RoutineNotice.Waiting(UpgradeWait.NEWER)))
        assertEquals(StatusAction.RETRY, action(RoutineNotice.Failed))
        assertEquals(StatusAction.NONE, action(null))
    }

    @Test fun discardingIsOfferedOnlyWithAFailureThatCanBeDiscarded() {
        fun of(upgrade: UpgradeResult, can: Boolean) = RoutineNotice.of(emptyList(), emptyList(), upgrade, can)
        assertEquals(listOf(RoutineNotice.Failed, RoutineNotice.Discard), of(UpgradeResult.Failed, true))
        assertEquals(listOf<RoutineNotice>(RoutineNotice.Failed), of(UpgradeResult.Failed, false))
        assertTrue(of(UpgradeResult.Nothing, true).isEmpty())
    }

    @Test fun aBlockedChannelShowsNothing() {
        assertFalse(RoutineNotifications.visible(0))
        assertTrue(RoutineNotifications.visible(3))
        assertTrue(RoutineNotifications.visible(null))
    }

    @Test fun withoutPremiumWhatCannotBeReachedIsCounted() {
        val off: Routine = routine("off", on = false).copy(note = "unknown")
        val routines = listOf(routine("on"), routine("chosen", on = false), off)
        fun repair(origin: RepairOrigin) =
            StoredRepair(StarterKind.NFC, 0, RepairProblem.ENTRY_UNREADABLE, null, origin)
        val repairs = listOf(repair(RepairOrigin.MIGRATION), repair(RepairOrigin.RUN))
        assertEquals(2, RoutineLapsed.count(routines, repairs))
        assertEquals(LapsedNotice.PAUSED, RoutineLapsed.due(true, 1, 2))
        assertEquals(LapsedNotice.WAITING, RoutineLapsed.due(true, 0, 2))
        assertNull(RoutineLapsed.due(true, 0, 0))
        // premium, or not known
        assertNull(RoutineLapsed.due(false, 1, 2))
    }

    @Test fun thePauseIsToldOncePerEndedPeriod_andNeverNextToTheOtherNotice() {
        val map = HashMap<String, String>()
        val log = RoutineRunLog(object : RoutineRunStore {
            override fun get(key: String): String? = map[key]
            override fun put(key: String, value: String): Boolean {
                map[key] = value
                return true
            }
        })
        var told = 0
        log.takePausedNotice { false }
        log.takePausedNotice { told++; true }
        log.takePausedNotice { told++; true }
        log.takeLapsedNotice { told++; true }
        assertEquals(1, told)
        log.resetPausedNotice()
        log.takePausedNotice { told++; true }
        assertEquals(2, told)
    }

    @Test fun itIsToldOnce_andOnlyWhenItCouldBeShown() {
        val map = HashMap<String, String>()
        val log = RoutineRunLog(object : RoutineRunStore {
            override fun get(key: String): String? = map[key]
            override fun put(key: String, value: String): Boolean {
                map[key] = value
                return true
            }
        })
        var told = 0
        log.takeLapsedNotice { false }
        log.takeLapsedNotice { told++; true }
        log.takeLapsedNotice { told++; true }
        assertEquals(1, told)
    }
}
