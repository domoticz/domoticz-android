package nl.hnogames.domoticz.ui.triggers.routine

import nl.hnogames.domoticz.containers.BeaconInfo
import nl.hnogames.domoticz.containers.BluetoothInfo
import nl.hnogames.domoticz.containers.LocationInfo
import nl.hnogames.domoticz.containers.NFCInfo
import nl.hnogames.domoticz.containers.QRCodeInfo
import nl.hnogames.domoticz.containers.SpeechInfo
import nl.hnogames.domoticz.containers.WifiInfo
import nl.hnogames.domoticz.triggers.SceneBlock
import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.triggers.routine.RoutineCheck
import nl.hnogames.domoticzapi.Containers.DevicesInfo
import nl.hnogames.domoticz.triggers.routine.FakeRoutinePrefs
import nl.hnogames.domoticz.triggers.routine.RoutineCommand
import nl.hnogames.domoticz.triggers.routine.RoutineEntry
import nl.hnogames.domoticz.triggers.routine.RoutineFixtures
import nl.hnogames.domoticz.triggers.routine.RoutineList
import nl.hnogames.domoticz.triggers.routine.RoutineRefusal
import nl.hnogames.domoticz.triggers.routine.RoutineSave
import nl.hnogames.domoticz.triggers.routine.RoutineWrite
import nl.hnogames.domoticz.triggers.routine.RoutineStore
import nl.hnogames.domoticz.ui.device.DeviceFixtures
import nl.hnogames.domoticz.ui.triggers.TriggerDraft
import nl.hnogames.domoticz.ui.triggers.TriggerKey
import nl.hnogames.domoticz.ui.triggers.TriggerRow
import nl.hnogames.domoticz.ui.triggers.TriggerServerState
import com.google.android.gms.maps.model.LatLng
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import com.google.gson.JsonObject
import nl.hnogames.domoticz.triggers.TriggerEvent
import nl.hnogames.domoticz.triggers.routine.CodeLookup
import nl.hnogames.domoticz.triggers.routine.RoutineRegistrations
import nl.hnogames.domoticz.triggers.routine.RoutineSideEffects
import nl.hnogames.domoticz.utils.GeofenceTransitionRule
import nl.hnogames.domoticz.triggers.routine.Routine
import nl.hnogames.domoticz.triggers.routine.RoutineReason
import nl.hnogames.domoticz.triggers.routine.RoutineTrigger
import org.junit.Test

class RoutineEditorControllerTest {
    private class MapState : EditorState {
        val map = HashMap<String, String?>()
        override fun get(key: String) = map[key]
        override fun set(key: String, value: String?) {
            map[key] = value
        }
    }

    private class FakeEnv(val prefs: FakeRoutinePrefs = FakeRoutinePrefs()) : RoutineEditorEnv {
        override val store = RoutineStore(prefs)
        override val mapper = DeviceFixtures.mapper()
        val tags = mutableListOf("tag-a", "tag-b")
        var servers = listOf(EditorServer("s1", "Home"))
        var state: TriggerServerState = TriggerServerState.Active
        var serverThere = true
        var kindsOn = true
        var enabled = true
        var effects: RoutineSideEffects? = null

        override fun <T> around(change: () -> T): T {
            val set = effects ?: return change()
            return set.around(change)
        }

        val asked = mutableListOf<Pair<Int, (DeviceRead) -> Unit>>()

        /** Answers at once when set; otherwise the test answers through [asked]. */
        var answer: ((Int) -> DeviceRead)? = { idx -> DeviceRead.Found(DeviceFixtures.device(idx = idx, name = "Lamp"), null) }

        /** The device and scene flag the first tag switches directly. */
        var linked: Pair<Int, Boolean>? = null

        override fun triggers(kind: TriggerKind) = if (kind != TriggerKind.NFC) emptyList() else tags.map {
            val link = linked.takeIf { _ -> it == tags.first() }
            val draft = TriggerDraft(TriggerKey(it, 0), name = it, serverId = "s1", serverName = "Home", enabled = enabled)
            TriggerRow(
                if (link == null) draft else draft.copy(deviceIdx = link.first, isSceneOrGroup = link.second),
                state,
            )
        }

        override fun entry(kind: TriggerKind, key: TriggerKey): Any? =
            if (kind != TriggerKind.NFC || key.id !in tags) null else NFCInfo().also {
                it.id = key.id
                it.name = key.id
            }

        override fun kindName(kind: TriggerKind) = kind.name
        override fun servers() = servers
        override fun activeServer() = EditorServer("s1", "Home")
        override fun hasServer(id: String?, name: String?) = serverThere
        override fun kindEnabled(kind: TriggerKind) = kindsOn
        override fun setpointBounds(serverId: String?, serverName: String?) = 5.0 to 30.0
        override fun readDevice(serverId: String?, serverName: String?, idx: Int, isSceneOrGroup: Boolean, done: (DeviceRead) -> Unit) {
            val now = answer
            if (now != null) done(now(idx)) else asked.add(idx to done)
        }
    }

    private val env = FakeEnv()
    private val state = MapState()
    private fun editor(id: String? = null, s: MapState = state, ownStarters: Boolean = false) =
        RoutineEditorController(s, env, ownStarters) {}.also { it.start(id) }

    /** A new routine with one trigger and one action. */
    private fun filled(): RoutineEditorController = editor().also {
        it.addSource(TriggerKind.NFC, "tag-a")
        assertTrue(it.beginPick(null))
        it.picked(5, "Lamp", false)
    }

    private fun stored() = (env.store.list() as? RoutineList.Ok)?.entries.orEmpty().filterIsInstance<RoutineEntry.Ready>().map { it.routine }

    /** A stored routine "r" on tag-a, and an editor on it with a changed name. */
    private fun editing(): RoutineEditorController {
        val c = filled()
        c.save()
        c.confirmClaim()
        val e = editor(stored().single().id, MapState())
        e.rename("Mine")
        return e
    }

    @Test fun aNewRoutineNamesItsTriggersBeforeItIsSaved() {
        val c = filled()
        c.save()
        assertEquals(EditorStep.CLAIM, c.step)
        assertEquals(listOf(ClaimLine(TriggerKind.NFC, "tag-a")), c.claimSummary()!!.stops)
        assertTrue(stored().isEmpty())
        c.confirmClaim()
        assertTrue(c.finished)
        assertEquals("tag-a", stored().single().name)
    }

    @Test fun aSecondSaveWhileTheDialogIsOpenDoesNothing() {
        val c = filled()
        c.save()
        c.save()
        assertEquals(EditorStep.CLAIM, c.step)
        c.confirmClaim()
        c.confirmClaim()
        c.save()
        assertEquals(1, stored().size)
    }

    @Test fun anEmptyRoutineShowsItsErrorsAndIsNotSaved() {
        val c = editor()
        assertTrue(c.view()!!.sourceIssues.isEmpty())
        c.save()
        assertEquals(listOf(RoutineIssue.Problem.NO_SOURCE), c.view()!!.sourceIssues)
        assertEquals(listOf(RoutineIssue.Problem.NO_ACTION), c.view()!!.actionIssues)
        assertFalse(c.finished)
        assertTrue(stored().isEmpty())
    }

    @Test fun aFailedWriteKeepsTheDraft() {
        val c = filled()
        c.save()
        env.prefs.fail = true
        c.confirmClaim()
        assertEquals(EditorNotice.NotSaved, c.notice)
        assertFalse(c.finished)
        assertEquals(1, c.view()!!.actions.size)
    }

    @Test fun aRoutineChangedElsewhereAsksFirstAndCanBeOverwritten() {
        val e = editing()
        env.store.save(stored().single().copy(name = "Elsewhere"))
        e.save()
        assertEquals(EditorStep.CHANGED, e.step)
        e.overwrite()
        assertTrue(e.finished)
        assertEquals("Mine", stored().single().name)
    }

    @Test fun reloadTakesTheStoredRoutine() {
        val e = editing()
        env.store.save(stored().single().copy(name = "Elsewhere"))
        e.save()
        e.reload()
        assertEquals("Elsewhere", e.draft!!.name)
        assertFalse(e.finished)
    }

    @Test fun aDeletedRoutineCanBeSavedAsNew() {
        val e = editing()
        val list = env.store.list() as RoutineList.Ok
        env.store.delete(list.entries.single())
        e.save()
        assertEquals(EditorStep.GONE, e.step)
        e.saveAsNew()
        // its trigger is claimed anew, so that is asked like for any new routine
        assertEquals(EditorStep.CLAIM, e.step)
        e.confirmClaim()
        assertEquals("Mine", stored().single().name)
    }

    @Test fun theDraftAndTheOpenDialogSurviveARecreatedEditor() {
        val c = filled()
        c.save()
        val again = editor()
        assertEquals(c.draft, again.draft)
        assertEquals(EditorStep.CLAIM, again.step)
        again.confirmClaim()
        assertEquals(1, stored().size)
    }

    @Test fun aPickThatWasNotAnsweredIsReadAgainAfterRecreation() {
        val c = editor()
        env.answer = null
        c.beginPick(null)
        c.picked(5, "Lamp", false)
        assertTrue(c.view()!!.reading)
        c.clear()
        env.answer = { DeviceRead.Found(DeviceFixtures.device(idx = it, name = "Lamp"), null) }
        env.asked.single().second(DeviceRead.Offline)
        assertNull(c.notice)
        assertEquals(listOf(5), editor().draft!!.actions.map { it.action.idx })
    }

    @Test fun aLockIsNotAdded() {
        env.answer = { DeviceRead.Found(DeviceFixtures.device(idx = it, switchTypeVal = 19), null) }
        val c = editor()
        c.beginPick(null)
        c.picked(5, "Door", false)
        assertEquals(EditorNotice.Refused(RoutineRefusal.LOCK), c.notice)
        assertTrue(c.draft!!.actions.isEmpty())
    }

    @Test fun aDeviceThatCannotBeReadIsNotAdded() {
        env.answer = { DeviceRead.Offline }
        val c = editor()
        c.beginPick(null)
        c.picked(5, "Lamp", false)
        assertEquals(EditorNotice.Unreadable, c.notice)
        assertTrue(c.draft!!.actions.isEmpty())
    }

    @Test fun backAsksOnlyWithUnsavedChanges() {
        val clean = editor()
        clean.back()
        assertTrue(clean.finished)
        val dirty = editor(s = MapState())
        dirty.addSource(TriggerKind.NFC, "tag-a")
        dirty.back()
        assertEquals(EditorStep.DISCARD, dirty.step)
        assertFalse(dirty.finished)
        dirty.discard()
        assertTrue(dirty.finished)
    }

    @Test fun aRemovedRowCanBeUndone() {
        val c = filled()
        val key = c.draft!!.actions.single().key
        c.removeAction(key)
        assertEquals(EditorNotice.Removed, c.notice)
        c.undo()
        assertNotNull(c.draft!!.actions.singleOrNull())
        c.setCommand(key, RoutineCommand.OFF)
        assertEquals(RoutineCommand.OFF, c.draft!!.actions.single().action.command)
    }

    @Test fun actionsOfAMissingServerCannotBeMoved() {
        val c = filled()
        c.beginPick(null)
        c.picked(6, "Fan", false)
        assertTrue(c.view()!!.actions.first().canDown)
        env.serverThere = false
        assertTrue(c.view()!!.actions.none { it.canUp || it.canDown })
    }

    /** tag-a switches [idx] directly. */
    private fun link(idx: Int = 7, scene: Boolean = false) {
        env.linked = idx to scene
    }

    private fun RoutineEditorController.sourceRow() = view()!!.sources.single()

    private fun RoutineEditorController.choice() = sourceChoices().first { it.source == "tag-a" }

    @Test fun aTriggerOfAProtectedDeviceIsNotTakenOver() {
        link()
        env.answer = { DeviceRead.Found(DeviceFixtures.device(idx = it) { put("Protected", true) }, null) }
        val c = editor()
        assertEquals(RoutineSourceRules.Refusal.PROTECTED, c.choice().refusal)
        c.addSource(TriggerKind.NFC, "tag-a")
        assertTrue(c.draft!!.sources.isEmpty())
    }

    @Test fun aTriggerOfASceneWithAGuardedMemberIsNotTakenOver() {
        link(scene = true)
        env.answer = { DeviceRead.Found(DeviceFixtures.device(idx = it, type = "Scene", subType = null), SceneBlock.GUARDED) }
        val c = editor()
        assertEquals(RoutineSourceRules.Refusal.MEMBER_GUARDED, c.choice().refusal)
        c.addSource(TriggerKind.NFC, "tag-a")
        assertTrue(c.draft!!.sources.isEmpty())
    }

    @Test fun aLinkedDeviceThatCannotBeReadIsNotTakenOver() {
        link()
        env.answer = null
        val c = editor()
        assertTrue(c.choice().checking)
        c.addSource(TriggerKind.NFC, "tag-a")
        env.asked.single().second(DeviceRead.Offline)
        assertEquals(RoutineSourceRules.Refusal.CANNOT_CHECK, c.choice().refusal)
        assertTrue(c.draft!!.sources.isEmpty())
    }

    @Test fun savingWhileADeviceIsReadSaysWhy() {
        val c = filled()
        env.answer = null
        c.beginPick(null)
        c.picked(6, "Fan", false)
        c.save()
        assertEquals(EditorNotice.StillReading, c.notice)
        assertEquals(EditorStep.NONE, c.step)
    }

    @Test fun savingWhileATriggerIsCheckedSaysWhy() {
        val c = filled()
        link()
        env.answer = null
        c.save()
        assertEquals(EditorNotice.StillReading, c.notice)
        assertEquals(EditorStep.NONE, c.step)
        assertFalse(c.pointAtError)
    }

    @Test fun aFailedSavePointsAtTheErrorOnce() {
        val c = filled()
        link()
        env.answer = { DeviceRead.Offline }
        c.save()
        assertTrue(c.pointAtError)
        assertTrue(c.sourceRow().blocked)
        c.errorShown()
        assertFalse(c.pointAtError)
    }

    @Test fun aSensorCheckKeepsTheServerAndSaysWhy() {
        val routine = RoutineFixtures.routine("r1", "tag-a")
        env.store.save(routine.copy(checks = listOf(RoutineCheck.SensorRange(3, "Hall", "Temp", null, 20.0))))
        val c = editor("r1")
        c.draft!!.actions.forEach { c.removeAction(it.key) }
        assertNull(c.chooseServer())
        assertEquals(EditorNotice.SensorServerLocked, c.notice)
    }

    private fun addOf(device: DevicesInfo): RoutineEditorController {
        env.answer = { DeviceRead.Found(device, null) }
        return editor().also {
            it.beginPick(null)
            it.picked(5, "Device", false)
        }
    }

    @Test fun aNewActionStartsWithACommandItsTargetTakes() {
        val c = addOf(DeviceFixtures.sensor(type = "Thermostat", subType = "SetPoint", data = "20", idx = 5) { put("SetPoint", "20") })
        val action = c.draft!!.actions.single()
        assertEquals(RoutineCommand.SETPOINT, action.action.command)
        assertNull(action.action.value)
        assertEquals(action.key, c.open!!.key)
    }

    @Test fun actionsAndSensorChecksOfAMissingServerCanBeRemovedAndTheServerChanged() {
        val routine = RoutineFixtures.routine("r1", "tag-a")
        env.store.save(routine.copy(checks = listOf(RoutineCheck.SensorRange(3, "Hall", "Temp", null, 20.0))))
        env.serverThere = false
        val c = editor("r1")
        c.view()!!.actions.forEach { assertEquals(listOf(ActionOp.REMOVE), it.ops) }
        c.view()!!.actions.forEach { c.removeAction(it.key) }
        assertEquals(EditorNotice.Removed, c.notice)
        c.undo()
        assertEquals(routine.actions.size, c.view()!!.actions.size)
        c.view()!!.actions.forEach { c.removeAction(it.key) }
        c.view()!!.checks.forEach { c.removeCheck(it.key) }
        assertNotNull(c.chooseServer())
    }

    private fun thermostat(idx: Int) =
        DeviceFixtures.sensor(type = "Thermostat", subType = "SetPoint", data = "20", idx = idx) { put("SetPoint", "20") }

    /** The command dialog that follows is left without a choice. */
    private fun assertNotSaved(c: RoutineEditorController) {
        c.openShown()
        c.save()
        assertEquals(EditorStep.NONE, c.step)
        assertTrue(c.pointAtError)
        assertTrue(stored().isEmpty())
    }

    @Test fun aThermostatWhoseValueWasNeverChosenIsNotSaved() {
        val c = addOf(thermostat(5))
        c.addSource(TriggerKind.NFC, "tag-a")
        assertNotSaved(c)
        assertNotSaved(editor())
    }

    @Test fun aTargetReplacedByAThermostatDoesNotKeepOn() {
        val c = filled()
        env.answer = { DeviceRead.Found(thermostat(it), null) }
        assertTrue(c.beginPick(c.draft!!.actions.single().key))
        c.picked(6, "Heating", false)
        assertEquals(RoutineCommand.SETPOINT, c.draft!!.actions.single().action.command)
        assertNotSaved(c)
    }

    @Test fun aTriggerWithoutAServerIsNotTakenOverWhenThereAreSeveral() {
        env.state = TriggerServerState.UnscopedFollowsActive
        env.linked = 5 to false
        assertNull(editor().choice().refusal)
        env.servers = env.servers + EditorServer("s2", "Cabin")
        val c = editor(s = MapState())
        assertEquals(RoutineSourceRules.Refusal.FOLLOWS_ACTIVE, c.choice().refusal)
        c.addSource(TriggerKind.NFC, "tag-a")
        assertTrue(c.draft!!.sources.isEmpty())
    }

    @Test fun aSourceTheRoutineOwnsStaysUsableWithoutAServer() {
        env.store.save(RoutineFixtures.routine("r1", "tag-a"))
        env.state = TriggerServerState.UnscopedFollowsActive
        env.servers = env.servers + EditorServer("s2", "Cabin")
        val c = editor("r1")
        assertNull(c.sourceRow().note)
        c.removeSource(c.draft!!.sources.single().key)
        assertNull(c.choice().refusal)
    }

    /** An editor recreated after the process died: the draft is there, the device reads are not answered yet. */
    private fun recreatedWhileReading(): RoutineEditorController {
        filled()
        env.answer = null
        return editor()
    }

    private fun answer(device: DevicesInfo) = env.asked.toList().forEach { it.second(DeviceRead.Found(device, null)) }

    private fun RoutineEditorController.action() = draft!!.actions.single()

    @Test fun aCommandPickedWhileTheDeviceIsReadIsAppliedLater() {
        val c = recreatedWhileReading()
        c.commandPicked(c.action().key, RoutineCommand.OFF)
        c.save()
        assertEquals(EditorNotice.StillReading, c.notice)
        answer(DeviceFixtures.device(idx = 5, name = "Lamp"))
        assertEquals(RoutineCommand.OFF, c.action().action.command)
    }

    @Test fun aValueCommandPickedWhileTheDeviceIsReadOpensItsChoiceLater() {
        val c = recreatedWhileReading()
        c.commandPicked(c.action().key, RoutineCommand.LEVEL)
        assertNull(c.open)
        answer(DeviceFixtures.device(idx = 5, name = "Lamp", switchTypeVal = 7))
        assertEquals(OpenCommand(c.action().key, RoutineCommand.LEVEL), c.open)
    }

    @Test fun aColourIsPickedAndSurvivesTheProcess() {
        val lamp = DeviceFixtures.device(idx = 5, name = "Lamp", type = "Color Switch", subType = "RGBWW", switchTypeVal = 7)
        env.answer = { DeviceRead.Found(lamp, null) }
        val c = filled()
        val key = c.action().key
        c.commandPicked(key, RoutineCommand.COLOR)
        assertEquals(OpenCommand(key, RoutineCommand.COLOR), c.open)
        // the sheet answers, possibly before the device is read again
        env.answer = null
        val later = editor()
        later.setColor(key, "nonsense", 80)
        assertEquals(RoutineCommand.ON, later.action().action.command)
        later.setColor(key, "rgb:FF0000", 80)
        val action = editor().action().action
        assertEquals(Triple(RoutineCommand.COLOR, "rgb:FF0000", 80.0), Triple(action.command, action.color, action.value))
    }

    @Test fun aColourIsIgnoredForADeviceThatTakesNone() {
        val c = filled()
        c.setColor(c.action().key, "rgb:FF0000", 80)
        assertEquals(RoutineCommand.ON, c.action().action.command)
    }

    @Test fun aLevelPickedWhileTheDeviceIsReadIsAppliedLater() {
        val selector = DeviceFixtures.device(idx = 5, name = "Lamp", switchTypeVal = 18) {
            put("LevelNames", "Off|Low|High")
        }
        env.answer = { DeviceRead.Found(selector, null) }
        filled()
        env.answer = null
        val c = editor()
        c.levelPicked(c.action().key, 20)
        answer(selector)
        assertEquals(20.0, c.action().action.value!!, 0.0)
        assertEquals("High", c.action().action.levelName)
    }

    @Test fun theChosenServerIsTheOneThatWasShownWhenTheListChanged() {
        env.servers = listOf(EditorServer("s1", "Home"), EditorServer("s2", "Cabin"))
        val c = editor()
        assertNotNull(c.chooseServer())
        env.servers = listOf(EditorServer("s3", "Boat"), EditorServer("s2", "Cabin"), EditorServer("s1", "Home"))
        // a recreated editor has only the saved state
        val again = editor()
        again.setServer(1)
        assertEquals("s2", again.draft!!.serverId)
        env.servers = listOf(EditorServer("s1", "Home"))
        again.setServer(1)
        assertEquals(EditorNotice.ServerMissing, again.notice)
        assertEquals("s2", again.draft!!.serverId)
    }

    @Test fun theServerIsNotChangedWhileAPickIsStillRead() {
        env.servers = listOf(EditorServer("s1", "Home"), EditorServer("s2", "Cabin"))
        val c = editor()
        assertNotNull(c.chooseServer())
        env.answer = null
        c.beginPick(null)
        c.picked(5, "Lamp", false)
        assertNull(c.chooseServer())
        assertEquals(EditorNotice.ServerWaitsForDevice, c.notice)
        // also not after the process died, where the pick is read again on the draft's server
        val again = editor()
        again.setServer(1)
        assertEquals(EditorNotice.ServerWaitsForDevice, again.notice)
        assertEquals("s1", again.draft!!.serverId)
    }

    private fun protected(idx: Int) = DeviceFixtures.device(idx = idx, name = "Lamp") { put("Protected", true) }

    @Test fun aDeviceThatBecameProtectedIsSeenOnResumeAndNotSaved() {
        val c = filled()
        env.answer = { DeviceRead.Found(protected(it), null) }
        c.refresh()
        assertEquals(ActionNote.Refused(RoutineRefusal.PROTECTED), c.view()!!.actions.single().note)
        c.save()
        assertEquals(EditorStep.NONE, c.step)
        assertTrue(c.pointAtError)
        assertEquals(listOf(RoutineIssue.Problem.REFUSED_TARGET), c.view()!!.actions.single().issues)
        assertTrue(stored().isEmpty())
    }

    @Test fun aProtectedDeviceStaysRefusedWhenTheServerStopsAnswering() {
        val c = filled()
        env.answer = { DeviceRead.Found(protected(it), null) }
        c.refresh()
        env.answer = { DeviceRead.Offline }
        c.refresh()
        assertEquals(ActionNote.Refused(RoutineRefusal.PROTECTED), c.view()!!.actions.single().note)
        c.save()
        assertEquals(EditorStep.NONE, c.step)
        assertTrue(stored().isEmpty())
    }

    @Test fun aChoiceForARemovedRowDoesNotStayPendingAfterTheProcessDied() {
        val c = recreatedWhileReading()
        c.commandPicked(c.action().key, RoutineCommand.OFF)
        c.removeAction(c.action().key)
        val again = editor()
        assertNull(again.testRoutine())
        assertTrue(again.notice != EditorNotice.StillReading)
    }

    @Test fun savingWhileADeviceIsReadAgainSaysWhy() {
        val c = filled()
        env.answer = null
        c.refresh()
        assertNull(c.view()!!.actions.single().note)
        c.save()
        assertEquals(EditorNotice.StillReading, c.notice)
        answer(DeviceFixtures.device(idx = 5, name = "Lamp"))
        c.save()
        assertEquals(EditorStep.CLAIM, c.step)
    }

    @Test fun aDraftDroppedByReloadDoesNotComeBackAfterTheProcessDied() {
        editing()
        val id = stored().single().id
        val s = MapState()
        val c = editor(id, s)
        c.rename("Mine")
        env.store.save(stored().single().copy(name = "Elsewhere"))
        c.save()
        assertEquals(EditorStep.CHANGED, c.step)
        env.store.delete((env.store.list() as RoutineList.Ok).entries.single())
        c.reload()
        assertEquals(EditorClosed.GONE, c.closed)
        val again = editor(id, s)
        assertNull(again.draft)
        assertEquals(EditorClosed.GONE, again.closed)
    }

    private fun thermometer(idx: Int, name: String = "Outside", humidity: Boolean = false) =
        DeviceFixtures.sensor(data = "19.5 C", idx = idx) {
            put("Name", name)
            put("Temp", 19.5)
            if (humidity) put("Humidity", 60)
        }

    private fun sensorEditor(humidity: Boolean = false): RoutineEditorController {
        val c = filled()
        env.answer = { DeviceRead.Found(thermometer(it, humidity = humidity), null) }
        assertTrue(c.beginPick(null))
        c.sensorPicked(9, "Outside")
        return c
    }

    private fun RoutineEditorController.enter(step: CheckStep, text: String) {
        assertEquals(step, prompt!!.step)
        promptShown()
        answer(text)
    }

    private fun RoutineEditorController.answer(text: String, seq: Int = state.map["check_seq"]!!.toInt()) =
        valueEntered(seq, text)

    private fun RoutineEditorController.sensor() = draft!!.checks.map { it.check }.single() as RoutineCheck.SensorRange

    @Test fun aSensorCheckIsAddedWithACommaAndANegativeNumber() {
        val c = sensorEditor()
        assertEquals("°C", c.prompt!!.unit)
        assertEquals(19.5, c.prompt!!.current!!, 0.0)
        c.enter(CheckStep.MIN, "-2,5")
        c.enter(CheckStep.MAX, "15")
        assertTrue(c.draft!!.checks.isEmpty())
        assertEquals("2", c.prompt!!.prefill)
        c.enter(CheckStep.AGE, "2")
        assertEquals(RoutineCheck.SensorRange(9, "Outside", "Temp", -2.5, 15.0, 7200), c.sensor())
        assertEquals(19.5, c.view()!!.checks.single().current!!.value, 0.0)
    }

    @Test fun aMaximumBelowTheMinimumOrNoBoundIsAskedAgain() {
        val c = sensorEditor()
        c.enter(CheckStep.MIN, "abc")
        assertEquals(CheckInputError.NUMBER, c.prompt!!.error)
        c.enter(CheckStep.MIN, "15")
        c.enter(CheckStep.MAX, "5")
        assertEquals(CheckInputError.BOUNDS, c.prompt!!.error)
        // back to the minimum: it may be the wrong one, and both keep what was typed
        assertEquals("15", c.prompt!!.prefill)
        c.enter(CheckStep.MIN, "15")
        assertEquals("5", c.prompt!!.prefill)
        c.enter(CheckStep.MAX, "")
        c.enter(CheckStep.AGE, "0")
        assertEquals(CheckInputError.AGE, c.prompt!!.error)
        c.enter(CheckStep.AGE, "0,5")
        assertEquals(15.0, c.sensor().min!!, 0.0)
        assertNull(c.sensor().max)
        assertEquals(1800, c.sensor().maxAgeSeconds)

        c.startRange(c.view()!!.checks.single().key)
        c.enter(CheckStep.MIN, "")
        c.enter(CheckStep.MAX, "")
        assertEquals(CheckInputError.NO_BOUND, c.prompt!!.error)
        assertEquals(CheckStep.MIN, c.prompt!!.step)
        assertEquals(15.0, c.sensor().min!!, 0.0)
    }

    @Test fun aSensorWithSeveralValuesAsksWhichAndSurvivesTheProcess() {
        val c = sensorEditor(humidity = true)
        assertEquals(listOf("Temp", "Humidity"), c.fieldChoice)
        val again = editor()
        again.fieldPicked("Humidity")
        assertEquals("%", again.prompt!!.unit)
        again.enter(CheckStep.MIN, "40")
        val third = editor()
        third.answer("70")
        third.enter(CheckStep.AGE, "4")
        assertEquals(RoutineCheck.SensorRange(9, "Outside", "Humidity", 40.0, 70.0, 14400), third.sensor())
    }

    @Test fun aSensorPickThatWasNotAnsweredIsReadAgainAfterRecreation() {
        val c = filled()
        env.answer = null
        c.beginPick(null)
        c.sensorPicked(9, "Outside")
        c.clear()
        env.answer = { DeviceRead.Found(thermometer(it), null) }
        env.asked.last().second(DeviceRead.Offline)
        val again = editor()
        assertEquals(CheckStep.MIN, again.prompt!!.step)
        assertEquals(1, again.draft!!.actions.size)
    }

    @Test fun aSensorWithoutANumberIsNotAdded() {
        val c = filled()
        c.beginPick(null)
        c.sensorPicked(9, "Lamp")
        assertEquals(EditorNotice.NoSensorValue, c.notice)
        assertNull(c.prompt)
    }

    @Test fun anAnswerForARemovedSensorCheckChangesNothing() {
        val c = sensorEditor()
        c.enter(CheckStep.MIN, "1")
        c.enter(CheckStep.MAX, "2")
        c.enter(CheckStep.AGE, "2")
        val key = c.view()!!.checks.single().key
        c.startAge(key)
        c.removeCheck(key)
        c.answer("5")
        assertTrue(c.draft!!.checks.isEmpty())
    }

    @Test fun thereIsOneNightCheckWithOffsetsThatCanBeStored() {
        val c = filled()
        c.addNight()
        c.addNight()
        assertFalse(c.view()!!.canAddNight)
        val key = c.view()!!.checks.single().key
        c.startOffset(key, true)
        c.enter(CheckStep.NIGHT_START, "721")
        assertEquals(CheckInputError.OFFSET, c.prompt!!.error)
        c.enter(CheckStep.NIGHT_START, "-30")
        c.startOffset(key, false)
        c.enter(CheckStep.NIGHT_END, "+15")
        assertEquals(RoutineCheck.Night(-30, 15), c.draft!!.checks.single().check)
    }

    // ---- a late answer -------------------------------------------------------------------------------------------

    @Test fun nothingElseIsAskedWhileAPickedSensorIsRead() {
        val c = sensorEditor()
        c.enter(CheckStep.MIN, "1")
        c.enter(CheckStep.MAX, "2")
        c.enter(CheckStep.AGE, "2")
        c.addNight()
        val (sensor, night) = c.view()!!.checks.map { it.key }
        env.answer = null
        c.beginPick(null)
        c.sensorPicked(9, "Outside")
        for (ask in listOf({ c.startOffset(night, true) }, { c.startRange(sensor) }, { c.startAge(sensor) })) {
            c.noticeShown()
            ask()
            assertNull(c.prompt)
            assertEquals(EditorNotice.StillReading, c.notice)
        }
    }

    @Test fun anAnswerToAnOlderQuestionChangesNothing() {
        val c = filled()
        c.addNight()
        val key = c.view()!!.checks.single().key
        c.startOffset(key, true)
        val older = c.prompt!!.seq
        c.startOffset(key, false)
        c.answer("30", older)
        assertEquals(RoutineCheck.Night(), c.draft!!.checks.single().check)
        // the newer question is still open
        c.answer("15")
        assertEquals(RoutineCheck.Night(0, 15), c.draft!!.checks.single().check)
    }

    @Test fun theSensorStepsGoOnAfterTheProcessDiedBetweenThem() {
        val c = sensorEditor()
        c.enter(CheckStep.MIN, "1")
        val asked = c.prompt!!.seq
        c.clear()
        // the dialog is restored by the system and answers before the sensor is read again
        env.answer = null
        val again = editor()
        again.answer("25", asked)
        again.enter(CheckStep.AGE, "3")
        assertEquals(RoutineCheck.SensorRange(9, "Outside", "Temp", 1.0, 25.0, 10800), again.sensor())
    }

    @Test fun aSensorThatStoppedAnsweringShowsNoOldValue() {
        val c = sensorEditor()
        c.enter(CheckStep.MIN, "1")
        c.enter(CheckStep.MAX, "25")
        c.enter(CheckStep.AGE, "2")
        env.answer = { DeviceRead.Offline }
        c.refresh()
        val item = c.view()!!.checks.single()
        assertNull(item.current)
        assertEquals(ActionNote.NotChecked, item.note)
        c.startRange(item.key)
        assertNull(c.prompt!!.current)
        env.answer = { DeviceRead.Found(thermometer(it), null) }
        c.refresh()
        assertEquals(19.5, c.view()!!.checks.single().current!!.value, 0.0)
        assertNull(c.view()!!.checks.single().note)
    }

    @Test fun aStoredFieldWithoutANumberIsSaid() {
        val c = sensorEditor()
        c.enter(CheckStep.MIN, "1")
        c.enter(CheckStep.MAX, "25")
        c.enter(CheckStep.AGE, "2")
        env.answer = { DeviceRead.Found(DeviceFixtures.device(idx = it, name = "Outside"), null) }
        c.refresh()
        assertEquals(ActionNote.NoValue, c.view()!!.checks.single().note)
    }

    @Test fun nightOffsetsThatCanLeaveNoNightAreSaid() {
        val c = filled()
        c.addNight()
        val key = c.view()!!.checks.single().key
        c.startOffset(key, true)
        c.enter(CheckStep.NIGHT_START, "-200")
        assertNull(c.view()!!.checks.single().note)
        c.startOffset(key, false)
        c.enter(CheckStep.NIGHT_END, "220")
        assertEquals(ActionNote.LongOffsets, c.view()!!.checks.single().note)
        c.startOffset(key, true)
        c.enter(CheckStep.NIGHT_START, "-720")
        c.startOffset(key, false)
        c.enter(CheckStep.NIGHT_END, "720")
        c.save()
        assertEquals(listOf(RoutineIssue.Problem.NIGHT_NEVER), c.view()!!.checks.single().issues)
        assertNull(c.view()!!.checks.single().note)
        assertTrue(stored().isEmpty())
    }

    @Test fun aSwitchedOffTriggerOrKindIsSaid() {
        val c = filled()
        assertNull(c.view()!!.sources.single().off)
        env.enabled = false
        c.refresh()
        assertEquals(SourceOff.TRIGGER, c.view()!!.sources.single().off)
        env.kindsOn = false
        assertEquals(SourceOff.KIND, c.view()!!.sources.single().off)
    }

    @Test fun anUnknownRoutineIsClosed() {
        assertEquals(EditorClosed.GONE, editor("nothing").closed)
    }

    // ---- the triggers of the routine ------------------------------------------------------------------------------

    private fun RoutineEditorController.sourceNames() = view()!!.sources.map { it.name }

    @Test fun aMissingTriggerIsReplacedInItsPlace() {
        val c = filled()
        val key = c.view()!!.sources.single().key
        env.tags.remove("tag-a")
        c.refresh()
        assertEquals(SourceNote.Missing, c.view()!!.sources.single().note)
        // cancelled: nothing changes
        c.chooseSource(key)
        assertEquals(SourceNote.Missing, c.view()!!.sources.single().note)
        c.addSource(TriggerKind.NFC, "tag-b")
        assertEquals(listOf("tag-b"), c.sourceNames())
    }

    @Test
    fun aRoutineWithSchema2Fields_isNotOpened_andStaysAsStored() {
        val plain = nl.hnogames.domoticz.triggers.routine.RoutineFixtures.routine("s2")
        val routine = plain.copy(note = "n", actions = plain.actions.map { it.copy(exact = true, id = "a1") })
        assertEquals(RoutineWrite.OK, env.store.save(routine))
        val editor = editor("s2")
        assertEquals(EditorClosed.NEWER, editor.closed)
        assertNull(editor.draft)
        // nor may a draft made before it changed overwrite it
        val baseline = RoutineStore.baselineOf(routine)
        assertEquals(RoutineSave.Newer, env.store.saveEdited(plain, baseline))
        assertEquals(baseline, RoutineStore.baselineOf(stored().single()))
    }

    // ---- routines with starters of their own ---------------------------------------------------------------------

    private fun extra() = JsonObject().apply { addProperty("later", "x") }

    /** A converted routine: a starter of its own, an exact action and fields of a later version. */
    private fun converted(note: String? = null, source: String = "tag-z", on: Boolean = true): Routine {
        val plain = RoutineFixtures.routine("s2")
        val data = JsonObject().apply { addProperty("ssid", "Attic") }
        return plain.copy(
            triggers = listOf(
                RoutineTrigger(TriggerKind.NFC, source, TriggerEvent.FIRE, extra(), "Door tag", on, data),
            ),
            actions = plain.actions.map { it.copy(exact = true, id = "a1", extra = extra()) },
            extra = extra(), note = note,
        )
    }

    private fun own(routine: Routine, s: MapState = MapState()): RoutineEditorController {
        assertEquals(RoutineWrite.OK, env.store.save(routine))
        return editor(routine.id, s, true)
    }

    @Test fun anOwnStarterIsShownWithItsName_notAsAMissingTrigger() {
        val item = own(converted()).view()!!.sources.single()
        assertEquals("Door tag", item.name)
        assertNull(item.note)
    }

    @Test fun savingAnEditKeepsEverySchema2Field_alsoAfterARotation() {
        val routine = converted()
        val saved = MapState()
        own(routine, saved).rename("Mine")
        val c = editor(routine.id, saved, true)
        c.save()
        assertTrue(c.finished)
        assertEquals(routine.copy(name = "Mine"), stored().single())
    }

    @Test fun aRoutineOfTheActiveServerWithoutActions_isSavedAsItIs() {
        val routine = converted().copy(serverId = null, serverName = null, activeServer = true, actions = emptyList())
        val c = own(routine)
        c.rename("Mine")
        c.save()
        assertTrue(c.finished)
        assertEquals(routine.copy(name = "Mine"), stored().single())
    }

    @Test fun aStoredCodeStays_andIsNeitherInTheSavedStateNorInAString() {
        val routine = converted()
        val saved = MapState()
        assertEquals(RoutineWrite.OK, env.store.save(routine))
        assertEquals(RoutineWrite.OK, env.store.setCode(routine, routine.actions[0], "90817263"))
        val c = editor(routine.id, saved, true)
        c.rename("Mine")
        assertTrue((saved.map.values.joinToString() + c.draft + c.view()).none90817263())
        c.save()
        assertEquals(CodeLookup.Send("90817263"), env.store.code(stored().single(), stored().single().actions[0]))
    }

    private fun String.none90817263() = !contains("90817263")

    @Test fun aNoteIsShown_andClearedOnceTheStarterIsNoLongerShared() {
        assertEquals(RoutineWrite.OK, env.store.save(RoutineFixtures.routine("r1", "tag-a")))
        val c = own(converted("replaced_by:r1", "tag-a", on = false))
        assertEquals(RoutineReason("replaced_by", "Evening"), c.view()!!.reason)
        c.rename("Mine")
        c.save()
        assertEquals("replaced_by:r1", stored().first { it.id == "s2" }.note)
    }

    @Test fun aStoredGuardedConfirmation_holdsUntilAnotherKindOfStarterIsAdded() {
        env.answer = { DeviceRead.Found(DeviceFixtures.device(idx = it, switchTypeVal = 19), null) }
        val plain = converted()
        val routine = plain.copy(actions = plain.actions.map { it.copy(allowGuarded = true) })
        val c = own(routine)
        assertNull(c.view()!!.actions.single().note)
        c.rename("Mine")
        c.save()
        assertTrue(c.finished)

        val wifi = routine.copy(
            id = "s3", triggers = routine.triggers + routine.triggers[0].copy(
                kind = TriggerKind.WIFI, source = "home", event = TriggerEvent.CONNECT, enabled = false,
            ),
        )
        val state = MapState()
        own(wifi, state)
        val draft = RoutineDraftJson.read(state["draft"])!!
        state["draft"] = RoutineDraftJson.write(draft.copy(sources = draft.sources.map { it.copy(enabled = true) }))
        val e = editor("s3", state, true)
        e.save()
        assertFalse(e.finished)
        assertEquals(EditorStep.GUARD, e.step)
    }

    // ---- what a confirmation for a lock covers --------------------------------------------------------------------

    private fun lock(idx: Int) = DeviceRead.Found(DeviceFixtures.device(idx = idx, switchTypeVal = 19), null)

    /** A confirmed lock action behind one Wi-Fi starter. */
    private fun door(exact: Boolean = false, command: RoutineCommand = RoutineCommand.OFF): Routine {
        val plain = converted()
        return plain.copy(
            triggers = listOf(RoutineTrigger(TriggerKind.WIFI, "home", TriggerEvent.CONNECT, name = "Home")),
            actions = plain.actions.map { it.copy(command = command, exact = exact, allowGuarded = !exact) },
        )
    }

    /** The editor on [routine] after its draft was changed. */
    private fun changed(routine: Routine, change: (RoutineDraft) -> RoutineDraft): RoutineEditorController {
        val s = MapState()
        own(routine, s)
        s["draft"] = RoutineDraftJson.write(change(RoutineDraftJson.read(s["draft"])!!))
        return editor(routine.id, s, true)
    }

    private fun also(kind: TriggerKind, source: String, event: TriggerEvent): (RoutineDraft) -> RoutineDraft = { d ->
        d.copy(sources = d.sources + SourceRow(d.nextKey, kind, source, listOf(EventRow(event)), "More"), nextKey = d.nextKey + 1)
    }

    private fun assertNeedsConfirmation(c: RoutineEditorController) {
        val before = stored()
        c.save()
        assertFalse(c.finished)
        assertEquals(EditorStep.GUARD, c.step)
        c.keepEditing()
        assertEquals(before, stored())
        val item = c.view()!!.actions.single()
        assertEquals(ActionNote.NeedsConfirmation, item.note)
        assertFalse(RoutineIssue.Problem.REFUSED_TARGET in item.issues)
    }

    @Test fun aSecondStarterOfTheSameKindOrANewEventNeedsANewConfirmation() {
        env.answer = { lock(it) }
        for (change in listOf(
            also(TriggerKind.WIFI, "work", TriggerEvent.CONNECT),
            also(TriggerKind.WIFI, "home", TriggerEvent.DISCONNECT),
        )) assertNeedsConfirmation(changed(door(), change))
    }

    @Test fun anotherCommandDropsTheConfirmation() {
        env.answer = { lock(it) }
        val d = RoutineDraft.of(door())
        val key = d.actions.single().key
        val on = RoutineEditReducer.reduce(d, RoutineEdit.SetCommand(key, RoutineCommand.ON))
        assertFalse(on.actions.single().action.allowGuarded)
        val c = changed(door()) { RoutineEditReducer.reduce(it, RoutineEdit.SetCommand(it.actions.single().key, RoutineCommand.ON)) }
        c.save()
        assertFalse(c.finished)
        assertEquals(RoutineCommand.OFF, stored().single().actions.single().command)
    }

    @Test fun offlineNothingNewReachesAConfirmedTarget() {
        env.answer = { DeviceRead.Offline }
        for (routine in listOf(door(), door(exact = true, command = RoutineCommand.FOLLOW_TRIGGER))) {
            assertNeedsConfirmation(changed(routine, also(TriggerKind.WIFI, "work", TriggerEvent.CONNECT)))
        }
        assertNeedsConfirmation(changed(door()) {
            RoutineEditReducer.reduce(it, RoutineEdit.SetCommand(it.actions.single().key, RoutineCommand.ON))
        })
        val c = own(door().copy(id = "s4"))
        c.rename("Mine")
        c.save()
        assertTrue(c.finished)
    }

    @Test fun aConvertedExactLockCanBeRenamed_butGetsNoNewStarter() {
        env.answer = { lock(it) }
        val routine = door(exact = true, command = RoutineCommand.FOLLOW_TRIGGER)
        val c = own(routine)
        assertNull(c.view()!!.actions.single().note)
        c.rename("Mine")
        c.save()
        assertTrue(c.finished)
        assertNeedsConfirmation(changed(routine.copy(id = "s5"), also(TriggerKind.WIFI, "work", TriggerEvent.CONNECT)))
    }

    @Test fun overwritingChecksAgainstTheRoutineThatIsStoredNow() {
        env.answer = { lock(it) }
        val routine = door()
        val e = own(routine)
        e.rename("Mine")
        env.store.save(routine.copy(actions = routine.actions.map { it.copy(allowGuarded = false) }))
        e.save()
        assertEquals(EditorStep.CHANGED, e.step)
        e.overwrite()
        assertFalse(e.finished)
        assertFalse(stored().single().actions.single().allowGuarded)
    }

    @Test fun aConfirmationThatNoLongerHoldsIsDroppedFromATargetThatNeedsNone() {
        val c = changed(door(), also(TriggerKind.WIFI, "work", TriggerEvent.CONNECT))
        c.save()
        assertTrue(c.finished)
        assertFalse(stored().single().actions.single().allowGuarded)
    }

    // ---- the confirmation of a lock or protected device ------------------------------------------------------------

    private fun door(idx: Int, name: String = "Front door") = DeviceRead.Found(
        DeviceFixtures.device(idx = idx, name = name, switchTypeVal = 19, switchType = "Door Lock"), null,
    )

    /** A new routine with its own tag starter and a lock as action. */
    private fun newLock(): RoutineEditorController {
        env.answer = { door(it) }
        return editor(ownStarters = true).also {
            it.addSource(TriggerKind.NFC, "tag-a")
            assertTrue(it.beginPick(null))
            it.picked(5, "Front door", false)
        }
    }

    @Test fun aLockIsChosen_andSavedOnlyAfterAYes() {
        val c = newLock()
        c.save()
        assertEquals(EditorStep.GUARD, c.step)
        val summary = c.guardSummary()!!
        assertEquals(listOf("Front door"), summary.actions.map { it.name })
        assertEquals(listOf(GuardStarter(TriggerKind.NFC, "tag-a", TriggerEvent.FIRE)), summary.starters)
        c.keepEditing()
        assertTrue(stored().isEmpty())

        c.save()
        assertEquals(EditorStep.GUARD, c.step)
        c.confirmGuard()
        if (c.step == EditorStep.CLAIM) c.confirmClaim()
        assertTrue(c.finished)
        val routine = stored().single()
        assertTrue(routine.actions.single().allowGuarded)
        assertEquals(listOf("tag-a"), routine.triggers.map { it.source })
    }

    @Test fun withoutStartersOfItsOwn_aLockIsRefusedAsBefore() {
        env.answer = { door(it) }
        val c = editor()
        assertTrue(c.beginPick(null))
        c.picked(5, "Front door", false)
        assertTrue(c.view()!!.actions.isEmpty())
        assertEquals(EditorNotice.Refused(RoutineRefusal.LOCK), c.notice)
    }

    @Test fun anOpenQuestionIsNotAYesForANewEditor() {
        val s = MapState()
        env.answer = { door(it) }
        val c = editor(null, s, true)
        c.addSource(TriggerKind.NFC, "tag-a")
        c.beginPick(null)
        c.picked(5, "Front door", false)
        c.save()
        assertEquals(EditorStep.GUARD, c.step)

        val again = editor(null, s, true)
        assertEquals(EditorStep.NONE, again.step)
        again.confirmGuard()
        assertTrue(stored().isEmpty())
    }

    @Test fun aChangeAfterTheQuestionAsksAgain() {
        val c = newLock()
        c.save()
        c.setCommand(c.draft!!.actions.single().key, RoutineCommand.OFF)
        c.confirmGuard()
        assertEquals(EditorStep.GUARD, c.step)
        assertTrue(stored().isEmpty())
    }

    @Test fun removingOrChangingACheckAsksAgain_addingOneDoesNot() {
        env.answer = { door(it) }
        val plain = door()
        val checked = plain.copy(checks = listOf(RoutineCheck.TimeWindow(60, 120)))

        val changed = own(checked)
        changed.setTime(changed.draft!!.checks.single().key, false, 180)
        changed.save()
        assertEquals(EditorStep.GUARD, changed.step)

        val removed = own(checked.copy(id = "s6"))
        removed.removeCheck(removed.draft!!.checks.single().key)
        removed.save()
        assertEquals(EditorStep.GUARD, removed.step)

        val added = own(plain.copy(id = "s7"))
        added.addWindow()
        added.save()
        assertEquals(EditorStep.NONE, added.step)
        assertTrue(added.finished)
    }

    @Test fun aVoicePhraseAloneCannotStartALock() {
        env.answer = { door(it) }
        val c = editor(ownStarters = true)
        c.starterCaptured(TriggerKind.SPEECH, voice("open up", "Open"))
        c.beginPick(null)
        c.picked(5, "Front door", false)
        c.save()
        assertEquals(EditorStep.NONE, c.step)
        assertTrue(RoutineIssue.Problem.VOICE_ONLY_LOCK in c.view()!!.actions.single().issues)
        assertTrue(stored().isEmpty())

        c.addSource(TriggerKind.NFC, "tag-a")
        c.save()
        assertEquals(EditorStep.GUARD, c.step)
    }

    @Test fun aYesForOnlyAVoiceStarterIsExplained() {
        fun summary(vararg kinds: TriggerKind) =
            GuardSummary(emptyList(), kinds.map { GuardStarter(it, "x", TriggerEvent.FIRE) })
        assertTrue(summary(TriggerKind.SPEECH).voiceOnly)
        assertFalse(summary(TriggerKind.SPEECH, TriggerKind.NFC).voiceOnly)
        assertFalse(summary().voiceOnly)
    }

    @Test fun aRoutineForALockIsNotTested() {
        val c = newLock()
        assertNull(c.testRoutine())
        assertEquals(EditorNotice.NoTest, c.notice)
    }

    // ---- the code of a protected device ----------------------------------------------------------------------------

    private fun safe(idx: Int) = DeviceRead.Found(
        DeviceFixtures.device(idx = idx, name = "Safe") { put("Protected", true) }, null,
    )

    /** A new routine for a protected device, and the state it is kept in. */
    private fun newSafe(s: MapState = MapState()): RoutineEditorController {
        env.answer = { safe(it) }
        return editor(null, s, true).also {
            it.addSource(TriggerKind.NFC, "tag-a")
            assertTrue(it.beginPick(null))
            it.picked(5, "Safe", false)
        }
    }

    private fun RoutineEditorController.code(code: String?) = setCode(draft!!.actions.single().key, code)

    private fun RoutineEditorController.status() = view()!!.actions.single().code

    private fun RoutineEditorController.saveAndAllow() {
        save()
        if (step == EditorStep.GUARD) confirmGuard()
        if (step == EditorStep.CLAIM) confirmClaim()
    }

    private fun codes() = env.prefs.map["routine_codes"].orEmpty()

    @Test fun aCodeIsStoredWithTheRoutine_andKeptOutOfTheDraftAndState() {
        val s = MapState()
        val c = newSafe(s)
        assertEquals(CodeStatus.NONE, c.status())
        c.code("90817263")
        assertEquals(CodeStatus.ENTERED, c.status())
        assertTrue(codes().isEmpty())
        assertTrue(s.map.values.all { it.orEmpty().none90817263() })
        assertTrue(RoutineDraftJson.write(c.draft!!).none90817263())
        assertTrue(c.draft.toString().none90817263())
        assertTrue(c.view().toString().none90817263())

        c.saveAndAllow()
        assertTrue(c.finished)
        assertTrue("90817263" in codes())
        assertTrue(stored().single().toString().none90817263())

        val again = editor(stored().single().id, MapState(), true)
        assertEquals(CodeStatus.SAVED, again.status())
        again.code("1111")
        again.saveAndAllow()
        assertTrue("1111" in codes() && codes().none90817263())

        val removing = editor(stored().single().id, MapState(), true)
        removing.code(null)
        assertEquals(CodeStatus.REMOVING, removing.status())
        assertTrue("1111" in codes())
        removing.save()
        assertTrue(removing.finished)
        assertFalse("1111" in codes())
    }

    @Test fun aCodeChangeLostWithTheProcess_isAskedForAgain() {
        val c = newSafe()
        c.code("90817263")
        c.saveAndAllow()
        val id = stored().single().id

        for (change in listOf("1111", null)) {
            val s = MapState()
            editor(id, s, true).code(change)
            assertTrue(s.map.values.all { it.orEmpty().none90817263() && "1111" !in it.orEmpty() })
            val back = editor(id, s, true)
            assertEquals(CodeStatus.LOST, back.status())
            assertTrue(back.unsaved)
            back.save()
            assertEquals(EditorStep.CODE_LOST, back.step)
            assertEquals(listOf("Safe"), back.lostCodeNames())
            assertFalse(back.finished)
            back.keepEditing()
            // entered again, there is nothing to ask
            back.code("2222")
            assertEquals(CodeStatus.ENTERED, back.status())
            assertTrue(back.lostCodeNames().isEmpty())
        }
    }

    @Test fun aLostCodeChangeCanBeSavedWithoutAfterAYes() {
        val s = MapState()
        newSafe(s).code("90817263")
        val back = editor(null, s, true)
        assertEquals(CodeStatus.LOST, back.status())
        back.save()
        back.confirmCodeLost()
        if (back.step == EditorStep.GUARD) back.confirmGuard()
        if (back.step == EditorStep.CLAIM) back.confirmClaim()
        assertTrue(back.finished)
        assertTrue(codes().none90817263())
    }

    @Test fun aSavedCodeForAnotherServerThanTheActiveOneSaysWhich() {
        val c = newSafe()
        c.code("90817263")
        c.saveAndAllow()
        val routine = stored().single().copy(serverId = null, serverName = null, activeServer = true)
        assertEquals(RoutineWrite.OK, env.store.save(routine))
        assertEquals(RoutineWrite.OK, env.store.setCode(routine, routine.actions[0], "90817263", "s2", "Cabin"))
        val other = editor(routine.id, MapState(), true)
        assertEquals(CodeStatus.SAVED, other.status())
        assertEquals("Cabin", other.view()!!.actions.single().codeServer)

        env.store.setCode(routine, routine.actions[0], "90817263", "s1", "Home")
        assertNull(editor(routine.id, MapState(), true).view()!!.actions.single().codeServer)
    }

    @Test fun aCancelledOrFailedSaveStoresNoCode() {
        val c = newSafe()
        c.code("90817263")
        c.back()
        assertEquals(EditorStep.DISCARD, c.step)
        c.keepEditing()
        c.save()
        c.confirmGuard()
        env.prefs.fail = true
        c.confirmClaim()
        assertFalse(c.finished)
        assertTrue(codes().isEmpty())
        assertEquals(CodeStatus.ENTERED, c.status())
        c.discard()
        env.prefs.fail = false
        assertTrue(codes().isEmpty())
    }

    @Test fun anotherDeviceDropsTheTypedAndTheStoredCode() {
        val c = newSafe()
        c.code("90817263")
        c.beginPick(c.draft!!.actions.single().key)
        c.picked(6, "Safe", false)
        assertEquals(CodeStatus.NONE, c.status())
        c.saveAndAllow()
        assertTrue(codes().none90817263())

        val d = editor(stored().single().id, MapState(), true)
        d.code("2222")
        d.saveAndAllow()
        val e = editor(stored().single().id, MapState(), true)
        e.beginPick(e.draft!!.actions.single().key)
        e.picked(7, "Safe", false)
        e.saveAndAllow()
        assertTrue(e.finished)
        assertFalse("2222" in codes())
    }

    @Test fun aCodeOfAnotherServerIsNotKept() {
        val c = newSafe()
        c.code("90817263")
        val draft = c.draft!!
        val key = draft.actions.single().key
        c.removeAction(key)
        env.servers = listOf(EditorServer("s1", "Home"), EditorServer("s2", "Cabin"))
        assertNotNull(c.chooseServer())
        c.setServer(1)
        c.undo()
        assertTrue(c.draft!!.actions.isEmpty())
        c.beginPick(null)
        c.picked(5, "Safe", false)
        assertEquals(CodeStatus.NONE, c.status())
    }

    @Test fun withoutStartersOfItsOwnThereIsNoCode() {
        val c = filled()
        c.code("90817263")
        assertNull(c.status())
        c.save()
        c.confirmClaim()
        assertTrue(codes().isEmpty())
    }

    // ---- starters of the routine's own -----------------------------------------------------------------------------

    private fun tag(id: String, name: String = "Door") = NFCInfo().also {
        it.id = id
        it.name = name
    }

    private fun voice(phrase: String, name: String) = SpeechInfo().also {
        it.id = phrase
        it.name = name
    }

    private fun starterEditor(s: MapState = state) = editor(null, s, true)

    private fun sources(s: MapState = state) = RoutineDraftJson.read(s["draft"])!!.sources

    private fun otherRoutine(vararg triggers: RoutineTrigger) {
        val other = RoutineFixtures.routine("other").copy(name = "Other", triggers = triggers.toList())
        assertEquals(RoutineWrite.OK, env.store.save(other))
    }

    @Test fun aCapturedEntryOfEveryKindBecomesAStarterInTheDraft() {
        val entries = listOf<Pair<TriggerKind, Any>>(
            TriggerKind.NFC to tag("t1"),
            TriggerKind.QR to QRCodeInfo().also { it.id = "ab12"; it.name = "Code" },
            TriggerKind.WIFI to WifiInfo().also { it.ssid = "Attic"; it.name = "Wifi" },
            TriggerKind.BLUETOOTH to BluetoothInfo().also { it.id = "AA:BB:CC:DD:EE:FF"; it.name = "Car" },
            TriggerKind.BEACON to BeaconInfo().also { it.id = "uuid"; it.name = "Desk"; it.major = 1; it.minor = 2 },
            TriggerKind.GEOFENCE to LocationInfo(7, "Home", LatLng(52.0, 5.0), 100),
            TriggerKind.SPEECH to voice("movie time", "Movie"),
        )
        val c = starterEditor()
        entries.forEach { (kind, entry) -> c.starterCaptured(kind, entry) }
        assertEquals(entries.map { it.first }, sources().map { it.kind })
        assertTrue(sources().all { it.isOwn && it.enabled && it.events.size == 1 })
        assertTrue(c.view()!!.sources.all { it.own && it.name != null && it.note == null })
    }

    @Test fun offersStartersOfOtherRoutines() {
        env.tags.clear()
        otherRoutine(RoutineTrigger(TriggerKind.QR, "ab12", TriggerEvent.FIRE, name = "Code", data = JsonObject()))
        val c = starterEditor()
        assertEquals(listOf("Code"), c.sourceChoices().map { it.name })
        c.addSource(TriggerKind.QR, "ab12")
        assertEquals(listOf("ab12"), sources().map { it.source })
        assertTrue(sources().single().isOwn)
        assertTrue(c.sourceChoices().isEmpty())
    }

    @Test fun codeBoundToActiveServer() {
        val c = newSafe()
        c.code("90817263")
        c.saveAndAllow()
        assertTrue(c.finished)
        assertTrue(codes().contains("\"s1\""))
    }

    @Test fun capturedScanOnce() {
        val c = starterEditor()
        c.captureScanned(TriggerKind.QR, "ab12")
        assertEquals(listOf("ab12"), sources().map { it.source })
        c.removeSource(sources().single().key)
        c.captureScanned(TriggerKind.QR, "ab12")
        // nor after the screen is made again
        starterEditor().captureScanned(TriggerKind.QR, "ab12")
        assertTrue(sources().isEmpty())
    }

    @Test fun aSavedRoutineNamesTheMastersItNeeds() {
        val c = starterEditor()
        c.captureScanned(TriggerKind.NFC, "04a1b2")
        assertTrue(c.startKinds.isEmpty())
        assertTrue(c.beginPick(null))
        c.picked(5, "Lamp", false)
        c.saveAndAllow()
        assertTrue(c.finished)
        assertEquals(listOf(TriggerKind.NFC), c.startKinds)
    }

    @Test fun aRoutineThatWasOffWhenOpenedAndIsOnByNowNamesItsMasters() {
        val first = starterEditor()
        first.captureScanned(TriggerKind.NFC, "04a1b2")
        assertTrue(first.beginPick(null))
        first.picked(5, "Lamp", false)
        first.saveAndAllow()
        val id = stored().single().id
        assertEquals(RoutineWrite.OK, env.store.setEnabled(id, false))
        val c = editor(id, MapState(), true)
        // the switch of the hub, while the editor is open
        assertEquals(RoutineWrite.OK, env.store.setEnabled(id, true))
        c.rename("Mine")
        c.saveAndAllow()
        assertTrue(c.finished)
        assertEquals(listOf(TriggerKind.NFC), c.startKinds)
    }

    @Test fun switchingRoutinesOnAsksForTheMastersThatAreOff() {
        fun on(id: String, enabled: Boolean = true) = RoutineFixtures.routine(id).copy(enabled = enabled)
        val off = RoutineMasterPlan.switchedOn(setOf("a"), listOf(on("a"), on("b"), on("c", false))) { false }
        assertEquals(listOf(TriggerKind.NFC), off.off)
        assertEquals(1, off.others)
        assertTrue(RoutineMasterPlan.switchedOn(setOf("a"), listOf(on("a"))) { true }.off.isEmpty())
        assertTrue(RoutineMasterPlan.switchedOn(setOf("c"), listOf(on("c", false))) { false }.off.isEmpty())
    }

    @Test fun aRenameLeavesAMasterThatWasSwitchedOffAlone() {
        val first = starterEditor()
        first.captureScanned(TriggerKind.NFC, "04a1b2")
        assertTrue(first.beginPick(null))
        first.picked(5, "Lamp", false)
        first.saveAndAllow()
        val again = editor(stored().single().id, MapState(), true)
        again.rename("Another name")
        again.saveAndAllow()
        assertTrue(again.finished)
        assertTrue(again.startKinds.isEmpty())
        val plan = again.masterPlan { false }
        assertTrue(plan.turnOn.isEmpty() && plan.ask.isEmpty())
    }

    @Test fun aNewStarterAsksWhenItsMasterHoldsOtherRoutinesBack() {
        otherRoutine(RoutineTrigger(TriggerKind.NFC, "other-tag", TriggerEvent.FIRE, name = "Door"))
        val c = starterEditor()
        c.captureScanned(TriggerKind.NFC, "04a1b2")
        assertTrue(c.beginPick(null))
        c.picked(5, "Lamp", false)
        c.saveAndAllow()
        val plan = c.masterPlan { false }
        assertEquals(listOf(TriggerKind.NFC), plan.ask)
        assertEquals(1, plan.others)
        assertTrue(plan.turnOn.isEmpty())
        assertTrue(c.masterPlan { true }.ask.isEmpty())
    }

    @Test fun nothingIsCapturedWhenTheStartersAreNotTheRoutinesOwn() {
        val c = editor()
        c.starterCaptured(TriggerKind.NFC, tag("t1"))
        assertTrue(c.view()!!.sources.isEmpty())
        assertFalse(c.unsaved)
    }

    @Test fun aStarterTheRoutineHasAlreadyIsToldNotAddedAgain() {
        val c = starterEditor()
        c.starterCaptured(TriggerKind.NFC, tag("t1"))
        val before = sources()
        c.starterCaptured(TriggerKind.NFC, tag("t1"))
        assertEquals(EditorNotice.StarterTwice, c.notice)
        assertEquals(before, sources())
    }

    @Test fun aCapturedEntryWithoutAnIdIsExplained() {
        val c = starterEditor()
        c.starterCaptured(TriggerKind.NFC, NFCInfo())
        assertEquals(EditorNotice.SourceRefused(RoutineSourceRules.Refusal.NO_ID), c.notice)
        assertTrue(sources().isEmpty())
    }

    // ---- changing a starter ----------------------------------------------------------------------------------------

    private fun wifi(ssid: String, name: String = "Net") = WifiInfo().also { it.ssid = ssid; it.name = name }

    private fun beacon(uuid: String, name: String = "Desk") = BeaconInfo().also { it.id = uuid; it.name = name; it.major = 1 }

    private fun place(radius: Int, lat: Double = 52.0, name: String = "Home") = LocationInfo(0, name, LatLng(lat, 5.0), radius)

    private fun RoutineEditorController.change(kind: TriggerKind, entry: Any, at: Int = 0) {
        assertNotNull(changeStarter(view()!!.sources[at].key))
        starterCaptured(kind, entry)
    }

    @Test fun aChangedStarterKeepsItsPlaceEventsSwitchAndUnknownFields() {
        val extra = JsonObject().apply { addProperty("later", 1) }
        val starter = RoutineTrigger(
            TriggerKind.WIFI, "home", TriggerEvent.DISCONNECT, extra, "Mine", false,
            JsonObject().apply { addProperty("ssid", "home"); addProperty("kept", "yes") },
        )
        val tagged = RoutineTrigger(TriggerKind.NFC, "t1", TriggerEvent.FIRE, name = "Door", data = JsonObject())
        val c = own(converted().copy(triggers = listOf(starter, tagged)))
        c.rename("Unsaved")
        c.change(TriggerKind.WIFI, wifi("work", "Mine"))
        c.save()
        if (c.step == EditorStep.CLAIM) c.confirmClaim()
        assertTrue(c.finished)
        val saved = stored().single()
        assertEquals("Unsaved", saved.name)
        assertEquals(listOf("work", "t1"), saved.triggers.map { it.source })
        val changed = saved.triggers.first()
        assertEquals(listOf("Mine", false, TriggerEvent.DISCONNECT), listOf(changed.name, changed.enabled, changed.event))
        assertEquals(extra, changed.extra)
        assertEquals("work", changed.data!!.get("ssid").asString)
        assertEquals("yes", changed.data!!.get("kept").asString)
    }

    @Test fun theSameTriggerChangesNothing() {
        val c = own(door())
        c.change(TriggerKind.WIFI, wifi("home", "Home"))
        assertFalse(c.unsaved)
    }

    @Test fun aChangedSourceIsConfirmedAgain() {
        env.answer = { door(it) }
        val c = own(door())
        c.change(TriggerKind.WIFI, wifi("work", "Home"))
        assertNeedsConfirmation(c)
    }

    @Test fun theChangeOutlivesTheProcess_andAGoneStarterIsLeftAlone() {
        val s = MapState()
        val c = own(door(), s)
        c.changeStarter(c.view()!!.sources.single().key)
        val again = editor(stored().single().id, s, true)
        again.starterCaptured(TriggerKind.WIFI, wifi("work"))
        assertEquals(listOf("work"), sources(s).map { it.source })
        again.changeStarter(sources(s).single().key)
        again.removeSource(sources(s).single().key)
        again.starterCaptured(TriggerKind.WIFI, wifi("attic"))
        assertTrue(sources(s).isEmpty())
    }

    @Test fun aTriggerTheRoutineHasAlreadyIsNotTakenTwice() {
        val c = starterEditor()
        c.starterCaptured(TriggerKind.WIFI, wifi("home"))
        c.starterCaptured(TriggerKind.WIFI, wifi("work"))
        c.change(TriggerKind.WIFI, wifi("work"))
        assertEquals(EditorNotice.StarterTwice, c.notice)
        assertEquals(listOf("home", "work"), sources().map { it.source })
    }

    @Test fun aChangedPhraseMayNotBeTaken_butItsOwnDoesNotCount() {
        otherRoutine(RoutineTrigger(TriggerKind.SPEECH, "open up", TriggerEvent.FIRE, name = "Open", data = JsonObject()))
        val c = starterEditor()
        c.starterCaptured(TriggerKind.SPEECH, voice("movie time", "Movie"))
        c.change(TriggerKind.SPEECH, voice("open up", "Movie"))
        assertEquals(EditorNotice.PhraseTaken("Other"), c.notice)
        assertEquals("movie time", sources().single().source)
        c.change(TriggerKind.SPEECH, voice("film time", "Movie"))
        assertEquals("film time", sources().single().data!!.get("phrase").asString)
    }

    /** What a save of [c] leaves of the remembered "inside" of the place with id [id]. */
    private fun savedWithEffects(c: RoutineEditorController, id: Int): Map<Int, GeofenceTransitionRule.State> {
        val states = HashMap(mapOf(id to GeofenceTransitionRule.State.INSIDE))
        env.effects = RoutineSideEffects(
            true, { emptyList() }, {}, { RoutineRegistrations.placeEntries(env.store.list()) }, {},
            { ids -> ids.forEach { states.remove(it) } },
        )
        c.save()
        if (c.step == EditorStep.CLAIM) c.confirmClaim()
        assertTrue(c.finished)
        return states
    }

    private fun placeRoutine(): RoutineTrigger {
        val c = starterEditor()
        c.starterCaptured(TriggerKind.GEOFENCE, place(100))
        val row = sources().single()
        return RoutineTrigger(TriggerKind.GEOFENCE, row.source, TriggerEvent.ENTER, name = row.name, data = row.data)
    }

    @Test fun aMovedPlaceForgetsWhereThePhoneWas() {
        val starter = placeRoutine()
        val c = own(converted().copy(triggers = listOf(starter)))
        c.change(TriggerKind.GEOFENCE, place(300))
        val id = starter.source.toInt()
        val states = savedWithEffects(c, id)
        assertEquals(starter.source, stored().single().triggers.single().source)
        // an unknown state never fires, whatever is reported first
        assertNull(states[id])
        assertFalse(GeofenceTransitionRule.decide(states[id], GeofenceTransitionRule.Transition.EXIT).fire)
    }

    @Test fun aMovedPlaceThatAnotherRoutineHasGetsAnIdOfItsOwn() {
        val starter = placeRoutine()
        otherRoutine(starter)
        val c = own(converted().copy(triggers = listOf(starter)))
        c.change(TriggerKind.GEOFENCE, place(100, lat = 53.0))
        val states = savedWithEffects(c, starter.source.toInt())
        val saved = stored().first { it.id != "other" }.triggers.single()
        assertNotEquals(starter.source, saved.source)
        assertEquals(53.0, saved.data!!.get("latitude").asDouble, 0.0)
        // the other routine's place is as it was, and so is what is known of it
        assertEquals(GeofenceTransitionRule.State.INSIDE, states[starter.source.toInt()])
        assertNull(states[saved.source.toInt()])
    }

    @Test fun aChangedBeaconKeepsItsRegionUnlessAnotherBeaconHasIt() {
        val c = starterEditor()
        c.starterCaptured(TriggerKind.BEACON, beacon("aa"))
        c.change(TriggerKind.BEACON, beacon("bb"))
        assertEquals("Desk", sources().single().data!!.get("region").asString)
        otherRoutine(
            RoutineTrigger(
                TriggerKind.BEACON, sources().single().source, TriggerEvent.ENTER, name = "Desk",
                data = sources().single().data,
            ),
        )
        c.change(TriggerKind.BEACON, beacon("cc"))
        assertEquals("Desk 2", sources().single().data!!.get("region").asString)
    }

    @Test fun onlyANameTheFlowMadeFollowsTheNewChoice() {
        assertTrue(StarterChange.generated("Home", listOf("Home")))
        assertTrue(StarterChange.generated("Home 2", listOf("Home")))
        assertFalse(StarterChange.generated("Home base", listOf("Home")))
        assertFalse(StarterChange.generated("", listOf("")))
    }

    @Test fun aMissingTriggerIsReplacedByANewOne() {
        val c = own(converted().copy(triggers = listOf(RoutineTrigger(TriggerKind.NFC, "tag-a", TriggerEvent.FIRE))))
        env.tags.remove("tag-a")
        c.refresh()
        c.chooseSource(c.view()!!.sources.single().key)
        c.starterCaptured(TriggerKind.NFC, tag("t1"))
        assertEquals(listOf("Door"), c.view()!!.sources.map { it.name })
    }

    @Test fun aCancelledReplaceDoesNotMakeTheNextCaptureReplace() {
        val c = starterEditor()
        c.starterCaptured(TriggerKind.WIFI, WifiInfo().also { it.ssid = "Attic"; it.name = "Wifi" })
        // a capture that is cancelled reports nothing back; the next one is started as an addition
        c.chooseSource(sources().single().key)
        c.chooseSource(null)
        c.starterCaptured(TriggerKind.NFC, tag("t1"))
        assertEquals(listOf(TriggerKind.WIFI, TriggerKind.NFC), sources().map { it.kind })
    }

    private fun lamp(idx: Int) = DeviceRead.Found(DeviceFixtures.device(idx = idx, name = "Lamp"), null)

    /** A converted routine as a trigger left it: exact, repeating its starter. */
    private fun converted1(): Routine = door(exact = true, command = RoutineCommand.FOLLOW_TRIGGER)

    @Test fun aStarterAddedToAnUnguardedExactTargetDropsExact() {
        env.answer = { lamp(it) }
        val routine = converted1()
        val c = changed(routine, also(TriggerKind.WIFI, "work", TriggerEvent.CONNECT))
        c.save()
        if (c.step == EditorStep.CLAIM) c.confirmClaim()
        assertTrue(c.finished)
        assertFalse(stored().single().actions.single().exact)
    }

    @Test fun aRenameKeepsExact() {
        env.answer = { lamp(it) }
        val c = own(converted1())
        c.rename("Mine")
        c.save()
        assertTrue(stored().single().actions.single().exact)
    }

    @Test fun overwritingOfflineDoesNotBringBackARevokedConfirmation() {
        env.answer = { DeviceRead.Offline }
        for (routine in listOf(door(), converted1().copy(id = "s9"))) {
            val e = own(routine)
            e.rename("Mine")
            env.store.save(routine.copy(actions = routine.actions.map { it.copy(allowGuarded = false, exact = false) }))
            e.save()
            assertEquals(EditorStep.CHANGED, e.step)
            e.overwrite()
            val action = stored().first { it.id == routine.id }.actions.single()
            assertFalse(action.allowGuarded)
            assertFalse(action.exact)
        }
    }

    @Test fun anUnreadDeviceIsNotCalledALock() {
        env.answer = { DeviceRead.Offline }
        val c = changed(converted1(), also(TriggerKind.WIFI, "work", TriggerEvent.CONNECT))
        assertTrue(c.view()!!.actions.single().unread)
        c.save()
        assertEquals(EditorStep.GUARD, c.step)
        assertTrue(c.guardSummary()!!.allUnread)
    }

    @Test fun renamingAVoiceStarterMovesItsAlias_andRefusesATakenOne() {
        otherRoutine(RoutineTrigger(TriggerKind.SPEECH, "good night", TriggerEvent.FIRE, name = "good night"))
        val c = starterEditor()
        c.starterCaptured(TriggerKind.SPEECH, voice("movie time", "Cinema"))
        val key = sources().single().key
        c.renameStarter(key, "Film")
        assertEquals("Film", sources().single().data!!.get("alias").asString)
        assertEquals("movie time", sources().single().data!!.get("phrase").asString)
        c.renameStarter(key, "Good Night")
        assertEquals(EditorNotice.PhraseTaken("Other"), c.notice)
        assertEquals("Film", sources().single().name)
    }

    @Test fun aCapturedStarterSurvivesTheEditorBeingMadeAgain_andIsSaved() {
        starterEditor().starterCaptured(TriggerKind.WIFI, WifiInfo().also { it.ssid = "Attic"; it.name = "Wifi" })
        val c = starterEditor()
        c.setEvents(sources().single().key, setOf(TriggerEvent.CONNECT, TriggerEvent.DISCONNECT))
        assertTrue(c.beginPick(null))
        c.picked(5, "Lamp", false)
        c.save()
        if (c.step == EditorStep.CLAIM) c.confirmClaim()
        assertTrue(c.finished)
        val triggers = stored().single().triggers
        assertEquals(listOf(TriggerEvent.CONNECT, TriggerEvent.DISCONNECT), triggers.map { it.event })
        assertEquals("Attic", triggers.first().data!!.get("ssid").asString)
    }

    @Test fun theLastEventOfAStarterStays() {
        val c = starterEditor()
        c.starterCaptured(TriggerKind.WIFI, WifiInfo().also { it.ssid = "Attic"; it.name = "Wifi" })
        c.setEvents(sources().single().key, emptySet())
        assertEquals(listOf(TriggerEvent.CONNECT), sources().single().events.map { it.event })
    }

    @Test fun aStarterCanBeSwitchedOffRenamedAndRemoved() {
        val c = starterEditor()
        c.starterCaptured(TriggerKind.BEACON, BeaconInfo().also { it.id = "uuid"; it.name = "Desk" })
        val key = sources().single().key
        c.setStarterEnabled(key, false)
        c.renameStarter(key, "Office")
        val row = sources().single()
        assertFalse(row.enabled)
        assertEquals("Office", row.name)
        // the beacon is still known by the region it was added with
        assertEquals("Desk", row.data!!.get("region").asString)
        c.removeSource(key)
        assertTrue(sources().isEmpty())
    }

    @Test fun pickingAStoredTriggerCopiesItsIdAndName() {
        val c = starterEditor()
        c.addSource(TriggerKind.NFC, "tag-a")
        val row = sources().single()
        assertEquals("tag-a", row.source)
        assertEquals("tag-a", row.name)
        assertTrue(row.isOwn)
    }

    @Test fun aStarterOfAnotherRoutineIsCopiedAndSaysWhoElseUsesIt() {
        otherRoutine(RoutineTrigger(TriggerKind.NFC, "tag-a", TriggerEvent.FIRE, name = "Front door"))
        val c = starterEditor()
        val choice = c.sourceChoices().first { it.source == "tag-a" }
        assertNull(choice.refusal)
        assertEquals(listOf("Other"), choice.alsoUsedBy)
        c.addSource(TriggerKind.NFC, "tag-a")
        assertEquals("Front door", sources().single().name)
        assertEquals(listOf("Other"), c.view()!!.sources.single().alsoUsedBy)
    }

    @Test fun aHeldTriggerStaysRefusedWithoutOwnStarters() {
        otherRoutine(RoutineTrigger(TriggerKind.NFC, "tag-a", TriggerEvent.FIRE))
        assertEquals(
            RoutineSourceRules.Refusal.USED, editor().sourceChoices().first { it.source == "tag-a" }.refusal,
        )
    }

    @Test fun aPhraseOfAnotherRoutineIsRefusedByName() {
        val data = JsonObject().apply {
            addProperty("phrase", "movie time")
            addProperty("alias", "Cinema")
        }
        otherRoutine(RoutineTrigger(TriggerKind.SPEECH, "movie time", TriggerEvent.FIRE, name = "Cinema", data = data))
        val c = starterEditor()
        c.starterCaptured(TriggerKind.SPEECH, voice("Movie Time", "Film"))
        assertEquals(EditorNotice.PhraseTaken("Other"), c.notice)
        c.starterCaptured(TriggerKind.SPEECH, voice("lights out", "cinema"))
        assertEquals(EditorNotice.PhraseTaken("Other"), c.notice)
        assertTrue(sources().isEmpty())
    }

    @Test fun aPlaceGetsAnIdNoOtherRoutineHas() {
        otherRoutine(RoutineTrigger(TriggerKind.GEOFENCE, "7", TriggerEvent.ENTER, name = "Work"))
        starterEditor().starterCaptured(TriggerKind.GEOFENCE, LocationInfo(1, "Home", LatLng(52.0, 5.0), 100))
        assertEquals("8", sources().single().source)
    }
}
