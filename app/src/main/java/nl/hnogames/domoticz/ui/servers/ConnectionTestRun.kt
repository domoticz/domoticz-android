package nl.hnogames.domoticz.ui.servers

import nl.hnogames.domoticzapi.Containers.ServerInfo
import nl.hnogames.domoticzapi.Domoticz
import nl.hnogames.domoticzapi.Utils.ServerUtil
import nl.hnogames.domoticzapi.Utils.SignInNeededException

/** Which address of a draft is tested, with its own login. */
enum class TestedAddress { REMOTE, LOCAL }

/** [CODE_OFFERED]: done without a code, at a server which also takes one. */
enum class TestLogin { DONE, CODE_OFFERED, CODE_WRONG }

/** The reads a test does. Every call answers through its callback. */
interface ConnectionTestClient {
    /** True when a missing permission keeps the app from reaching the address. */
    fun blocked(done: (Boolean) -> Unit)
    fun login(done: (TestLogin) -> Unit)
    fun version(done: (version: String?, error: Exception?) -> Unit)
    fun devices(done: (count: Int, error: Exception?) -> Unit)
}

/**
 * One test: permission, login, version, devices. [cleanup] runs when it ends or is cancelled, and again for an answer
 * that arrives afterwards, as its request may have stored a session. [onResult] is not called after [cancel]. A read
 * which the server refuses for want of a code ends the test with a request for one.
 */
class ConnectionTestRun(
    private val client: ConnectionTestClient,
    private val cleanup: () -> Unit,
    private val onResult: (ConnectionTestResult) -> Unit,
) {
    private var over = false
    private var step = 0

    fun start() = guarded {
        client.blocked { blocked ->
            answer(0) {
                if (blocked) finish(ConnectionTestResult.LocalNetworkPermission)
                else client.login { login ->
                    answer(1) {
                        if (login == TestLogin.CODE_WRONG) finish(ConnectionTestResult.CodeNeeded(wrong = true))
                        else readVersion(codeOffered = login == TestLogin.CODE_OFFERED)
                    }
                }
            }
        }
    }

    fun cancel() {
        if (over) return
        end()
    }

    private fun readVersion(codeOffered: Boolean) = client.version { version, error ->
        answer(2) {
            if (error is SignInNeededException) finish(ConnectionTestResult.CodeNeeded(wrong = false))
            else if (error != null) finish(ConnectionTestResult.ofError(error, domoticz = false))
            else readDevices(version?.takeIf { it.isNotEmpty() }, codeOffered)
        }
    }

    private fun readDevices(version: String?, codeOffered: Boolean) = client.devices { count, error ->
        answer(3) {
            finish(
                when {
                    error == null -> ConnectionTestResult.Ok(version, count, codeOffered)
                    error is SignInNeededException -> ConnectionTestResult.CodeNeeded(wrong = false)
                    // Domoticz leaves "result" out when there is no device; another page has no version either
                    Domoticz.isMissingResult(error) ->
                        if (version != null) ConnectionTestResult.Ok(version, 0, codeOffered) else ConnectionTestResult.NotDomoticz
                    else -> ConnectionTestResult.ofError(error, domoticz = version != null)
                }
            )
        }
    }

    /** Takes the first answer of step [expected] while the test runs. */
    private fun answer(expected: Int, next: () -> Unit) {
        if (step != expected) return
        if (over) {
            cleanup()
            return
        }
        step++
        guarded(next)
    }

    private inline fun guarded(block: () -> Unit) {
        try {
            block()
        } catch (e: Exception) {
            // without the exception: its text may hold the address
            finish(ConnectionTestResult.Failed)
        }
    }

    private fun finish(result: ConnectionTestResult) {
        if (over) return
        end()
        onResult(result)
    }

    private fun end() {
        over = true
        cleanup()
    }
}

/** Whether [saved] signs in with one of its addresses as the [tested] server of a test did. */
fun sameSignIn(tested: ServerInfo, saved: ServerInfo): Boolean {
    fun ServerInfo.remote() = listOf(
        remoteServerUrl, remoteServerPort, remoteServerDirectory, remoteServerSecure,
        remoteServerUsername, remoteServerPassword,
    )
    val home = listOf(
        saved.localServerUrl, saved.localServerPort, saved.localServerDirectory, saved.localServerSecure,
        saved.localServerUsername, saved.localServerPassword,
    )
    return tested.remote() == saved.remote() || saved.isLocalServerAddressDifferent && tested.remote() == home
}

/**
 * The server a test talks to: only the [tested] address of the draft, with its own login, as a save would store them.
 * Its id and name are no stored server's, so nothing the client saves can reach the list.
 */
fun testServer(draft: ServerDraft, stored: ServerInfo?, tested: TestedAddress, id: String): ServerInfo {
    val saved = draft.applyTo(if (stored != null) ServerUtil.copyOf(stored) else ServerInfo())
    val local = tested == TestedAddress.LOCAL && draft.localDiffers
    return ServerInfo().apply {
        serverUniqueId = id
        serverName = id
        remoteServerUrl = if (local) saved.localServerUrl else saved.remoteServerUrl
        remoteServerPort = if (local) saved.localServerPort else saved.remoteServerPort
        remoteServerDirectory = if (local) saved.localServerDirectory else saved.remoteServerDirectory
        remoteServerSecure = if (local) saved.localServerSecure else saved.remoteServerSecure
        remoteServerUsername = if (local) saved.localServerUsername else saved.remoteServerUsername
        remoteServerPassword = if (local) saved.localServerPassword else saved.remoteServerPassword
        setIsLocalServerAddressDifferent(false)
        useOnlyLocal = false
        setLocalSameAddressAsRemote()
    }
}
