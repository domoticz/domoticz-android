package nl.hnogames.domoticz.ui.routines

import com.google.gson.JsonObject
import nl.hnogames.domoticz.routines.StarterEvent
import nl.hnogames.domoticz.routines.StarterKind
import nl.hnogames.domoticz.routines.engine.ActionRecord
import nl.hnogames.domoticz.routines.engine.ActionStatus
import nl.hnogames.domoticz.routines.engine.RepairOrigin
import nl.hnogames.domoticz.routines.engine.RepairProblem
import nl.hnogames.domoticz.routines.engine.StoredRepair
import nl.hnogames.domoticz.routines.engine.UpgradeResult
import nl.hnogames.domoticz.routines.engine.UpgradeWait
import nl.hnogames.domoticz.routines.engine.Routine
import nl.hnogames.domoticz.routines.engine.RoutineAction
import nl.hnogames.domoticz.routines.engine.RoutineCommand
import nl.hnogames.domoticz.routines.engine.RoutineEntry
import nl.hnogames.domoticz.routines.engine.RoutineList
import nl.hnogames.domoticz.routines.engine.RoutineProblem
import nl.hnogames.domoticz.routines.engine.RoutineRunRecord
import nl.hnogames.domoticz.routines.engine.RoutineStarter
import nl.hnogames.domoticz.routines.engine.RunState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import nl.hnogames.domoticz.routines.engine.RoutineReason
import org.junit.Test

class RoutineHubModelTest {
    private fun routine(
        source: String, enabled: Boolean = true, kind: StarterKind = StarterKind.NFC, name: String? = source, starter: Boolean = true,
    ) = Routine(
        name = "Evening", serverId = null, serverName = "S",
        starters = listOf(RoutineStarter(kind, source, StarterEvent.FIRE, name = name, enabled = starter)),
        checks = emptyList(),
        actions = listOf(RoutineAction(1, "Lamp", false, RoutineCommand.FOLLOW_TRIGGER)),
        enabled = enabled, id = "r1",
    )

    private fun ready(r: Routine) = RoutineEntry.Ready(r)

    private fun input(
        vararg entries: RoutineEntry,
        record: RoutineRunRecord? = null,
        serverMissing: Boolean = false,
        list: RoutineList = RoutineList.Ok(entries.toList(), false, JsonObject()),
    ) = RoutineHubInput(list, { record }, { serverMissing })

    /** The "no routines yet" the list says, null when it says none. */
    private fun emptyOf(items: List<HubItem>) = items.filterIsInstance<HubItem.NoRoutines>().firstOrNull()?.empty

    private fun build(input: RoutineHubInput, filter: StarterKind? = null, masterOn: Boolean = true) =
        HubSections.build(filter, { masterOn }, 1, 0L, routines = input)

    private fun routineCard(items: List<HubItem>) = items.filterIsInstance<HubItem.RoutineCard>().single()

    @Test fun masterRows() {
        val items = HubSections.build(null, { it == StarterKind.SPEECH }, 1, 0L, routines = input(ready(routine("tag"))))
        val headers = items.filterIsInstance<HubItem.Header>().associateBy { it.kind }
        assertEquals(HubKinds.kinds(), headers.keys.toList())
        assertEquals(HubItem.Header(StarterKind.NFC, 1, false), headers[StarterKind.NFC])
        assertEquals(HubItem.Header(StarterKind.SPEECH, 0, true), headers[StarterKind.SPEECH])
        assertTrue(RoutineNotice.starts(listOf(routine("tag")), StarterKind.NFC))
        assertTrue(!RoutineNotice.starts(listOf(routine("tag", enabled = false)), StarterKind.NFC))
    }

    @Test fun repairsShown() {
        val repair = StoredRepair(StarterKind.NFC, 0, RepairProblem.ENTRY_UNUSABLE, "Door", RepairOrigin.MIGRATION)
        val waiting = routine("tag").let { r -> r.copy(actions = r.actions.map { it.copy(unconfirmed = true) }) }
        assertEquals(
            listOf(
                RoutineNotice.Waiting(UpgradeWait.NO_SERVER), RoutineNotice.Unconfirmed(1, "r1"), RoutineNotice.Repair(repair),
            ),
            RoutineNotice.of(listOf(waiting), listOf(repair), UpgradeResult.Waiting(UpgradeWait.NO_SERVER)),
        )
        assertEquals(listOf(RoutineNotice.Failed), RoutineNotice.of(listOf(routine("tag")), emptyList(), UpgradeResult.Failed))
        assertTrue(RoutineNotice.of(emptyList(), emptyList(), null).isEmpty())
    }

    @Test fun noneYetIsShownOnTopAlsoUnderEachFilter() {
        val items = build(input())
        assertEquals(listOf(HubItem.RoutineHeader(0), HubItem.NoRoutines(true)), items.take(2))
        // the sections of the kinds are there too, and the list still says there are none
        assertEquals(HubEmpty.All, emptyOf(items))
        for (kind in HubKinds.kinds()) {
            val filtered = build(input(), filter = kind)
            assertEquals(HubItem.RoutineHeader(0), filtered[0])
            assertEquals(HubEmpty.Filtered(kind), emptyOf(filtered))
            assertEquals(listOf(kind), filtered.filterIsInstance<HubItem.Header>().map { it.kind })
        }
    }

    @Test fun createIsOfferedOnce() {
        val items = RoutineHubSection.build(null, input(), { true }, 1, 0L)
        // one Create button, not one in the header as well
        assertEquals(listOf(HubItem.RoutineHeader(0, false), HubItem.NoRoutines(true)), items)
        assertEquals(items, build(input()).take(2))
    }

    @Test fun aRoutineCardIsOnTopAndCountsAsContent() {
        val items = build(input(ready(routine("tag"))))
        assertEquals(HubItem.RoutineHeader(1, true), items[0])
        val card = items[1] as HubItem.RoutineCard
        assertEquals(listOf(RoutineStarterLine(StarterKind.NFC, "tag", listOf(StarterEvent.FIRE))), card.starters)
        assertEquals(emptyList<RoutineNote>(), card.notes)
        assertNull(card.run)
        assertNull(emptyOf(build(input(ready(routine("tag"))), masterOn = false)))
    }

    @Test fun aFilterShowsOnlyRoutinesOfThatKind() {
        val input = input(ready(routine("tag")))
        assertEquals(1, build(input, filter = StarterKind.NFC).count { it is HubItem.RoutineCard })
        assertEquals(0, build(input, filter = StarterKind.QR).count { it is HubItem.RoutineCard })
        assertEquals(HubEmpty.Filtered(StarterKind.QR), emptyOf(build(input, filter = StarterKind.QR)))
    }

    @Test fun damagedAndNewerRoutinesAreShownAsSuch() {
        for ((problem, note) in listOf(
            RoutineProblem.DAMAGED to RoutineNote.DAMAGED, RoutineProblem.NEEDS_NEWER_VERSION to RoutineNote.NEEDS_NEWER,
        )) {
            val entry = RoutineEntry.Blocked("{}", problem, "r2", "Old", emptyList(), false)
            val card = routineCard(build(input(entry)))
            assertEquals(listOf(note), card.notes)
            assertEquals(entry, card.entry)
        }
    }

    @Test fun withSeveralKinds_onlyTheKindsThatAreOffAreNamed() {
        val two = routine("tag").let { it.copy(starters = it.starters + RoutineStarter(StarterKind.WIFI, "home", StarterEvent.CONNECT, name = "home")) }
        fun card(on: Set<StarterKind>) =
            routineCard(HubSections.build(null, { it in on }, 1, 0L, routines = input(ready(two))))
        card(setOf(StarterKind.NFC)).let {
            assertEquals(listOf(RoutineNote.MASTER_KINDS_OFF), it.notes)
            assertEquals(listOf(StarterKind.WIFI), it.offKinds)
        }
        assertEquals(listOf(StarterKind.NFC, StarterKind.WIFI), card(emptySet()).offKinds)
        assertEquals(emptyList<RoutineNote>(), card(setOf(StarterKind.NFC, StarterKind.WIFI)).notes)
    }

    @Test fun aListThatCannotBeReadIsNotShownAsNoneYet() {
        val items = build(input(list = RoutineList.Unreadable(false)))
        assertTrue(items.none { it is HubItem.NoRoutines || it is HubItem.RoutineHeader })
    }

    @Test fun eachStateOfARoutineHasItsNote() {
        fun notes(r: Routine = routine("tag"), master: Boolean = true, serverMissing: Boolean = false) =
            routineCard(build(input(ready(r), serverMissing = serverMissing), masterOn = master)).notes

        assertEquals(listOf(RoutineNote.MISSING_STARTER), notes(r = routine("tag", name = null)))
        assertEquals(listOf(RoutineNote.MISSING_SERVER), notes(serverMissing = true))
        assertEquals(listOf(RoutineNote.MASTER_OFF), notes(master = false))
        assertEquals(listOf(RoutineNote.STARTER_OFF), notes(r = routine("tag", starter = false)))
        assertEquals(listOf(RoutineNote.OFF), notes(r = routine("tag", enabled = false)))
    }

    @Test fun usingNamesTheRoutinesOfASource() {
        val off = RoutineList.Ok(listOf(ready(routine("tag", enabled = false))), false, JsonObject())
        // also when the routine is off
        assertEquals(listOf("Evening"), RoutineHubSection.using(off, StarterKind.NFC, "tag"))
        assertEquals(emptyList<String>(), RoutineHubSection.using(off, StarterKind.QR, "tag"))
    }

    @Test fun lastRunTexts() {
        fun run(state: RunState, vararg statuses: ActionStatus) = RoutineHubSection.run(
            RoutineRunRecord("w", 0L, StarterEvent.FIRE, state, statuses.map { ActionRecord(it) }), 2 * 60_000L,
        )!!.text

        assertEquals(RoutineRunText.RUNNING, run(RunState.RUNNING))
        assertEquals(RoutineRunText.DONE, run(RunState.DONE, ActionStatus.SENT, ActionStatus.ALREADY))
        assertEquals(RoutineRunText.FAILED, run(RunState.DONE, ActionStatus.SENT, ActionStatus.REFUSED))
        assertEquals(RoutineRunText.NO_MATCH, run(RunState.CHECKS_NOT_MATCHED))
        assertEquals(RoutineRunText.UNREADABLE, run(RunState.CHECKS_UNREADABLE))
        assertEquals(RoutineRunText.INTERRUPTED, run(RunState.INTERRUPTED))
    }

    @Test fun repairBannerByPriority() {
        val ok = RoutineList.Ok(emptyList(), false, JsonObject())
        val damaged = RoutineList.Unreadable(false)
        assertNull(RoutineRepair.of(ok, false))
        assertEquals(RoutineRepair.Newer, RoutineRepair.of(damaged, true))
        assertEquals(RoutineRepair.Damaged, RoutineRepair.of(damaged, false))
    }

    @Test fun aStarterOfItsOwnIsNamedByTheRoutine_andItsNoteIsTold() {
        val plain = routine("tag-z")
        val card = routineCard(
            build(input(ready(plain.copy(note = "no_id", starters = plain.starters.map { it.copy(name = "Door tag") })))),
        )
        assertEquals("Door tag", card.starters.single().name)
        assertEquals(RoutineReason("no_id"), card.reason)
        assertTrue(RoutineNote.MISSING_STARTER !in card.notes)
    }
}
