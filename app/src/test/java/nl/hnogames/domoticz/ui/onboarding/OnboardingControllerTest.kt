package nl.hnogames.domoticz.ui.onboarding

import nl.hnogames.domoticz.ui.servers.ConnectionTestResult
import nl.hnogames.domoticz.ui.servers.PasswordView
import nl.hnogames.domoticz.ui.servers.ServerDraft
import nl.hnogames.domoticz.ui.servers.ServerDraftValidator.Field
import nl.hnogames.domoticz.ui.servers.ServerEditorState
import nl.hnogames.domoticz.ui.servers.TestedAddress
import nl.hnogames.domoticzapi.Containers.ServerInfo
import nl.hnogames.domoticzapi.Utils.ServerUtil
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OnboardingControllerTest {
    private class State : ServerEditorState {
        val map = HashMap<String, String?>()
        override fun get(key: String) = map[key]
        override fun set(key: String, value: String?) {
            map[key] = value
        }
    }

    /** The stored servers, in memory. */
    private class Env : OnboardingEnv {
        val list = mutableListOf<ServerInfo>()
        var activeId = ""
        var completed: Boolean? = null
        var writes = 0
        var result = ServerUtil.Result.OK
        val tests = mutableListOf<Pair<TestedAddress, (ConnectionTestResult) -> Unit>>()

        fun put(server: ServerInfo, active: Boolean = false) {
            list += server
            if (active) activeId = server.serverUniqueId
        }

        fun inUse() = list.first { it.serverUniqueId == activeId }

        override fun active() = list.firstOrNull { it.serverUniqueId == activeId }?.let { ServerUtil.copyOf(it) }
        override fun servers(): List<ServerInfo> = list.map { ServerUtil.copyOf(it) }
        override fun activate(server: ServerInfo) {
            activeId = server.serverUniqueId
        }

        override fun enable(server: ServerInfo): Boolean {
            val stored = list.firstOrNull { it.serverUniqueId == server.serverUniqueId && it.serverName == server.serverName }
            if (result != ServerUtil.Result.OK || stored == null) return false
            writes++
            stored.isEnabled = true
            return true
        }

        var damaged = false
        override fun listDamaged() = damaged

        override fun setCompleted(done: Boolean) {
            completed = done
        }

        override fun find(id: String, name: String) =
            list.firstOrNull { it.serverUniqueId == id && it.serverName == name }?.let { ServerUtil.copyOf(it) }

        override fun add(server: ServerInfo): ServerUtil.Result {
            if (result != ServerUtil.Result.OK) return result
            if (list.any { it.serverName == server.serverName }) return ServerUtil.Result.DUPLICATE_NAME
            writes++
            list += ServerUtil.copyOf(server)
            return result
        }

        override fun update(id: String, name: String, edited: ServerInfo): ServerUtil.Result {
            if (result != ServerUtil.Result.OK) return result
            val i = list.indexOfFirst { it.serverUniqueId == id && it.serverName == name }
            if (i < 0) return ServerUtil.Result.NOT_FOUND
            writes++
            edited.serverUniqueId = id
            // as the real one: an edit never switches a server on or off
            edited.isEnabled = list[i].isEnabled
            list[i] = ServerUtil.copyOf(edited)
            return result
        }

        override fun saved(before: ServerInfo?, after: ServerInfo) = Unit

        override fun test(
            draft: ServerDraft, stored: ServerInfo?, tested: TestedAddress, code: String?,
            done: (ConnectionTestResult) -> Unit,
        ) {
            tests += tested to done
        }

        override fun cancelTest() = Unit

        fun answer(result: ConnectionTestResult = ConnectionTestResult.Ok(null, 1)) = tests.last().second(result)
    }

    private val env = Env()
    private val state = State()
    private val remote = TestedAddress.REMOTE

    private fun blank() = ServerInfo().apply { serverUniqueId = "blank" }

    private fun real(id: String = "id-1", name: String = "Home", url: String = "dz.example.org") = ServerInfo().apply {
        serverUniqueId = id
        serverName = name
        remoteServerUrl = url
        remoteServerPort = "443"
        remoteServerUsername = "me"
        remoteServerPassword = "stored-secret"
    }

    private fun onboarding() = OnboardingController(state, env, "Domoticz", "Demo").apply { start() }

    private fun freshInstall() {
        env.put(blank(), active = true)
    }

    private fun toTest(c: OnboardingController) {
        c.connect()
        c.editor!!.setAddress(remote, "cabin.local")
        c.next()
        c.editor!!.setUsername(remote, "admin")
        c.editor!!.setPassword(remote, "typed-secret")
        c.next()
    }

    @Test fun theStepsFollowEachOtherAndNothingIsStoredBeforeTheTestSucceeded() {
        freshInstall()
        val c = onboarding()
        c.connect()
        assertEquals(OnboardingStep.ADDRESS, c.step)
        c.next()
        assertEquals("an address is needed", OnboardingStep.ADDRESS, c.step)
        toTest(c)
        assertEquals(OnboardingStep.TEST, c.step)
        c.next()
        assertEquals(OnboardingStep.TEST, c.step)
        assertEquals(0, env.writes)
        assertNull(env.completed)

        env.answer()
        assertTrue(c.passed)
        c.next()
        assertEquals(OnboardingStep.HOME, c.step)
        assertEquals(true, env.completed)
        // the blank server is filled, not joined by a second one
        assertEquals("cabin.local", env.list.single().remoteServerUrl)
        assertEquals("typed-secret", env.inUse().remoteServerPassword)
        assertEquals("Domoticz", env.inUse().serverName)

        c.skip()
        assertEquals(OnboardingStep.DONE, c.step)
        c.next()
        assertEquals(true, c.finished)
    }

    @Test fun theHomeAddressIsAddedToTheStoredServer() {
        freshInstall()
        val c = onboarding()
        toTest(c)
        env.answer()
        c.next()
        c.editor!!.setLocalDiffers(true)
        c.editor!!.setAddress(TestedAddress.LOCAL, "192.168.1.4")
        c.next()
        assertEquals(OnboardingStep.DONE, c.step)
        assertEquals("192.168.1.4", env.list.single().localServerUrl)
        assertEquals("cabin.local", env.list.single().remoteServerUrl)
    }

    @Test fun aFailedTestStoresOnlyWithSaveAnyway() {
        freshInstall()
        val c = onboarding()
        toTest(c)
        env.answer(ConnectionTestResult.CannotReach)
        c.next()
        assertEquals(OnboardingStep.TEST, c.step)
        assertEquals(0, env.writes)
        c.test()
        assertEquals(2, env.tests.size)
        env.answer(ConnectionTestResult.CannotReach)
        c.changeAddress()
        assertEquals(OnboardingStep.ADDRESS, c.step)
        c.next()
        c.next()
        env.answer(ConnectionTestResult.CannotReach)
        c.saveAnyway()
        assertEquals(OnboardingStep.HOME, c.step)
        assertEquals("cabin.local", env.inUse().remoteServerUrl)
    }

    @Test fun aSaveThatFailsStays() {
        freshInstall()
        env.result = ServerUtil.Result.NOT_SAVED
        val c = onboarding()
        toTest(c)
        env.answer()
        c.next()
        assertEquals(OnboardingStep.TEST, c.step)
        assertNull(env.completed)
    }

    @Test fun backGoesStepByStepAndEndsAtWelcome() {
        freshInstall()
        val c = onboarding()
        toTest(c)
        c.back()
        assertEquals(OnboardingStep.LOGIN, c.step)
        c.back()
        assertEquals(OnboardingStep.ADDRESS, c.step)
        c.back()
        assertEquals(OnboardingStep.WELCOME, c.step)
        c.connect()
        assertEquals("cabin.local", c.editor!!.draft.remote.url)
        c.back()
        c.back()
        assertEquals(false, c.finished)
        assertEquals(0, env.writes)
    }

    @Test fun aRerunEditsTheServerInUse() {
        env.put(real("other", "Cabin", "cabin.example.org"))
        env.put(real(), active = true)
        val c = onboarding()
        c.connect()
        assertEquals("dz.example.org", c.editor!!.draft.remote.url)
        c.next()
        c.next()
        env.answer()
        c.next()
        assertEquals(2, env.list.size)
        assertEquals("id-1", env.activeId)
        assertEquals("stored-secret", env.inUse().remoteServerPassword)
    }

    @Test fun aServerWithoutLoginSendsNone() {
        env.put(real(), active = true)
        val c = onboarding()
        c.connect()
        c.next()
        c.withoutLogin()
        env.answer()
        c.next()
        assertEquals("", env.inUse().remoteServerUsername)
        assertEquals("", env.inUse().remoteServerPassword)
    }

    @Test fun theDemoFillsTheBlankServerAfterItsTest() {
        freshInstall()
        val c = onboarding()
        c.tryDemo()
        assertEquals(OnboardingStep.TEST, c.step)
        assertEquals(0, env.writes)
        env.answer()
        c.next()
        assertEquals(OnboardingStep.DONE, c.step)
        assertEquals("gandalf.domoticz.com", env.list.single().remoteServerUrl)
        assertEquals("Demo", env.inUse().serverName)
    }

    @Test fun theDemoNeverOverwritesAServer() {
        env.put(real(name = "Demo"), active = true)
        val c = onboarding()
        c.tryDemo()
        env.answer()
        c.next()
        assertEquals(listOf("Demo", "Demo 2"), env.list.map { it.serverName })
        assertEquals("dz.example.org", env.list.first().remoteServerUrl)
        assertEquals("Demo 2", env.inUse().serverName)
    }

    @Test fun aStoredDemoServerIsUsedAgain() {
        env.put(real(), active = true)
        env.put(real("demo", "Demo", "gandalf.domoticz.com").apply { remoteServerUsername = "demo" })
        val c = onboarding()
        c.tryDemo()
        assertEquals(true, c.finished)
        assertEquals("demo", env.activeId)
        assertEquals(2, env.list.size)
    }

    @Test fun aSwitchedOffDemoServerIsSwitchedOnBeforeItIsUsed() {
        env.put(real(), active = true)
        env.put(real("demo", "Demo", "gandalf.domoticz.com").apply { remoteServerUsername = "demo"; isEnabled = false })
        val c = onboarding()
        c.tryDemo()
        assertEquals(true, c.finished)
        assertEquals("demo", env.activeId)
        assertTrue(env.inUse().isEnabled)
    }

    @Test fun keepingThePasswordAfterNoLoginBringsTheUserNameBack() {
        env.put(real(), active = true)
        val c = onboarding()
        c.connect()
        c.next()
        c.withoutLogin()
        c.changeLogin()
        c.editor!!.keepPassword(remote)
        assertEquals("me", c.editor!!.draft.remote.username)
        c.next()
        env.answer()
        c.next()
        assertEquals("me", env.inUse().remoteServerUsername)
        assertEquals("stored-secret", env.inUse().remoteServerPassword)
    }

    @Test fun aRerunWithAnotherAddressKeepsTheStoredPassword() {
        env.put(real(), active = true)
        val c = onboarding()
        c.connect()
        c.editor!!.setAddress(remote, "new.example.org")
        c.next()
        c.next()
        env.answer()
        c.next()
        assertEquals("new.example.org", env.inUse().remoteServerUrl)
        assertEquals("stored-secret", env.inUse().remoteServerPassword)
        assertEquals(1, env.list.size)
    }

    @Test fun aServerWithoutNameIsEditedNotAddedAgain() {
        env.put(real(name = ""), active = true)
        val c = onboarding()
        c.connect()
        assertEquals("Domoticz", c.editor!!.draft.name)
        c.next()
        c.next()
        env.answer()
        c.next()
        assertEquals("Domoticz", env.list.single().serverName)
    }

    @Test fun afterTheProcessDiedAtHomeAndAtTheEndTheStepAndTheServerStay() {
        freshInstall()
        val c = onboarding()
        toTest(c)
        env.answer()
        c.next()

        val home = onboarding()
        assertEquals(OnboardingStep.HOME, home.step)
        assertEquals("cabin.local", home.editor!!.draft.remote.url)
        home.skip()

        val done = onboarding()
        assertEquals(OnboardingStep.DONE, done.step)
        done.next()
        assertEquals(true, done.finished)
        assertEquals(1, env.list.size)
    }

    @Test fun anEditedServerThatIsGoneIsAddedWithItsTypedPassword() {
        env.put(real(), active = true)
        val c = onboarding()
        c.connect()
        c.next()
        c.editor!!.setPassword(remote, "typed-secret")
        c.next()
        env.list.clear()
        env.answer()
        c.next()
        assertEquals(OnboardingStep.HOME, c.step)
        assertEquals("typed-secret", env.list.single().remoteServerPassword)
    }

    @Test fun aFailedDemoCanBeLeftOrSavedAnyway() {
        freshInstall()
        val c = onboarding()
        c.tryDemo()
        env.answer(ConnectionTestResult.CannotReach)
        c.back()
        assertEquals(OnboardingStep.WELCOME, c.step)
        assertEquals(0, env.writes)
        c.tryDemo()
        env.answer(ConnectionTestResult.CannotReach)
        c.saveAnyway()
        assertEquals(OnboardingStep.DONE, c.step)
        assertEquals("gandalf.domoticz.com", env.list.single().remoteServerUrl)
    }

    @Test fun aBackupWithOnlyASwitchedOffServerAsksForTheAddress() {
        env.put(blank(), active = true)
        env.put(real().apply { isEnabled = false })
        val c = onboarding()
        c.imported(notice = false)
        assertEquals(OnboardingStep.ADDRESS, c.step)
        assertEquals(false, env.completed)
        assertEquals("blank", env.activeId)
    }

    @Test fun aDamagedListIsTold() {
        freshInstall()
        env.damaged = true
        assertTrue(onboarding().listDamaged)
    }

    @Test fun eachFieldErrorBelongsToTheStepThatShowsTheField() {
        assertEquals(OnboardingStep.ADDRESS, OnboardingController.stepOf(Field.REMOTE_ADDRESS))
        assertEquals(OnboardingStep.ADDRESS, OnboardingController.stepOf(Field.NAME))
        assertEquals(OnboardingStep.HOME, OnboardingController.stepOf(Field.LOCAL_PORT))
    }

    @Test fun aRestoredBackupWithAServerEndsOnboarding() {
        freshInstall()
        val c = onboarding()
        env.list.clear()
        env.put(real(), active = true)
        c.imported(notice = false)
        assertEquals(true, c.finished)
        assertEquals(true, env.completed)
    }

    @Test fun aNoticeOfTheRestoreKeepsOnboardingOpen() {
        env.put(blank(), active = true)
        env.put(real())
        val c = onboarding()
        c.imported(notice = true)
        assertNull(c.finished)
        assertEquals(OnboardingStep.DONE, c.step)
        assertEquals("id-1", env.activeId)
    }

    @Test fun aBackupWithoutServerAsksForTheAddress() {
        freshInstall()
        val c = onboarding()
        c.imported(notice = false)
        assertEquals(OnboardingStep.ADDRESS, c.step)
        assertEquals(false, env.completed)
    }

    @Test fun noPasswordIsSavedAndATypedOneIsAskedForAgain() {
        freshInstall()
        val c = onboarding()
        toTest(c)
        assertFalse(state.map.values.any { it?.contains("typed-secret") == true })

        val again = onboarding()
        assertEquals(OnboardingStep.LOGIN, again.step)
        assertEquals("cabin.local", again.editor!!.draft.remote.url)
        assertEquals(PasswordView.RETYPE, again.editor!!.passwordView(remote))
        again.next()
        assertEquals(OnboardingStep.LOGIN, again.step)
    }

    @Test fun theTestRunsAgainAfterTheProcessDiedButTheDemoKeepsItsPassword() {
        freshInstall()
        onboarding().tryDemo()
        val again = onboarding()
        assertEquals(OnboardingStep.TEST, again.step)
        assertEquals(2, env.tests.size)
        env.answer()
        again.next()
        assertEquals("@domoticz", env.inUse().remoteServerPassword)
    }
}
