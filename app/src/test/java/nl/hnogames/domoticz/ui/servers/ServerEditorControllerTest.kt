package nl.hnogames.domoticz.ui.servers

import nl.hnogames.domoticzapi.Containers.ServerInfo
import nl.hnogames.domoticzapi.Utils.ServerUtil
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ServerEditorControllerTest {
    private class State : ServerEditorState {
        val map = HashMap<String, String?>()
        override fun get(key: String) = map[key]
        override fun set(key: String, value: String?) {
            map[key] = value
        }
    }

    private class Env : ServerEditorEnv {
        var stored: ServerInfo? = null
        var answer = ServerUtil.Result.OK
        val added = mutableListOf<ServerInfo>()
        val updated = mutableListOf<ServerInfo>()
        var saves = 0
        val tests = mutableListOf<Pair<TestedAddress, (ConnectionTestResult) -> Unit>>()
        var cancels = 0

        override fun find(id: String, name: String) =
            stored?.takeIf { it.serverUniqueId == id && it.serverName == name }?.let { ServerUtil.copyOf(it) }

        override fun add(server: ServerInfo): ServerUtil.Result {
            added += server
            return answer
        }

        override fun update(id: String, name: String, edited: ServerInfo): ServerUtil.Result {
            updated += edited
            return answer
        }

        override fun saved(before: ServerInfo?, after: ServerInfo) {
            saves++
        }

        override fun test(
            draft: ServerDraft, stored: ServerInfo?, tested: TestedAddress, done: (ConnectionTestResult) -> Unit,
        ) {
            tests += tested to done
        }

        override fun cancelTest() {
            cancels++
        }
    }

    private val env = Env()
    private val state = State()
    private val remote = TestedAddress.REMOTE

    private fun server() = ServerInfo().apply {
        serverUniqueId = "id-1"
        serverName = "Home"
        remoteServerUrl = "dz.example.org"
        remoteServerPort = "443"
        remoteServerUsername = "me"
        remoteServerPassword = "stored-secret"
    }

    private fun editing(): ServerEditorController {
        env.stored = env.stored ?: server()
        return ServerEditorController(state, env).apply { start("id-1", "Home") }
    }

    private fun adding() = ServerEditorController(state, env).apply { start(null, null) }

    /** The process died: what is left is the saved state. */
    private fun restored(id: String? = "id-1") =
        ServerEditorController(state, env).apply { start(id, id?.let { "Home" }) }

    @Test fun aNewServerIsAdded() {
        val editor = adding()
        editor.setName("Cabin")
        editor.setAddress(remote, "cabin.local")
        editor.setPassword(remote, "pw")
        editor.save()
        assertEquals("cabin.local", env.added.single().remoteServerUrl)
        assertEquals("pw", env.added.single().remoteServerPassword)
        assertEquals(true, editor.finished)
        assertEquals(1, env.saves)
    }

    @Test fun anEditKeepsTheStoredPassword() {
        val editor = editing()
        assertEquals(PasswordView.SAVED, editor.passwordView(remote))
        editor.setName("House")
        editor.save()
        assertEquals("stored-secret", env.updated.single().remoteServerPassword)
        assertEquals("House", env.updated.single().serverName)
    }

    @Test fun aDoubleTapSavesOnce() {
        val editor = adding()
        editor.setName("Cabin")
        editor.setAddress(remote, "cabin.local")
        editor.save()
        editor.save()
        assertEquals(1, env.added.size)
    }

    @Test fun whatIsMissingStopsTheSave() {
        val editor = adding()
        editor.save()
        assertTrue(env.added.isEmpty())
        assertTrue(editor.issues.any { it.field == ServerDraftValidator.Field.NAME })
        assertNull(editor.finished)
    }

    @Test fun aNameInUseIsShownAtTheName() {
        env.answer = ServerUtil.Result.DUPLICATE_NAME
        val editor = editing()
        editor.setName("Other")
        editor.save()
        assertEquals(ServerDraftValidator.Code.DUPLICATE, editor.issues.single().code)
        assertNull(editor.finished)
        assertEquals(0, env.saves)
    }

    @Test fun aPastedUrlIsSplit() {
        val editor = adding()
        editor.setAddress(remote, "http://bob:p%40ss@10.0.0.2:8084/dz")
        editor.commitAddress(remote)
        with(editor.draft.remote) {
            assertEquals("10.0.0.2", url)
            assertEquals("8084", port)
            assertFalse(secure)
            assertEquals("dz", directory)
            assertEquals("bob", username)
            assertEquals(Password.Set("p@ss"), password)
        }
        assertEquals(PasswordView.FIELD, editor.passwordView(remote))
    }

    @Test fun noPasswordIsInTheSavedState() {
        val editor = editing()
        editor.setPassword(remote, "typed-secret")
        editor.setAddress(remote, "https://bob:url-secret@dz.example.org")
        val saved = state.map.values.joinToString()
        assertFalse(saved.contains("secret"))
        editor.commitAddress(remote)
        assertFalse(state.map.values.joinToString().contains("secret"))
    }

    @Test fun aTypedPasswordIsAskedAgainAfterTheProcessDied() {
        editing().apply {
            changePassword(remote)
            setPassword(remote, "typed-secret")
        }
        val editor = restored()
        assertEquals(PasswordView.RETYPE, editor.passwordView(remote))
        assertTrue(editor.isDirty)
        // the empty field the screen makes must not count as an answer
        editor.setPassword(remote, "")
        editor.save()
        assertTrue(env.updated.isEmpty())
        assertEquals(EditorNotice.ENTER_PASSWORD, editor.notice)
        editor.setPassword(remote, "again")
        editor.save()
        assertEquals("again", env.updated.single().remoteServerPassword)
    }

    @Test fun afterTheProcessDiedTheStoredPasswordCanBeChosen() {
        editing().setPassword(remote, "typed")
        val editor = restored()
        editor.keepPassword(remote)
        editor.save()
        assertEquals("stored-secret", env.updated.single().remoteServerPassword)
    }

    @Test fun typedTextAndRemovingSurviveTheProcess() {
        editing().apply {
            setName("House")
            removePassword(remote)
        }
        val editor = restored()
        assertEquals("House", editor.draft.name)
        assertEquals(PasswordView.REMOVED, editor.passwordView(remote))
        editor.save()
        assertEquals("", env.updated.single().remoteServerPassword)
    }

    @Test fun aServerThatIsGoneIsNotAddedInSilence() {
        val editor = editing()
        env.stored = null
        editor.setName("House")
        editor.save()
        assertEquals(EditorStep.GONE, editor.step)
        assertTrue(env.added.isEmpty() && env.updated.isEmpty())
        editor.addAsNew()
        assertEquals("stored-secret", env.added.single().remoteServerPassword)
        assertEquals(true, editor.finished)
    }

    @Test fun aServerThatIsGoneAfterTheProcessDiedNeedsItsPasswordAgain() {
        editing().setName("House")
        env.stored = null
        val editor = restored()
        editor.addAsNew()
        assertTrue(env.added.isEmpty())
        assertEquals(PasswordView.RETYPE, editor.passwordView(remote))
    }

    @Test fun aServerThatIsNotThereShowsNothing() =
        assertTrue(ServerEditorController(state, env).apply { start("id-9", "No") }.missing)

    @Test fun closingAsksOnlyWithChanges() {
        val editor = editing()
        editor.close()
        assertEquals(false, editor.finished)

        state.map.clear()
        val changedOne = editing()
        changedOne.setName("House")
        changedOne.close()
        assertEquals(EditorStep.DISCARD, changedOne.step)
        assertNull(changedOne.finished)
        changedOne.discard()
        assertEquals(false, changedOne.finished)
        assertTrue(env.updated.isEmpty())
    }

    @Test fun anotherHostIsToldAboutTheStoredPassword() {
        val editor = editing()
        editor.setAddress(remote, "https://DZ.example.org:8443/x")
        assertFalse(editor.passwordMoves(remote))
        editor.setAddress(remote, "evil.example.org")
        assertTrue(editor.passwordMoves(remote))
        editor.changePassword(remote)
        editor.setPassword(remote, "new")
        assertFalse(editor.passwordMoves(remote))
        editor.removePassword(remote)
        assertFalse(editor.passwordMoves(remote))
    }

    @Test fun aTestStoresNothingAndAChangeDropsItsResult() {
        val editor = editing()
        editor.test()
        assertEquals(remote, editor.testing)
        env.tests.single().second(ConnectionTestResult.Ok("2024.1", 3))
        assertNull(editor.testing)
        assertEquals(1, editor.results.size)
        assertTrue(env.updated.isEmpty() && env.added.isEmpty())
        editor.setPort(remote, "8443")
        assertTrue(editor.results.isEmpty())
    }

    @Test fun bothAddressesAreTestedInTurn() {
        env.stored = server().apply {
            setIsLocalServerAddressDifferent(true)
            localServerUrl = "10.0.0.2"
            localServerPort = "8080"
        }
        val editor = editing()
        editor.test()
        env.tests[0].second(ConnectionTestResult.CannotReach)
        assertEquals(TestedAddress.LOCAL, editor.testing)
        env.tests[1].second(ConnectionTestResult.Ok(null, 1))
        assertEquals(2, editor.results.size)
    }

    @Test fun alwaysUseThisAddressIsOfferedOnlyWhenItWasOn() {
        assertFalse(editing().offersUseOnlyLocal)
        state.map.clear()
        env.stored = server().apply { useOnlyLocal = true }
        val editor = editing()
        editor.setUseOnlyLocal(false)
        assertTrue(editor.offersUseOnlyLocal)
    }

    @Test fun plainHttpToAPublicHostIsWarnedAbout() {
        val editor = editing()
        assertFalse(editor.isPlainPublic(remote))
        editor.setSecure(remote, false)
        assertTrue(editor.isPlainPublic(remote))
        editor.setAddress(remote, "10.0.0.2")
        assertFalse(editor.isPlainPublic(remote))
    }

    @Test fun cancellingATestStopsIt() {
        val editor = editing()
        editor.test()
        editor.cancelTest()
        assertNull(editor.testing)
        assertEquals(1, env.cancels)
    }

    private val local = TestedAddress.LOCAL

    private fun withHome() = server().apply {
        setIsLocalServerAddressDifferent(true)
        localServerUrl = "192.168.0.5"
        localServerPort = "8080"
        localServerUsername = "home-user"
        localServerPassword = "home-secret"
    }

    @Test fun anEmptyStoredHomeAddressCanBeFilledIn() {
        env.stored = withHome().apply { localServerUrl = "" }
        val editor = editing()
        editor.save()
        assertTrue(env.updated.isEmpty())
        editor.setAddress(local, "192.168.0.6")
        editor.save()
        assertEquals("192.168.0.6", env.updated.single().localServerUrl)
        assertEquals("home-secret", env.updated.single().localServerPassword)
    }

    @Test fun theHomePasswordIsKeptReplacedOrRemovedAndNeverSaved() {
        env.stored = withHome()
        val editor = editing()
        assertEquals(PasswordView.SAVED, editor.passwordView(local))
        editor.setAddress(local, "192.168.0.9")
        assertTrue(editor.passwordMoves(local))
        assertFalse(editor.passwordMoves(remote))
        editor.setPassword(local, "typed-home")
        assertFalse(state.map.values.joinToString().contains("secret"))
        assertFalse(state.map.values.joinToString().contains("typed-home"))
        assertEquals(PasswordView.RETYPE, restored().passwordView(local))
        editor.removePassword(local)
        editor.save()
        assertEquals("", env.updated.single().localServerPassword)
        assertEquals("stored-secret", env.updated.single().remoteServerPassword)
    }

    @Test fun aHomeAddressCanBeTurnedOn() {
        val editor = editing()
        editor.setLocalDiffers(true)
        editor.setAddress(local, "cabin.local")
        editor.setPort(local, "8080")
        editor.save()
        assertTrue(env.updated.single().getIsLocalServerAddressDifferent())
        assertEquals("cabin.local", env.updated.single().localServerUrl)
    }

    @Test fun networksAreAddedAndRemoved() {
        val editor = editing()
        editor.askNetwork()
        editor.addNetwork()
        assertEquals(SsidRules.Refusal.EMPTY, editor.networkRefusal)
        assertEquals(EditorStep.ADD_NETWORK, editor.step)
        editor.useCurrentNetwork("<unknown ssid>")
        assertEquals(SsidRules.Refusal.UNKNOWN, editor.networkRefusal)
        editor.useCurrentNetwork("\"Attic\"")
        assertEquals("Attic", restored().networkName)
        editor.addNetwork()
        assertEquals(listOf("Attic"), editor.draft.ssids)
        assertEquals(EditorStep.NONE, editor.step)
        editor.removeNetwork("Attic")
        assertTrue(editor.draft.ssids.isEmpty())
    }
}
