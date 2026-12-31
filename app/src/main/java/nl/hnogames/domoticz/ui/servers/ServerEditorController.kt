package nl.hnogames.domoticz.ui.servers

import nl.hnogames.domoticzapi.Containers.ServerInfo
import nl.hnogames.domoticzapi.Utils.ServerUtil
import org.json.JSONArray
import org.json.JSONObject

/** The part of the saved instance state the editor uses. */
interface ServerEditorState {
    operator fun get(key: String): String?
    operator fun set(key: String, value: String?)
}

/** What the editor needs from the app. Each call works on the servers as stored at that moment. */
interface ServerEditorEnv {
    /** A copy of the stored server with this id and name, or null. */
    fun find(id: String, name: String): ServerInfo?
    fun add(server: ServerInfo): ServerUtil.Result
    fun update(id: String, name: String, edited: ServerInfo): ServerUtil.Result

    /** [after] was stored over [before], which is null for a new server. */
    fun saved(before: ServerInfo?, after: ServerInfo)

    /** Tries an address without storing anything; [done] is called once, unless [cancelTest] comes first. */
    fun test(
        draft: ServerDraft, stored: ServerInfo?, tested: TestedAddress, code: String?,
        done: (ConnectionTestResult) -> Unit,
    )
    fun cancelTest()
}

/** The server meant by [id] and [name]; a renamed one is still found by its id when no other has it. */
internal fun findServer(servers: List<ServerInfo>, id: String, name: String): ServerInfo? =
    servers.firstOrNull { it.serverUniqueId == id && it.serverName == name }
        ?: servers.takeIf { id.isNotEmpty() }?.filter { it.serverUniqueId == id }?.singleOrNull()

/** Whether what is fetched from [after] can differ from what was fetched from [before]. */
internal fun connectsElsewhere(before: ServerInfo, after: ServerInfo): Boolean {
    fun connection(s: ServerInfo) = listOf(
        s.remoteServerUrl, s.remoteServerPort, s.remoteServerSecure, s.remoteServerDirectory,
        s.remoteServerUsername, s.remoteServerPassword,
        s.localServerUrl, s.localServerPort, s.localServerSecure, s.localServerDirectory,
        s.localServerUsername, s.localServerPassword,
        s.getIsLocalServerAddressDifferent(), s.useOnlyLocal,
    )
    return connection(before) != connection(after)
}

/** Whether [after] sends a login somewhere else, or with another user name, than [before]. */
internal fun movesLogin(before: ServerInfo, after: ServerInfo): Boolean {
    fun target(s: ServerInfo) = listOf(
        s.remoteServerUrl.orEmpty(), s.remoteServerPort.orEmpty(), s.remoteServerSecure,
        s.remoteServerDirectory.orEmpty(), s.remoteServerUsername.orEmpty(),
        s.localServerUrl.orEmpty(), s.localServerPort.orEmpty(), s.localServerSecure,
        s.localServerDirectory.orEmpty(), s.localServerUsername.orEmpty(),
        s.getIsLocalServerAddressDifferent(),
    )
    return target(before) != target(after)
}

/** What the password of one address shows. */
enum class PasswordView {
    /** One is stored and stays. It is not filled into a field. */
    SAVED,

    /** A field to type in. */
    FIELD,

    /** The stored one goes at the save. */
    REMOVED,

    /** What was typed was lost with the process: it has to be typed again. */
    RETYPE,
}

enum class EditorStep {
    NONE,

    /** Unsaved changes would be lost. */
    DISCARD,

    /** The server that was edited is no longer stored. */
    GONE,

    /** The name of a home network is asked for. */
    ADD_NETWORK,
}

enum class EditorNotice { NOT_SAVED, ENTER_PASSWORD }

/**
 * The state of the server form. The server is the stored one with [id] and [name], or a new one when [id] is null.
 *
 * Passwords are kept here alone, never in [state]: after the process died a typed one has to be typed again, so that
 * a save neither keeps the old one nor stores an empty one in silence.
 */
class ServerEditorController(
    private val state: ServerEditorState,
    private val env: ServerEditorEnv,
    private val changed: () -> Unit = {},
) {
    private var id: String? = null
    private var name = ""
    private var started = false

    /** The stored server the form was filled from; null for a new one, or when it is gone by now. */
    private var original: ServerInfo? = null
    /** The form as it was filled, from the stored server. */
    var baseline = ServerDraft.create()
        private set

    var draft: ServerDraft = ServerDraft.create()
        private set
    private val changing = mutableSetOf<TestedAddress>()

    /** The sides where the stored password may only be kept by choice: a new one was typed and lost, or see [stale]. */
    private val required = mutableSetOf<TestedAddress>()

    /** The sides where the stored login is not the one the form was filled from: keeping keeps its user name too. */
    private val stale = mutableSetOf<TestedAddress>()

    /** The stored login could not be read at some moment of this edit. */
    private var wasUnreadable = false

    /** The sides that had a stored password, so that losing the server does not turn "keep" into "empty". */
    private val hadPassword = mutableSetOf<TestedAddress>()

    var issues: List<ServerDraftValidator.Issue> = emptyList()
        private set
    var step = EditorStep.NONE
        private set
    var notice: EditorNotice? = null
        private set

    /** The field with the first error of a save or a test, to be shown once. */
    var focus: ServerDraftValidator.Field? = null
        private set

    /** What is typed for [EditorStep.ADD_NETWORK]. */
    var networkName = ""
        private set
    var networkRefusal: SsidRules.Refusal? = null
        private set

    /** Set when the editor is done: true when the server was stored. */
    var finished: Boolean? = null
        private set

    /** The server to edit is not stored: there is nothing to show. */
    var missing = false
        private set

    /** The server as the last successful save stored it. */
    var storedAs: ServerInfo? = null
        private set

    var testing: TestedAddress? = null
        private set
    var results: Map<TestedAddress, ConnectionTestResult> = emptyMap()
        private set

    /** The code which a test waits for; kept in memory only, a process death ends the question. */
    var codeAsk: ConnectionTestResult.CodeNeeded? = null
        private set
    private var waitingSides: List<TestedAddress> = emptyList()

    val isNew: Boolean get() = id == null

    val isDirty: Boolean
        get() = draft != baseline || required.isNotEmpty()

    fun start(serverId: String?, serverName: String?) {
        if (started) return
        started = true
        id = serverId
        name = serverName.orEmpty()
        if (restore()) return
        val wanted = id ?: return persist()
        val server = env.find(wanted, name)
        if (server == null) {
            missing = true
            return
        }
        original = server
        wasUnreadable = server.hasUnreadableLogin()
        baseline = ServerDraft.from(server)
        draft = baseline
        for (side in TestedAddress.values()) if (stored(side).isNotEmpty()) hadPassword += side
        persist()
    }

    fun setName(text: String) = edit { it.copy(name = text) }

    /** The address as typed; [commitAddress] splits it once it is whole. */
    fun setAddress(side: TestedAddress, text: String) = endpoint(side) { it.copy(url = text) }

    /** Splits a pasted or typed URL over the fields. */
    fun commitAddress(side: TestedAddress) {
        val typed = endpoint(side).url
        if (typed == endpoint(baseline, side).url) return
        val parsed = ServerAddressParser.parse(typed) as? ServerAddressParser.Result.Ok ?: return
        val next = endpoint(side).withAddress(parsed.address)
        if (next == endpoint(side)) return
        if (parsed.address.password != null) {
            changing += side
            required -= side
            stale -= side
        }
        endpoint(side) { next }
    }

    fun setPort(side: TestedAddress, text: String) = endpoint(side) { it.copy(port = text) }
    fun setSecure(side: TestedAddress, on: Boolean) = endpoint(side) { it.withSecure(on) }
    fun setDirectory(side: TestedAddress, text: String) = endpoint(side) { it.copy(directory = text) }
    fun setUsername(side: TestedAddress, text: String) = endpoint(side) { it.copy(username = text) }
    fun setUseOnlyLocal(on: Boolean) = edit { it.copy(useOnlyLocal = on) }
    fun setLocalDiffers(on: Boolean) {
        // the address at home was a copy of the main one until now: it starts as the main one is in the form
        val seed = on && !baseline.localDiffers && !baseline.useOnlyLocal && draft.local == baseline.local &&
            draft.remote != baseline.remote
        if (seed && draft.remote.password == Password.Keep &&
            original?.remoteServerPassword.orEmpty() != stored(TestedAddress.LOCAL)
        ) required += TestedAddress.LOCAL
        edit { it.copy(localDiffers = on, local = if (seed) it.remote else it.local) }
    }

    /** Saving replaces the address and login used at home, which the server had, with the main ones. */
    val replacesHome: Boolean
        get() = baseline.localDiffers && !draft.localDiffers && baseline.local.url.isNotBlank()

    fun askNetwork() {
        if (finished != null) return
        networkName = ""
        networkRefusal = null
        step = EditorStep.ADD_NETWORK
        persist()
        changed()
    }

    fun setNetworkName(text: String) {
        if (text == networkName) return
        networkName = text
        networkRefusal = null
        persist()
        changed()
    }

    /** Adds a network chosen from the list; the dialog stays open for more. */
    fun pickNetwork(ssid: String) {
        if (step != EditorStep.ADD_NETWORK) return
        val name = SsidRules.clean(ssid)
        if (SsidRules.refusal(name, draft.ssids) != null) return
        edit { it.copy(ssids = it.ssids + name) }
    }

    fun addNetwork() {
        if (step != EditorStep.ADD_NETWORK) return
        val name = SsidRules.clean(networkName)
        networkRefusal = SsidRules.refusal(name, draft.ssids)
        if (networkRefusal != null) return changed()
        step = EditorStep.NONE
        edit { it.copy(ssids = it.ssids + name) }
    }

    /** "Done" in the network dialog: a typed name is added, and a refused one keeps the dialog open. */
    fun closeNetworks() {
        if (step != EditorStep.ADD_NETWORK) return
        if (SsidRules.clean(networkName).isBlank()) dismiss() else addNetwork()
    }

    fun removeNetwork(ssid: String) = edit { it.copy(ssids = it.ssids - ssid) }

    fun setPassword(side: TestedAddress, text: String) {
        // a field that shows nothing may report so: that changes nothing
        if (text == (endpoint(side).password as? Password.Set)?.value.orEmpty()) return
        changing += side
        // an empty field keeps what is stored; removing is its own action
        endpoint(side) { it.copy(password = if (text.isEmpty()) Password.Keep else Password.Set(text)) }
    }

    /** Opens an empty field instead of the stored password. */
    fun changePassword(side: TestedAddress) {
        changing += side
        endpoint(side) { it.copy(password = Password.Keep) }
    }

    fun removePassword(side: TestedAddress) {
        changing -= side
        required -= side
        stale -= side
        endpoint(side) { it.copy(password = Password.Clear) }
    }

    /** No user name and no password. Keeping the stored password later brings the stored user name back with it. */
    fun removeLogin(side: TestedAddress) {
        setUsername(side, "")
        removePassword(side)
        if (stored(side).isNotEmpty() || unreadable) stale += side
        persist()
    }

    /** Back to the stored password. */
    fun keepPassword(side: TestedAddress) {
        changing -= side
        required -= side
        val wholeLogin = stale.remove(side)
        endpoint(side) {
            it.copy(password = Password.Keep, username = if (wholeLogin) endpoint(baseline, side).username else it.username)
        }
    }

    fun passwordView(side: TestedAddress): PasswordView = when {
        needsRetype(side) || lacksPassword(side) -> PasswordView.RETYPE
        endpoint(side).password == Password.Clear -> PasswordView.REMOVED
        side !in changing && endpoint(side).password == Password.Keep && stored(side).isNotEmpty() -> PasswordView.SAVED
        else -> PasswordView.FIELD
    }

    /** Whether there is a stored password to go back to. */
    fun hasStoredPassword(side: TestedAddress): Boolean = stored(side).isNotEmpty()

    /** Whether "keep the saved password" leads back to something. */
    fun offersKeep(side: TestedAddress): Boolean =
        (hasStoredPassword(side) || unreadable && endpoint(side).password != Password.Keep) && !keptStaysAsked(side)

    /**
     * Whether a save would ask for the password again after keeping: a login which was unreadable never follows a
     * changed address or user name by itself.
     */
    private fun keptStaysAsked(side: TestedAddress): Boolean {
        val base = original?.takeIf { wasUnreadable } ?: return false
        var kept = endpoint(side).copy(password = Password.Keep)
        // keeping brings the stored user name back
        if (side in stale) kept = kept.copy(username = endpoint(baseline, side).username)
        val form = if (side == TestedAddress.REMOTE) draft.copy(remote = kept) else draft.copy(local = kept)
        return movesLogin(base, form.applyTo(ServerUtil.copyOf(base)))
    }

    /** Whether the password which is waited for was there before: one which was never entered is not asked "again". */
    fun asksAgain(side: TestedAddress): Boolean = needsRetype(side) || wasUnreadable

    /** Whether there is a password, saved or waited for, to remove. */
    fun offersRemove(side: TestedAddress): Boolean = when (passwordView(side)) {
        PasswordView.SAVED -> true
        PasswordView.RETYPE -> hasStoredPassword(side) || side in required || unreadable
        PasswordView.FIELD -> hasStoredPassword(side)
        PasswordView.REMOVED -> false
    }

    private val unreadable: Boolean get() = original?.hasUnreadableLogin() == true

    /** A user name is stored, or typed over an unreadable login, and there is no password to go with it. */
    private fun lacksPassword(side: TestedAddress): Boolean {
        if (original == null || endpoint(side).password != Password.Keep || stored(side).isNotEmpty()) return false
        return endpoint(baseline, side).username.isNotEmpty() || unreadable && endpoint(side).username.isNotBlank()
    }

    private val shownSides: List<TestedAddress>
        get() = if (draft.localDiffers) TestedAddress.values().toList() else listOf(TestedAddress.REMOTE)

    /**
     * The sides whose password must be typed or removed before [edited] is stored over [base], whose login is or was
     * unreadable: an old password must never go to a new address once it can be read, and a new one typed for one
     * address must not leave the other without.
     */
    private fun untypedSides(base: ServerInfo, edited: ServerInfo): List<TestedAddress> {
        val sealed = base.hasUnreadableLogin()
        val typed = sealed && shownSides.any { endpoint(it).password != Password.Keep }
        if (!typed && !movesLogin(base, edited)) return emptyList()
        val before = ServerDraft.from(base)
        return shownSides.filter {
            val has = endpoint(before, it).username.isNotEmpty() || endpoint(it).username.isNotBlank()
            val kept = if (it == TestedAddress.REMOTE) base.remoteServerPassword else base.localServerPassword
            endpoint(it).password == Password.Keep && has && (sealed || !kept.isNullOrEmpty())
        }
    }

    private fun needsRetype(side: TestedAddress) = side in required && endpoint(side).password == Password.Keep

    /** The stored password would be sent somewhere else, or less protected, than what it was stored for. */
    fun passwordMoves(side: TestedAddress): Boolean {
        val now = endpoint(side)
        if (now.password != Password.Keep || needsRetype(side) || stored(side).isEmpty()) return false
        val was = endpoint(baseline, side)
        val host = host(now.url)
        return host.isNotEmpty() &&
            (host != host(was.url) || now.port.trim() != was.port.trim() || was.secure && !now.secure)
    }

    /** Whether "always use this address" is offered: only a server that had it on can turn it off. */
    val offersUseOnlyLocal: Boolean get() = baseline.useOnlyLocal || draft.useOnlyLocal

    /** The login of this address would travel unencrypted over the internet. */
    fun isPlainPublic(side: TestedAddress): Boolean {
        val field = if (side == TestedAddress.REMOTE) ServerDraftValidator.Field.REMOTE_ADDRESS
        else ServerDraftValidator.Field.LOCAL_ADDRESS
        return validate().any { it.field == field && it.code == ServerDraftValidator.Code.HTTP_PUBLIC }
    }

    /** Judges [fields] alone, as for a step of a form filled in over several screens; false shows their errors. */
    fun check(fields: Set<ServerDraftValidator.Field>): Boolean {
        commitAddresses()
        issues = validate().filter { it.field in fields }
        if (issues.any { it.blocks }) {
            showErrors()
            return false
        }
        changed()
        return true
    }

    /** Tests the addresses of the form, or [only] that one. */
    fun test(only: TestedAddress? = null) {
        if (finished != null || testing != null) return
        commitAddresses()
        results = emptyMap()
        codeAsk = null
        val sides = only?.let { listOf(it) }
            ?: if (draft.localDiffers) TestedAddress.values().toList() else listOf(TestedAddress.REMOTE)
        // a test needs no name
        issues = validate(homeMayStay = false).filter { it.field != ServerDraftValidator.Field.NAME }
        if (only == TestedAddress.REMOTE) issues = issues.filter {
            it.field == ServerDraftValidator.Field.REMOTE_ADDRESS || it.field == ServerDraftValidator.Field.REMOTE_PORT
        }
        when {
            issues.any { it.blocks } -> showErrors()
            // an unreadable password which was not typed again: there is nothing to sign in with
            sides.any { needsRetype(it) || unreadable && lacksPassword(it) } -> tell(EditorNotice.ENTER_PASSWORD)
            else -> run(sides)
        }
    }

    fun cancelTest() {
        if (testing == null) return
        env.cancelTest()
        testing = null
        changed()
    }

    /** Runs the test which asked for a code again, with [code]. */
    fun submitCode(code: String) {
        if (codeAsk == null || testing != null) return
        codeAsk = null
        run(waitingSides, code)
    }

    /** A test succeeded without a code at a server which also takes one. */
    val offersCode: Boolean
        get() = testing == null && codeAsk == null && offeringSides().isNotEmpty()

    private fun offeringSides() =
        TestedAddress.values().filter { (results[it] as? ConnectionTestResult.Ok)?.codeOffered == true }

    /** The user chose to sign in with a code. */
    fun offerCode() {
        if (!offersCode) return
        waitingSides = offeringSides()
        codeAsk = ConnectionTestResult.CodeNeeded(wrong = false)
        changed()
    }

    fun cancelCode() {
        if (codeAsk == null) return
        codeAsk = null
        changed()
    }

    private fun run(sides: List<TestedAddress>, code: String? = null) {
        val side = sides.first()
        testing = side
        changed()
        env.test(draft, original, side, code) { result ->
            results = results + (side to result)
            testing = null
            if (result is ConnectionTestResult.CodeNeeded) {
                codeAsk = result
                waitingSides = sides
                changed()
            } else if (sides.size > 1) run(sides.drop(1)) else changed()
        }
    }

    fun save() = save(asNew = false)

    private fun save(asNew: Boolean) {
        if (finished != null) return
        cancelTest()
        commitAddresses()
        val wanted = id?.takeUnless { asNew }
        val current = wanted?.let { env.find(it, name) }
        if (current != null) takeOver(current)
        issues = validate()
        if (issues.any { it.blocks }) return showErrors()
        if (wanted != null && current == null) {
            step = EditorStep.GONE
            return changed()
        }
        val base = current ?: original
        // without the stored server there is no password to keep
        if (base == null) for (side in shownSides) {
            val had = side in hadPassword || wasUnreadable && endpoint(side).username.isNotBlank()
            if (had && endpoint(side).password == Password.Keep) required += side
        }
        if (shownSides.any { needsRetype(it) }) return tell(EditorNotice.ENTER_PASSWORD)

        val edited = draft.applyTo(if (base != null) ServerUtil.copyOf(base) else ServerInfo())
        if (base != null && wasUnreadable) {
            val untyped = untypedSides(base, edited)
            if (untyped.isNotEmpty()) {
                // one which can be read by now is only sent on by choice
                if (!base.hasUnreadableLogin()) required += untyped
                return tell(EditorNotice.ENTER_PASSWORD)
            }
            val typed = shownSides.any { endpoint(it).password != Password.Keep }
            if (typed || movesLogin(base, edited)) edited.dropSealedLogin()
        }
        val result = if (current != null) env.update(current.serverUniqueId, current.serverName, edited)
        else env.add(edited)
        when (result) {
            ServerUtil.Result.OK -> {
                finished = true
                storedAs = edited
                env.saved(current, edited)
            }
            ServerUtil.Result.DUPLICATE_NAME -> {
                issues = issues + ServerDraftValidator.Issue(
                    ServerDraftValidator.Field.NAME, ServerDraftValidator.Code.DUPLICATE,
                )
                focus = ServerDraftValidator.Field.NAME
            }
            ServerUtil.Result.NOT_FOUND -> step = EditorStep.GONE
            else -> return tell(EditorNotice.NOT_SAVED)
        }
        persist()
        changed()
    }

    /** Whether the user name or the password of [side] was edited since [base]. */
    private fun loginEdited(side: TestedAddress, base: ServerDraft) = side in required ||
        endpoint(side).password != Password.Keep || endpoint(side).username != endpoint(base, side).username

    /**
     * Moves the form onto [server], the stored one by now. An edited user name with the password kept needs that
     * password typed when the stored login is another one: the two are never put together from different versions.
     */
    private fun takeOver(server: ServerInfo) {
        val before = original
        val logins = TestedAddress.values().filter { loginEdited(it, baseline) }.toSet()
        val moved = logins.filter {
            endpoint(it).password == Password.Keep && (before == null || login(before, it) != login(server, it))
        }
        original = server
        wasUnreadable = wasUnreadable || server.hasUnreadableLogin()
        val fresh = ServerDraft.from(server)
        draft = draft.rebased(baseline, fresh, logins)
        baseline = fresh
        for (side in TestedAddress.values()) if (stored(side).isNotEmpty()) hadPassword += side
        for (side in moved) if (stored(side).isNotEmpty()) {
            required += side
            stale += side
        }
    }

    private fun login(server: ServerInfo, side: TestedAddress) =
        if (side == TestedAddress.REMOTE) server.remoteServerUsername.orEmpty() to server.remoteServerPassword.orEmpty()
        else server.localServerUsername.orEmpty() to server.localServerPassword.orEmpty()

    private fun showErrors() {
        focus = issues.firstOrNull { it.blocks }?.field
        changed()
    }

    fun focusShown() {
        focus = null
    }

    /** The answer yes to [EditorStep.GONE]. */
    fun addAsNew() {
        step = EditorStep.NONE
        save(asNew = true)
    }

    fun close() {
        if (finished != null) return
        if (isDirty) step = EditorStep.DISCARD else finished = false
        persist()
        changed()
    }

    fun discard() {
        step = EditorStep.NONE
        finished = false
        cancelTest()
        persist()
        changed()
    }

    fun dismiss() {
        step = EditorStep.NONE
        persist()
        changed()
    }

    fun noticeShown() {
        notice = null
    }

    private fun tell(what: EditorNotice) {
        notice = what
        persist()
        changed()
    }

    private fun validate(homeMayStay: Boolean = true) =
        ServerDraftValidator.validate(draft, baseline.takeUnless { isNew }, homeMayStay)

    private fun commitAddresses() {
        commitAddress(TestedAddress.REMOTE)
        if (draft.localDiffers) commitAddress(TestedAddress.LOCAL)
    }

    private fun stored(side: TestedAddress): String = when (side) {
        TestedAddress.REMOTE -> original?.remoteServerPassword
        TestedAddress.LOCAL -> original?.localServerPassword
    }.orEmpty()

    private fun endpoint(of: ServerDraft, side: TestedAddress) =
        if (side == TestedAddress.REMOTE) of.remote else of.local

    private fun endpoint(side: TestedAddress) = endpoint(draft, side)

    private fun endpoint(side: TestedAddress, change: (Endpoint) -> Endpoint) = edit {
        if (side == TestedAddress.REMOTE) it.copy(remote = change(it.remote)) else it.copy(local = change(it.local))
    }

    private fun host(url: String): String =
        ((ServerAddressParser.parse(url) as? ServerAddressParser.Result.Ok)?.address?.host ?: url.trim())
            .lowercase().removeSuffix(".")

    private fun edit(change: (ServerDraft) -> ServerDraft) {
        if (finished != null) return
        val next = change(draft)
        if (next != draft) {
            draft = next
            // a result is of what was tested
            cancelTest()
            results = emptyMap()
            codeAsk = null
            issues = emptyList()
        }
        persist()
        changed()
    }

    private fun persist() {
        val json = JSONObject()
            .put("form", write(draft, baseline))
            .put("base", write(baseline, null))
            .put("step", step.name)
            .put("networkName", networkName)
            .put("unreadable", wasUnreadable)
        for (side in TestedAddress.values()) {
            val typed = endpoint(side).password
            json.put(
                side.name,
                JSONObject()
                    .put("clear", typed == Password.Clear)
                    .put("typed", typed is Password.Set || side in required)
                    .put("changing", side in changing)
                    .put("had", side in hadPassword)
                    .put("stale", side in stale),
            )
        }
        finished?.let { json.put("finished", it) }
        state[KEY] = json.toString()
    }

    /** [form] without its passwords; with [base], an address that is the one of [base] is only noted as such. */
    private fun write(form: ServerDraft, base: ServerDraft?): JSONObject {
        fun endpoint(it: Endpoint, baseUrl: String?) = JSONObject()
            .put("sameUrl", it.url == baseUrl)
            // a null leaves the key out
            .put("url", it.url.takeIf(::mayBeSaved))
            .put("port", it.port)
            .put("secure", it.secure)
            // a folder pasted as "user:password@host/folder" is not saved with the password
            .put("directory", it.directory.substringAfterLast('@'))
            .put("username", it.username)
            .put("signIn", it.signIn.name)
        return JSONObject()
            .put("name", form.name)
            .put("remote", endpoint(form.remote, base?.remote?.url))
            .put("local", endpoint(form.local, base?.local?.url))
            .put("localDiffers", form.localDiffers)
            .put("useOnlyLocal", form.useOnlyLocal)
            .put("ssids", JSONArray(form.ssids))
    }

    /** False for an address that holds a password, or a half typed URL that may still turn out to hold one. */
    private fun mayBeSaved(url: String): Boolean {
        if ('@' in url) return false
        val rest = url.substringAfter("://")
        val end = rest.indexOfAny(charArrayOf('/', '?', '#'))
        val authority = if (end < 0) rest else rest.substring(0, end)
        // a user name cannot start with a bracket
        if (authority.startsWith("[") || ':' !in authority) return true
        // "name:1234" can still be followed by "@": only a path says that it was a port
        return end >= 0 && authority.substringAfterLast(':').all { it.isDigit() }
    }

    /** [fallback] gives the addresses that were too doubtful to save. */
    private fun read(o: JSONObject, base: ServerDraft?, fallback: ServerDraft?): ServerDraft {
        fun endpoint(e: JSONObject, baseUrl: String?, other: String?) = Endpoint(
            url = when {
                e.getBoolean("sameUrl") && baseUrl != null -> baseUrl
                e.has("url") -> e.getString("url")
                else -> other.orEmpty()
            },
            port = e.getString("port"),
            secure = e.getBoolean("secure"),
            directory = e.getString("directory"),
            username = e.getString("username"),
            signIn = SignInMethod.valueOf(e.getString("signIn")),
        )
        val ssids = o.getJSONArray("ssids")
        return ServerDraft(
            o.getString("name"),
            endpoint(o.getJSONObject("remote"), base?.remote?.url, fallback?.remote?.url),
            o.getBoolean("localDiffers"),
            endpoint(o.getJSONObject("local"), base?.local?.url, fallback?.local?.url),
            o.getBoolean("useOnlyLocal"),
            List(ssids.length()) { ssids.getString(it) },
        )
    }

    /** False when there is nothing saved. */
    private fun restore(): Boolean {
        val json = state[KEY]?.let { runCatching { JSONObject(it) }.getOrNull() } ?: return false
        val stored = id?.let { env.find(it, name) }
        original = stored
        wasUnreadable = json.optBoolean("unreadable") || stored?.hasUnreadableLogin() == true
        val fresh = stored?.let { ServerDraft.from(it) }
        val base = read(json.getJSONObject("base"), null, fresh ?: ServerDraft.create())
        baseline = base
        var form = read(json.getJSONObject("form"), base, null)
        for (side in TestedAddress.values()) {
            val o = json.getJSONObject(side.name)
            if (o.getBoolean("typed")) required += side
            if (o.getBoolean("changing")) changing += side
            if (o.getBoolean("had")) hadPassword += side
            if (o.getBoolean("stale")) stale += side
            if (o.getBoolean("clear")) {
                form = if (side == TestedAddress.REMOTE) form.copy(remote = form.remote.copy(password = Password.Clear))
                else form.copy(local = form.local.copy(password = Password.Clear))
            }
        }
        draft = form
        if (fresh != null) {
            // what the store held before the process died is not known: an edited user name needs its password again
            val logins = TestedAddress.values().filter { loginEdited(it, base) }.toSet()
            draft = form.rebased(base, fresh, logins)
            baseline = fresh
            for (side in logins) {
                val renamed = endpoint(side).username != endpoint(base, side).username ||
                    endpoint(fresh, side).username != endpoint(base, side).username
                if (renamed && endpoint(side).password == Password.Keep && (stored(side).isNotEmpty() || side in hadPassword)) {
                    required += side
                    stale += side
                }
            }
            // read since: the form which moved must not take it along unseen
            val now = original
            if (now != null && wasUnreadable && !now.hasUnreadableLogin()) {
                required += untypedSides(now, draft.applyTo(ServerUtil.copyOf(now)))
            }
        }
        step = EditorStep.valueOf(json.getString("step"))
        networkName = json.getString("networkName")
        if (json.has("finished")) finished = json.getBoolean("finished")
        return true
    }

    private companion object {
        const val KEY = "server_editor"
    }
}
