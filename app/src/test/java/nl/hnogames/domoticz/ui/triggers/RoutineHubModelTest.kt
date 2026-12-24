package nl.hnogames.domoticz.ui.triggers

import com.google.gson.JsonObject
import nl.hnogames.domoticz.triggers.TriggerEvent
import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.triggers.TriggerLastRun
import nl.hnogames.domoticz.triggers.TriggerOutcome
import nl.hnogames.domoticz.triggers.routine.ActionRecord
import nl.hnogames.domoticz.triggers.routine.ActionStatus
import nl.hnogames.domoticz.triggers.routine.ClaimState
import nl.hnogames.domoticz.triggers.routine.RepairOrigin
import nl.hnogames.domoticz.triggers.routine.RepairProblem
import nl.hnogames.domoticz.triggers.routine.StoredRepair
import nl.hnogames.domoticz.triggers.routine.UpgradeResult
import nl.hnogames.domoticz.triggers.routine.UpgradeWait
import nl.hnogames.domoticz.triggers.routine.Routine
import nl.hnogames.domoticz.triggers.routine.RoutineAction
import nl.hnogames.domoticz.triggers.routine.RoutineCommand
import nl.hnogames.domoticz.triggers.routine.RoutineEntry
import nl.hnogames.domoticz.triggers.routine.RoutineList
import nl.hnogames.domoticz.triggers.routine.RoutineProblem
import nl.hnogames.domoticz.triggers.routine.RoutineRunRecord
import nl.hnogames.domoticz.triggers.routine.RoutineSource
import nl.hnogames.domoticz.triggers.routine.RoutineTrigger
import nl.hnogames.domoticz.triggers.routine.RunState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import nl.hnogames.domoticz.triggers.routine.RoutineReason
import org.junit.Test

class RoutineHubModelTest {
    private fun row(id: String, enabled: Boolean = true) = TriggerRow(
        TriggerDraft(TriggerKey(id, 0), name = id, deviceIdx = 1, deviceName = "Lamp", value = null, serverName = "S", enabled = enabled),
        TriggerServerState.Active,
    )

    private fun routine(source: String, enabled: Boolean = true, kind: TriggerKind = TriggerKind.NFC) = Routine(
        name = "Evening", serverId = null, serverName = "S",
        triggers = listOf(RoutineTrigger(kind, source, TriggerEvent.FIRE)),
        checks = emptyList(),
        actions = listOf(RoutineAction(1, "Lamp", false, RoutineCommand.FOLLOW_TRIGGER)),
        enabled = enabled, id = "r1",
    )

    private fun ready(r: Routine) = RoutineEntry.Ready(r)

    private fun input(
        vararg entries: RoutineEntry,
        claim: ClaimState = ClaimState.FREE,
        record: RoutineRunRecord? = null,
        serverMissing: Boolean = false,
        list: RoutineList = RoutineList.Ok(entries.toList(), false, JsonObject()),
    ) = RoutineHubInput(list, { _, _ -> claim }, { record }, { serverMissing })

    private fun build(
        input: RoutineHubInput,
        rows: List<TriggerRow> = listOf(row("tag")),
        filter: TriggerKind? = null,
        masterOn: Boolean = true,
    ) = TriggerHubSections.build(filter, mapOf(TriggerKind.NFC to rows), { masterOn }, 1, { _, _ -> null }, 0L, routines = input)

    private fun routineCard(items: List<HubItem>) = items.filterIsInstance<HubItem.RoutineCard>().single()

    private fun closed(input: RoutineHubInput, masterOn: (TriggerKind) -> Boolean, rows: List<TriggerRow>) =
        TriggerHubSections.build(
            null, mapOf(TriggerKind.NFC to rows), masterOn, 1, { _, _ -> null }, 0L, routines = input, onlyRoutines = true,
        )

    @Test fun onlyRoutines() {
        val items = closed(input(ready(routine("tag"))), { false }, listOf(row("tag")))
        assertTrue(items.none { it is HubItem.Card })
        assertEquals(1, items.count { it is HubItem.RoutineCard })
        assertTrue(HubItem.NoRoutines(true, true) in closed(input(), { false }, emptyList()))
    }

    @Test fun masterRowsWithoutLists() {
        val items = closed(input(ready(routine("tag"))), { it == TriggerKind.SPEECH }, emptyList())
        assertEquals(
            listOf(HubItem.Header(TriggerKind.NFC, 1, false), HubItem.Header(TriggerKind.SPEECH, 0, true)),
            items.filterIsInstance<HubItem.Header>(),
        )
        assertTrue(RoutineNotice.starts(listOf(routine("tag")), TriggerKind.NFC))
        assertTrue(!RoutineNotice.starts(listOf(routine("tag", enabled = false)), TriggerKind.NFC))
    }

    @Test fun repairsShown() {
        val repair = StoredRepair(TriggerKind.NFC, 0, RepairProblem.ENTRY_UNUSABLE, "Door", RepairOrigin.MIGRATION)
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

    @Test fun noneYetIsShownOnTopWithoutAFilterOnly() {
        val items = build(input())
        assertEquals(listOf(HubItem.RoutineHeader(0), HubItem.NoRoutines(true)), items.take(2))
        assertTrue(build(input(), filter = TriggerKind.NFC).none { it is HubItem.NoRoutines || it is HubItem.RoutineHeader })
        // the empty routine section does not count as content
        val bare = listOf(HubItem.RoutineHeader(0), HubItem.NoRoutines(true))
        assertEquals(HubEmpty.All, TriggerHubSections.emptyState(bare, null))
    }

    @Test fun createIsOfferedOnceAlsoWithoutAStoredTrigger() {
        val rows = mapOf(TriggerKind.NFC to listOf(row("tag")))
        val items = RoutineHubSection.build(null, input(), rows, { true }, 1, 0L)
        // one Create button, not one in the header as well
        assertEquals(listOf(HubItem.RoutineHeader(0, false), HubItem.NoRoutines(true)), items)
        assertEquals(listOf(HubItem.RoutineHeader(0, false), HubItem.NoRoutines(true)), build(input(), rows = emptyList()).take(2))
    }

    @Test fun aRoutineCardIsOnTopAndCountsAsContent() {
        val items = build(input(ready(routine("tag"))))
        assertEquals(HubItem.RoutineHeader(1, true), items[0])
        val card = items[1] as HubItem.RoutineCard
        assertEquals(listOf(RoutineTriggerLine(TriggerKind.NFC, "tag", listOf(TriggerEvent.FIRE))), card.triggers)
        assertEquals(emptyList<RoutineNote>(), card.notes)
        assertNull(card.run)
        assertEquals(HubEmpty.None, TriggerHubSections.emptyState(build(input(ready(routine("tag"))), rows = emptyList()), null))
    }

    @Test fun aFilterShowsOnlyRoutinesOfThatKind() {
        val input = input(ready(routine("tag")))
        assertEquals(1, build(input, filter = TriggerKind.NFC).count { it is HubItem.RoutineCard })
        assertEquals(0, build(input, filter = TriggerKind.QR).count { it is HubItem.RoutineCard })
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
        val two = routine("tag").let { it.copy(triggers = it.triggers + RoutineTrigger(TriggerKind.WIFI, "home", TriggerEvent.CONNECT)) }
        fun card(on: Set<TriggerKind>) = routineCard(
            TriggerHubSections.build(
                null, mapOf(TriggerKind.NFC to listOf(row("tag")), TriggerKind.WIFI to listOf(row("home"))),
                { it in on }, 1, { _, _ -> null }, 0L, routines = input(ready(two)),
            )
        )
        card(setOf(TriggerKind.NFC)).let {
            assertEquals(listOf(RoutineNote.MASTER_KINDS_OFF), it.notes)
            assertEquals(listOf(TriggerKind.WIFI), it.offKinds)
        }
        assertEquals(listOf(TriggerKind.NFC, TriggerKind.WIFI), card(emptySet()).offKinds)
        assertEquals(emptyList<RoutineNote>(), card(setOf(TriggerKind.NFC, TriggerKind.WIFI)).notes)
    }

    @Test fun aPickInTheRepairListMeansThatClaim_alsoWhenTheListChanged() {
        val first = RoutineSource("NFC", "a")
        val second = RoutineSource("NFC", "b")
        assertEquals(second, ClaimPayload.find(ClaimPayload.of(second), listOf(second)))
        assertEquals(null, ClaimPayload.find(ClaimPayload.of(first), listOf(second)))
    }

    @Test fun aListThatCannotBeReadIsNotShownAsNoneYet() {
        val items = build(input(list = RoutineList.Unreadable(false)))
        assertTrue(items.none { it is HubItem.NoRoutines || it is HubItem.RoutineHeader })
    }

    @Test fun eachStateOfARoutineHasItsNote() {
        fun notes(
            r: Routine = routine("tag"), rows: List<TriggerRow> = listOf(row("tag")), master: Boolean = true, serverMissing: Boolean = false,
        ) = routineCard(build(input(ready(r), serverMissing = serverMissing), rows, masterOn = master)).notes

        assertEquals(listOf(RoutineNote.MISSING_TRIGGER), notes(rows = emptyList()))
        assertEquals(listOf(RoutineNote.MISSING_SERVER), notes(serverMissing = true))
        assertEquals(listOf(RoutineNote.MASTER_OFF), notes(master = false))
        assertEquals(listOf(RoutineNote.TRIGGER_OFF), notes(rows = listOf(row("tag", enabled = false))))
        assertEquals(listOf(RoutineNote.OFF), notes(r = routine("tag", enabled = false)))
    }

    @Test fun aClaimedTriggerCardNamesTheRoutineAndHidesItsOwnLastRun() {
        val items = TriggerHubSections.build(
            TriggerKind.NFC, mapOf(TriggerKind.NFC to listOf(row("tag"))), { true }, 1,
            { _, _ -> TriggerLastRun(0L, TriggerEvent.FIRE, TriggerOutcome.SENT) }, 0L,
            routines = input(ready(routine("tag", enabled = false)), claim = ClaimState.CLAIMED),
        )
        val card = items.filterIsInstance<HubItem.Card>().single()
        // also when the routine is off
        assertEquals(UsedBy.Routines(listOf("Evening")), card.usedBy)
        assertNull(card.status)
    }

    @Test fun usedByFollowsTheClaim() {
        assertNull(RoutineHubSection.usedBy(input(claim = ClaimState.FREE), TriggerKind.NFC, "tag"))
        assertEquals(UsedBy.Held, RoutineHubSection.usedBy(input(claim = ClaimState.CLAIMED), TriggerKind.NFC, "tag"))
        assertEquals(UsedBy.Unknown, RoutineHubSection.usedBy(input(claim = ClaimState.UNKNOWN), TriggerKind.NFC, "tag"))
    }

    @Test fun lastRunTexts() {
        fun run(state: RunState, vararg statuses: ActionStatus) = RoutineHubSection.run(
            RoutineRunRecord("w", 0L, TriggerEvent.FIRE, state, statuses.map { ActionRecord(it) }), 2 * 60_000L,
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
        val kept = listOf(RoutineSource("NFC", "tag"))
        assertNull(RoutineRepair.of(ok, false, false, emptyList()))
        assertEquals(RoutineRepair.Newer, RoutineRepair.of(damaged, true, true, kept))
        assertEquals(RoutineRepair.Damaged, RoutineRepair.of(damaged, false, true, kept))
        assertEquals(RoutineRepair.Unknown, RoutineRepair.of(ok, false, true, kept))
        assertEquals(RoutineRepair.Kept(kept), RoutineRepair.of(ok, false, false, kept))
        assertNull(RoutineRepair.of(ok, false, false, listOf(RoutineSource("LATER", "x"))))
    }

    @Test fun aStarterOfItsOwnIsNamedByTheRoutine_andItsNoteIsTold() {
        val plain = routine("tag-z")
        val card = routineCard(
            build(input(ready(plain.copy(note = "no_id", triggers = plain.triggers.map { it.copy(name = "Door tag") })))),
        )
        assertEquals("Door tag", card.triggers.single().name)
        assertEquals(RoutineReason("no_id"), card.reason)
        assertTrue(RoutineNote.MISSING_TRIGGER !in card.notes)
    }
}
