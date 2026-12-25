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
    fun test(draft: ServerDraft, stored: ServerInfo?, tested: TestedAddress, done: (ConnectionTestResult) -> Unit)
    fun cancelTest()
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
    private var baseline = ServerDraft.create()

    var draft: ServerDraft = ServerDraft.create()
        private set
    private val changing = mutableSetOf<TestedAddress>()
    private val retype = mutableSetOf<TestedAddress>()

    /** The sides that had a stored password, so that losing the server does not turn "keep" into "empty". */
    private val hadPassword = mutableSetOf<TestedAddress>()

    var issues: List<ServerDraftValidator.Issue> = emptyList()
        private set
    var step = EditorStep.NONE
        private set
    var notice: EditorNotice? = null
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

    var testing: TestedAddress? = null
        private set
    var results: Map<TestedAddress, ConnectionTestResult> = emptyMap()
        private set

    val isNew: Boolean get() = id == null

    val isDirty: Boolean
        get() = draft != baseline || retype.isNotEmpty()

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
            retype -= side
        }
        endpoint(side) { next }
    }

    fun setPort(side: TestedAddress, text: String) = endpoint(side) { it.copy(port = text) }
    fun setSecure(side: TestedAddress, on: Boolean) = endpoint(side) { it.withSecure(on) }
    fun setDirectory(side: TestedAddress, text: String) = endpoint(side) { it.copy(directory = text) }
    fun setUsername(side: TestedAddress, text: String) = endpoint(side) { it.copy(username = text) }
    fun setUseOnlyLocal(on: Boolean) = edit { it.copy(useOnlyLocal = on) }
    fun setLocalDiffers(on: Boolean) = edit { it.copy(localDiffers = on) }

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

    /** Fills in the network the phone is on; [ssid] as Android names it. */
    fun useCurrentNetwork(ssid: String?) {
        if (step != EditorStep.ADD_NETWORK) return
        val name = SsidRules.clean(ssid)
        // nothing to compare with: a name that is in the list already is told at the adding
        if (SsidRules.refusal(name, emptyList()) != null) networkRefusal = SsidRules.Refusal.UNKNOWN
        else {
            networkName = name
            networkRefusal = null
        }
        persist()
        changed()
    }

    fun addNetwork() {
        if (step != EditorStep.ADD_NETWORK) return
        val name = SsidRules.clean(networkName)
        networkRefusal = SsidRules.refusal(name, draft.ssids)
        if (networkRefusal != null) return changed()
        step = EditorStep.NONE
        edit { it.copy(ssids = it.ssids + name) }
    }

    fun removeNetwork(ssid: String) = edit { it.copy(ssids = it.ssids - ssid) }

    fun setPassword(side: TestedAddress, text: String) {
        // a field that shows nothing may report so: that changes nothing
        if (text == (endpoint(side).password as? Password.Set)?.value.orEmpty()) return
        retype -= side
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
        retype -= side
        endpoint(side) { it.copy(password = Password.Clear) }
    }

    /** Back to the stored password. */
    fun keepPassword(side: TestedAddress) {
        changing -= side
        retype -= side
        endpoint(side) { it.copy(password = Password.Keep) }
    }

    fun passwordView(side: TestedAddress): PasswordView = when {
        side in retype -> PasswordView.RETYPE
        endpoint(side).password == Password.Clear -> PasswordView.REMOVED
        side !in changing && endpoint(side).password == Password.Keep && stored(side).isNotEmpty() -> PasswordView.SAVED
        else -> PasswordView.FIELD
    }

    /** Whether there is a stored password to go back to. */
    fun hasStoredPassword(side: TestedAddress): Boolean = stored(side).isNotEmpty()

    /** The stored password would be sent to another host than the one it was stored for. */
    fun passwordMoves(side: TestedAddress): Boolean {
        if (endpoint(side).password != Password.Keep || side in retype || stored(side).isEmpty()) return false
        val now = host(endpoint(side).url)
        return now.isNotEmpty() && now != host(endpoint(baseline, side).url)
    }

    /** Whether "always use this address" is offered: only a server that had it on can turn it off. */
    val offersUseOnlyLocal: Boolean get() = baseline.useOnlyLocal || draft.useOnlyLocal

    /** The login of this address would travel unencrypted over the internet. */
    fun isPlainPublic(side: TestedAddress): Boolean {
        val field = if (side == TestedAddress.REMOTE) ServerDraftValidator.Field.REMOTE_ADDRESS
        else ServerDraftValidator.Field.LOCAL_ADDRESS
        return validate().any { it.field == field && it.code == ServerDraftValidator.Code.HTTP_PUBLIC }
    }

    fun test() {
        if (finished != null || testing != null) return
        commitAddresses()
        results = emptyMap()
        val sides = if (draft.localDiffers) TestedAddress.values().toList() else listOf(TestedAddress.REMOTE)
        // a test needs no name
        issues = validate().filter { it.field != ServerDraftValidator.Field.NAME }
        when {
            issues.any { it.blocks } -> changed()
            sides.any { it in retype } -> tell(EditorNotice.ENTER_PASSWORD)
            else -> run(sides)
        }
    }

    fun cancelTest() {
        if (testing == null) return
        env.cancelTest()
        testing = null
        changed()
    }

    private fun run(sides: List<TestedAddress>) {
        val side = sides.first()
        testing = side
        changed()
        env.test(draft, original, side) { result ->
            results = results + (side to result)
            testing = null
            if (sides.size > 1) run(sides.drop(1)) else changed()
        }
    }

    fun save() = save(asNew = false)

    private fun save(asNew: Boolean) {
        if (finished != null) return
        cancelTest()
        commitAddresses()
        issues = validate()
        if (issues.any { it.blocks }) return changed()
        val wanted = id?.takeUnless { asNew }
        val current = wanted?.let { env.find(it, name) }
        if (wanted != null && current == null) {
            step = EditorStep.GONE
            return changed()
        }
        val base = current ?: original
        // without the stored server there is no password to keep
        if (base == null) for (side in hadPassword) if (endpoint(side).password == Password.Keep) retype += side
        val sides = if (draft.localDiffers) TestedAddress.values().toList() else listOf(TestedAddress.REMOTE)
        if (sides.any { it in retype }) return tell(EditorNotice.ENTER_PASSWORD)

        val edited = draft.applyTo(if (base != null) ServerUtil.copyOf(base) else ServerInfo())
        val result = if (wanted != null) env.update(wanted, name, edited) else env.add(edited)
        when (result) {
            ServerUtil.Result.OK -> {
                finished = true
                env.saved(current, edited)
            }
            ServerUtil.Result.DUPLICATE_NAME -> issues = issues + ServerDraftValidator.Issue(
                ServerDraftValidator.Field.NAME, ServerDraftValidator.Code.DUPLICATE,
            )
            ServerUtil.Result.NOT_FOUND -> step = EditorStep.GONE
            else -> return tell(EditorNotice.NOT_SAVED)
        }
        persist()
        changed()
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

    private fun validate() =
        ServerDraftValidator.validate(draft, baseline.takeUnless { isNew })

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
            issues = emptyList()
        }
        persist()
        changed()
    }

    private fun persist() {
        val json = JSONObject()
            .put("name", draft.name)
            .put("remote", write(draft.remote, TestedAddress.REMOTE))
            .put("local", write(draft.local, TestedAddress.LOCAL))
            .put("localDiffers", draft.localDiffers)
            .put("useOnlyLocal", draft.useOnlyLocal)
            .put("ssids", JSONArray(draft.ssids))
            .put("step", step.name)
            .put("networkName", networkName)
        finished?.let { json.put("finished", it) }
        state[KEY] = json.toString()
    }

    private fun write(endpoint: Endpoint, side: TestedAddress) = JSONObject()
        .put("url", safe(endpoint.url))
        .put("port", endpoint.port)
        .put("secure", endpoint.secure)
        .put("directory", endpoint.directory)
        .put("username", endpoint.username)
        .put("signIn", endpoint.signIn.name)
        .put("clear", endpoint.password == Password.Clear)
        .put("typed", endpoint.password is Password.Set || side in retype)
        .put("changing", side in changing)
        .put("had", side in hadPassword)

    /** An address that may hold a password, as a URL with a login not yet split off, is not saved. */
    private fun safe(url: String): String = when {
        '@' in url -> ""
        ':' !in url -> url
        ServerAddressParser.parse(url) is ServerAddressParser.Result.Ok -> url
        else -> ""
    }

    /** False when there is nothing saved. */
    private fun restore(): Boolean {
        val json = state[KEY]?.let { runCatching { JSONObject(it) }.getOrNull() } ?: return false
        fun read(key: String, side: TestedAddress): Endpoint {
            val o = json.getJSONObject(key)
            if (o.getBoolean("typed")) retype += side
            if (o.getBoolean("changing")) changing += side
            if (o.getBoolean("had")) hadPassword += side
            return Endpoint(
                o.getString("url"), o.getString("port"), o.getBoolean("secure"), o.getString("directory"),
                o.getString("username"), if (o.getBoolean("clear")) Password.Clear else Password.Keep,
                SignInMethod.valueOf(o.getString("signIn")),
            )
        }
        original = id?.let { env.find(it, name) }
        original?.let { baseline = ServerDraft.from(it) }
        val ssids = json.getJSONArray("ssids")
        draft = ServerDraft(
            json.getString("name"), read("remote", TestedAddress.REMOTE), json.getBoolean("localDiffers"),
            read("local", TestedAddress.LOCAL), json.getBoolean("useOnlyLocal"),
            List(ssids.length()) { ssids.getString(it) },
        )
        step = EditorStep.valueOf(json.getString("step"))
        networkName = json.getString("networkName")
        if (json.has("finished")) finished = json.getBoolean("finished")
        return true
    }

    private companion object {
        const val KEY = "server_editor"
    }
}
