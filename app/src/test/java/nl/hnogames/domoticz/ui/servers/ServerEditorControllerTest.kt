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
        val updatedNames = mutableListOf<String>()
        val tests = mutableListOf<Pair<TestedAddress, (ConnectionTestResult) -> Unit>>()
        val codes = mutableListOf<String?>()
        var cancels = 0

        override fun find(id: String, name: String) =
            findServer(listOfNotNull(stored), id, name)?.let { ServerUtil.copyOf(it) }

        override fun add(server: ServerInfo): ServerUtil.Result {
            added += server
            return answer
        }

        override fun update(id: String, name: String, edited: ServerInfo): ServerUtil.Result {
            updatedNames += name
            updated += edited
            return answer
        }

        override fun saved(before: ServerInfo?, after: ServerInfo) {
            saves++
        }

        override fun test(
            draft: ServerDraft, stored: ServerInfo?, tested: TestedAddress, code: String?,
            done: (ConnectionTestResult) -> Unit,
        ) {
            tests += tested to done
            codes += code
        }

        override fun cancelTest() {
            cancels++
        }
    }

    private val env = Env()
    private val state = State()
    private val remote = TestedAddress.REMOTE

    @Test fun theHomeAddressStartsAsTheMainOneWasEdited() {
        env.stored = server().apply { setLocalSameAddressAsRemote() }
        val editor = ServerEditorController(state, env) {}
        editor.start("id-1", "Home")
        editor.setAddress(remote, "new.example.org")

        editor.setLocalDiffers(true)

        assertEquals("new.example.org", editor.draft.local.url)
        assertFalse(editor.replacesHome)
    }

    @Test fun switchingOffAHomeAddressSaysThatItIsReplaced() {
        env.stored = server().apply {
            setIsLocalServerAddressDifferent(true)
            localServerUrl = "192.168.1.2"
        }
        val editor = ServerEditorController(state, env) {}
        editor.start("id-1", "Home")
        assertFalse(editor.replacesHome)

        editor.setLocalDiffers(false)

        assertTrue(editor.replacesHome)
    }

    @Test fun aCodeIsAskedForOnceAndOnlyPassedOn() {
        env.stored = server()
        val editor = ServerEditorController(state, env) {}
        editor.start("id-1", "Home")
        editor.test()
        env.tests[0].second(ConnectionTestResult.CodeNeeded(false))
        assertEquals(ConnectionTestResult.CodeNeeded(false), editor.codeAsk)
        assertNull(editor.testing)

        editor.submitCode("123456")
        editor.submitCode("123456")

        assertEquals(listOf(null, "123456"), env.codes)
        assertNull(editor.codeAsk)
        env.tests[1].second(ConnectionTestResult.CodeNeeded(true))
        assertEquals(true, editor.codeAsk?.wrong)

        editor.cancelCode()

        assertNull(editor.codeAsk)
        assertNull(editor.testing)
        assertEquals(ConnectionTestResult.CodeNeeded(true), editor.results[TestedAddress.REMOTE])
        assertEquals(2, env.tests.size)
        // nothing of the code is kept, also not for a process death
        assertFalse(state.map.values.any { "123456" in it.orEmpty() })
    }

    @Test fun aCodeWhichIsOnlyOfferedIsAskedForWhenChosen() {
        env.stored = server()
        val editor = ServerEditorController(state, env) {}
        editor.start("id-1", "Home")
        editor.offerCode()
        assertNull(editor.codeAsk)
        editor.test()
        env.tests[0].second(ConnectionTestResult.Ok("2026.1", 3, codeOffered = true))
        assertNull(editor.codeAsk)
        assertTrue(editor.offersCode)

        editor.offerCode()
        assertFalse(editor.offersCode)
        editor.submitCode("123456")

        assertEquals(listOf(null, "123456"), env.codes)
        env.tests[1].second(ConnectionTestResult.Ok("2026.1", 3))
        assertFalse(editor.offersCode)
    }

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

    /** As stored, with a password which cannot be read. */
    private fun sealedServer(different: Boolean = false) = server().apply {
        remoteServerPassword = ""
        if (different) {
            setIsLocalServerAddressDifferent(true)
            localServerUrl = "192.168.1.2"
            localServerPort = "8080"
            localServerUsername = "me"
        } else setLocalSameAddressAsRemote()
        loginId = "L1"
        setSealedLogin("v1:1:00:00")
    }

    private fun refused(editor: ServerEditorController) {
        editor.save()
        assertEquals(EditorNotice.ENTER_PASSWORD, editor.notice)
        assertTrue(env.updated.isEmpty())
        assertNull(editor.finished)
    }

    private fun keptText(saved: ServerInfo) {
        assertEquals("v1:1:00:00", saved.sealedLogin)
        assertEquals("L1", saved.loginId)
    }

    @Test fun anUnreadablePasswordIsAskedFor() {
        env.stored = sealedServer()
        val editor = editing()
        assertEquals(PasswordView.RETYPE, editor.passwordView(remote))
        assertFalse(editor.offersKeep(remote))
        assertTrue(editor.offersRemove(remote))
        assertFalse(editor.isDirty)
    }

    @Test fun aUserNameWithoutAPasswordAsksForItAndStillSaves() {
        env.stored = server().apply { remoteServerPassword = "" }
        val editor = editing()
        assertEquals(PasswordView.RETYPE, editor.passwordView(remote))
        assertFalse(editor.offersRemove(remote))
        editor.setName("House")
        editor.save()
        assertEquals(true, editor.finished)
    }

    @Test fun aRenameKeepsAnUnreadableLoginWhole() {
        env.stored = sealedServer()
        val editor = editing()
        editor.setName("House")
        editor.addNetworkNamed("Home wifi")
        editor.save()
        keptText(env.updated.single())
    }

    @Test fun anUnreadablePasswordDoesNotGoWithAChangedConnection() {
        val changes = listOf<(ServerEditorController) -> Unit>(
            { it.setAddress(remote, "other.example.org") },
            { it.setPort(remote, "8443") },
            { it.setSecure(remote, false) },
            { it.setDirectory(remote, "dz") },
            { it.setUsername(remote, "you") },
            { it.setLocalDiffers(true) },
        )
        for (change in changes) {
            state.map.clear()
            env.stored = sealedServer()
            val editor = editing()
            change(editor)
            refused(editor)
        }
    }

    @Test fun aTypedPasswordReplacesTheUnreadableOneAtANewAddress() {
        env.stored = sealedServer()
        val editor = editing()
        editor.setAddress(remote, "other.example.org")
        editor.setPassword(remote, "new")
        editor.save()
        val saved = env.updated.single()
        assertEquals("new", saved.remoteServerPassword)
        assertNull(saved.sealedLogin)
    }

    @Test fun oneTypedPasswordOfTwoIsNotEnough() {
        env.stored = sealedServer(different = true)
        val editor = editing()
        editor.setPassword(remote, "new")
        refused(editor)

        editor.setPassword(TestedAddress.LOCAL, "home")
        editor.save()
        val saved = env.updated.single()
        assertEquals("new", saved.remoteServerPassword)
        assertEquals("home", saved.localServerPassword)
        assertNull(saved.sealedLogin)
    }

    @Test fun removingTheUnreadablePasswordDropsItsText() {
        env.stored = sealedServer()
        val editor = editing()
        editor.removePassword(remote)
        assertTrue(editor.offersKeep(remote))
        editor.save()
        assertNull(env.updated.single().sealedLogin)
    }

    @Test fun theUnreadablePasswordCanBeKeptAfterAll() {
        env.stored = sealedServer()
        val editor = editing()
        editor.removePassword(remote)
        editor.keepPassword(remote)
        editor.setName("House")
        editor.save()
        keptText(env.updated.single())
    }

    @Test fun aLoginReadInTheMeantimeDoesNotFollowToANewAddress() {
        env.stored = sealedServer()
        val editor = editing()
        editor.setAddress(remote, "other.example.org")
        env.stored = server().apply { setLocalSameAddressAsRemote() }
        refused(editor)
        assertEquals(PasswordView.RETYPE, editor.passwordView(remote))
        refused(editor)
    }

    @Test fun aLoginReadAfterAProcessDeathDoesNotFollowToANewAddress() {
        env.stored = sealedServer()
        editing().setAddress(remote, "other.example.org")
        env.stored = server().apply { setLocalSameAddressAsRemote() }
        val editor = restored()
        assertEquals(PasswordView.RETYPE, editor.passwordView(remote))
        refused(editor)
    }

    @Test fun keepingIsNotOfferedWhereASaveWouldAskAgain() {
        env.stored = sealedServer()
        val editor = editing()
        editor.setAddress(remote, "other.example.org")
        env.stored = server().apply { setLocalSameAddressAsRemote() }
        refused(editor)
        assertFalse(editor.offersKeep(remote))
        assertTrue(editor.asksAgain(remote))

        // back at the old address there is something to keep
        editor.setAddress(remote, editor.baseline.remote.url)
        assertTrue(editor.offersKeep(remote))
    }

    @Test fun keepingIsNotOfferedForAChangedUserNameOverAnUnreadableLogin() {
        env.stored = sealedServer()
        val editor = editing()
        editor.setPassword(remote, "new")
        assertTrue(editor.offersKeep(remote))
        editor.setUsername(remote, "other")
        assertFalse(editor.offersKeep(remote))
    }

    @Test fun onlyAPasswordWhichWasThereIsAskedAgain() {
        env.stored = server().apply { remoteServerPassword = "" }
        assertFalse(editing().asksAgain(remote))
        state.map.clear()
        env.stored = sealedServer()
        assertTrue(editing().asksAgain(remote))
    }

    @Test fun aServerAddedAgainKeepsTheTextOnlyWhereItWas() {
        env.stored = sealedServer()
        val editor = editing()
        editor.setName("House")
        env.stored = null
        editor.save()
        editor.addAsNew()
        keptText(env.added.single())
    }

    @Test fun aServerAddedAgainElsewhereNeedsThePassword() {
        env.stored = sealedServer()
        val editor = editing()
        editor.setAddress(remote, "other.example.org")
        env.stored = null
        editor.save()
        editor.addAsNew()
        assertTrue(env.added.isEmpty())
        assertEquals(EditorNotice.ENTER_PASSWORD, editor.notice)
    }

    @Test fun aTestOfAnUnreadableLoginAsksForThePasswordAndSendsNothing() {
        env.stored = sealedServer()
        val editor = editing()
        editor.test()
        assertEquals(EditorNotice.ENTER_PASSWORD, editor.notice)
        assertTrue(env.tests.isEmpty())

        editor.setPassword(remote, "new")
        editor.test()
        assertEquals(remote, env.tests.single().first)
    }

    @Test fun aServerWithoutAPasswordIsStillTested() {
        env.stored = server().apply { remoteServerPassword = "" }
        editing().test()
        assertEquals(remote, env.tests.single().first)
    }

    private fun ServerEditorController.addNetworkNamed(ssid: String) {
        askNetwork()
        setNetworkName(ssid)
        addNetwork()
    }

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
        editor.test()
        assertTrue(env.tests.isEmpty())
        assertEquals(ServerDraftValidator.Field.LOCAL_ADDRESS, editor.focus)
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

    @Test fun severalNetworksAreChosenFromTheListWhileTheDialogStays() {
        val editor = editing()
        editor.askNetwork()
        editor.pickNetwork("Attic")
        editor.pickNetwork("Shed")
        editor.pickNetwork("Attic")
        editor.pickNetwork("<unknown ssid>")
        assertEquals(EditorStep.ADD_NETWORK, editor.step)
        assertEquals(listOf("Attic", "Shed"), restored().draft.ssids)
    }

    @Test fun aPasswordInAFolderIsNotSaved() {
        val editor = editing()
        editor.setDirectory(remote, "me:hidden-secret@host/dz")
        assertFalse(state.map.values.any { it?.contains("hidden-secret") == true })
        assertEquals("host/dz", restored().draft.remote.directory)
    }

    @Test fun networksAreAddedAndRemoved() {
        val editor = editing()
        editor.askNetwork()
        editor.addNetwork()
        assertEquals(SsidRules.Refusal.EMPTY, editor.networkRefusal)
        assertEquals(EditorStep.ADD_NETWORK, editor.step)
        editor.setNetworkName("\"Attic\"")
        assertEquals("\"Attic\"", restored().networkName)
        editor.addNetwork()
        assertEquals(listOf("Attic"), editor.draft.ssids)
        assertEquals(EditorStep.NONE, editor.step)
        editor.removeNetwork("Attic")
        assertTrue(editor.draft.ssids.isEmpty())
    }

    @Test fun doneAddsATypedNetworkAndStaysOpenWhenItIsRefused() {
        val editor = editing()
        editor.askNetwork()
        editor.setNetworkName("Attic")
        editor.closeNetworks()
        assertEquals(listOf("Attic"), editor.draft.ssids)
        assertEquals(EditorStep.NONE, editor.step)

        editor.askNetwork()
        editor.setNetworkName("Attic")
        editor.closeNetworks()
        assertEquals(SsidRules.Refusal.DUPLICATE, editor.networkRefusal)
        assertEquals(EditorStep.ADD_NETWORK, editor.step)

        editor.setNetworkName("  ")
        editor.closeNetworks()
        assertEquals(EditorStep.NONE, editor.step)
        assertEquals(listOf("Attic"), editor.draft.ssids)
    }

    @Test fun anUntouchedIncompleteHomeAddressDoesNotBlockARename() {
        env.stored = withHome().apply { localServerPort = "" }
        val editor = editing()
        editor.setName("House")
        editor.save()
        assertEquals("House", env.updated.single().serverName)
    }

    @Test fun anIncompleteHomeAddressIsDroppedBySwitchingItOff() {
        env.stored = withHome().apply { localServerUrl = "" }
        val editor = editing()
        editor.setLocalDiffers(false)
        editor.save()
        assertFalse(env.updated.single().getIsLocalServerAddressDifferent())
    }

    @Test fun aSaveThatFailsIsTold() {
        env.answer = ServerUtil.Result.values().first {
            it != ServerUtil.Result.OK && it != ServerUtil.Result.DUPLICATE_NAME && it != ServerUtil.Result.NOT_FOUND
        }
        val editor = editing()
        editor.setName("House")
        editor.save()
        assertEquals(EditorNotice.NOT_SAVED, editor.notice)
        assertNull(editor.finished)
        assertEquals(0, env.saves)
    }

    @Test fun onlyEditedFieldsGoOntoAServerThatChanged() {
        val editor = editing()
        env.stored = server().apply {
            remoteServerUsername = "bob"
            remoteServerPassword = "p2"
            remoteServerSecure = false
            useOnlyLocal = true
            setIsLocalServerAddressDifferent(true)
            localServerUrl = "10.0.0.9"
            localServerPort = "8080"
            setLocalServerSsid(linkedSetOf("Attic"))
        }
        editor.setName("House")
        editor.save()
        with(env.updated.single()) {
            assertEquals("House", serverName)
            assertEquals("bob", remoteServerUsername)
            assertEquals("p2", remoteServerPassword)
            assertFalse(remoteServerSecure)
            assertTrue(useOnlyLocal && getIsLocalServerAddressDifferent())
            assertEquals("10.0.0.9", localServerUrl)
            assertEquals(setOf("Attic"), localServerSsid)
        }
    }

    @Test fun onlyEditedFieldsGoOntoAServerThatChangedWhileTheProcessWasDead() {
        editing().setName("House")
        env.stored = server().apply {
            remoteServerUsername = "bob"
            remoteServerPassword = "p2"
            remoteServerPort = "8443"
        }
        val editor = restored()
        editor.save()
        with(env.updated.single()) {
            assertEquals("House", serverName)
            assertEquals("bob", remoteServerUsername)
            assertEquals("p2", remoteServerPassword)
            assertEquals("8443", remoteServerPort)
        }
    }

    @Test fun anEditedUserNeverGetsThePasswordOfAnotherVersion() {
        val editor = editing()
        editor.setUsername(remote, "carol")
        env.stored = server().apply { remoteServerPassword = "p2" }
        editor.save()
        assertTrue(env.updated.isEmpty())
        assertEquals(EditorNotice.ENTER_PASSWORD, editor.notice)
        assertEquals(PasswordView.RETYPE, editor.passwordView(remote))
        // keeping the saved password keeps its user name with it
        editor.keepPassword(remote)
        editor.save()
        assertEquals("me", env.updated.single().remoteServerUsername)
        assertEquals("p2", env.updated.single().remoteServerPassword)
    }

    @Test fun anEditedUserNeedsThePasswordAgainAfterTheProcessDied() {
        editing().setUsername(remote, "carol")
        val editor = restored()
        editor.save()
        assertTrue(env.updated.isEmpty())
        assertEquals(PasswordView.RETYPE, editor.passwordView(remote))
        editor.setPassword(remote, "new")
        editor.save()
        assertEquals("carol", env.updated.single().remoteServerUsername)
        assertEquals("new", env.updated.single().remoteServerPassword)
    }

    @Test fun aTypedPasswordKeepsItsUserName() {
        val editor = editing()
        editor.changePassword(remote)
        editor.setPassword(remote, "typed")
        env.stored = server().apply { remoteServerUsername = "bob" }
        editor.save()
        assertEquals("me", env.updated.single().remoteServerUsername)
        assertEquals("typed", env.updated.single().remoteServerPassword)
    }

    @Test fun aRenamedServerIsFoundById() {
        val editor = editing()
        env.stored = server().apply { serverName = "Renamed" }
        editor.setPort(remote, "8443")
        editor.save()
        assertEquals(EditorStep.NONE, editor.step)
        assertEquals("Renamed", env.updatedNames.single())
        assertEquals("Renamed", env.updated.single().serverName)
        state.map.clear()
        assertFalse(restored().missing)
    }

    @Test fun aSharedIdDoesNotFindAnotherName() {
        val two = listOf(server().apply { serverName = "A" }, server().apply { serverName = "B" })
        assertNull(findServer(two, "id-1", "Home"))
        assertEquals("B", findServer(two, "id-1", "B")?.serverName)
    }

    @Test fun aRetypeTypedAndErasedStillHasToBeTyped() {
        editing().apply {
            changePassword(remote)
            setPassword(remote, "typed")
        }
        val editor = restored()
        editor.setPassword(remote, "x")
        editor.setPassword(remote, "")
        assertEquals(PasswordView.RETYPE, editor.passwordView(remote))
        editor.save()
        assertTrue(env.updated.isEmpty())
    }

    @Test fun aChangedPortOrSchemeIsToldAboutTheStoredPassword() {
        val editor = editing()
        editor.setPort(remote, "8443")
        assertTrue(editor.passwordMoves(remote))
        editor.setPort(remote, "443")
        assertFalse(editor.passwordMoves(remote))
        env.stored = server().apply { remoteServerSecure = true }
        state.map.clear()
        val secure = editing()
        secure.setSecure(remote, false)
        secure.setPort(remote, "443")
        assertTrue(secure.passwordMoves(remote))
    }

    @Test fun theHomePasswordCanBeTypedForAServerThatIsGone() {
        env.stored = withHome()
        editing().setName("House")
        env.stored = null
        val editor = restored()
        editor.addAsNew()
        assertEquals(PasswordView.RETYPE, editor.passwordView(local))
        editor.setPassword(remote, "a")
        editor.setPassword(local, "b")
        editor.addAsNew()
        assertEquals("b", env.added.single().localServerPassword)
        assertEquals("a", env.added.single().remoteServerPassword)
    }

    @Test fun aHalfTypedLoginInAnAddressIsNotSaved() {
        for (typed in listOf("https://bob:1234", "bob:pa", "http://bob:12/34x@", "https://bob:pa/ss")) {
            state.map.clear()
            editing().setAddress(remote, typed)
            assertFalse(typed, state.map.values.joinToString().contains("bob"))
        }
        for (typed in listOf("ho st", "https://", "dz.example.org:8080/dz", "[fe80::1]:8080", "dz..example")) {
            state.map.clear()
            editing().setAddress(remote, typed)
            assertEquals(typed, restored().draft.remote.url)
        }
    }

    @Test fun onlyAChangedConnectionDropsWhatWasFetched() {
        assertFalse(connectsElsewhere(server(), server().apply { serverName = "House" }))
        assertTrue(connectsElsewhere(server(), server().apply { remoteServerPort = "8443" }))
        assertTrue(connectsElsewhere(server(), server().apply { remoteServerPassword = "other" }))
    }
}
