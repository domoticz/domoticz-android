package nl.hnogames.domoticz.ui.onboarding

import nl.hnogames.domoticz.ui.servers.ConnectionTestResult
import nl.hnogames.domoticz.ui.servers.EditorStep
import nl.hnogames.domoticz.ui.servers.PasswordView
import nl.hnogames.domoticz.ui.servers.ServerDraftValidator.Field
import nl.hnogames.domoticz.ui.servers.ServerEditorController
import nl.hnogames.domoticz.ui.servers.ServerEditorEnv
import nl.hnogames.domoticz.ui.servers.ServerEditorState
import nl.hnogames.domoticz.ui.servers.TestedAddress
import nl.hnogames.domoticzapi.Containers.ServerInfo
import nl.hnogames.domoticzapi.Utils.ServerUtil
import org.json.JSONObject

/** What onboarding needs from the app on top of what the server editor needs. */
interface OnboardingEnv : ServerEditorEnv {
    /** A copy of the server in use, which is a blank one on a new install. */
    fun active(): ServerInfo?

    /** The stored servers. */
    fun servers(): List<ServerInfo>

    /** Makes a stored server the one in use. */
    fun activate(server: ServerInfo)

    /** Switches a stored server on; false when that could not be stored. */
    fun enable(server: ServerInfo): Boolean

    /** The stored server list could not be read: nothing is written until it is replaced in the server list. */
    fun listDamaged(): Boolean

    /** Whether the app has a server to start with. */
    fun setCompleted(done: Boolean)
}

enum class OnboardingStep { WELCOME, ADDRESS, LOGIN, TEST, HOME, DONE }

/**
 * The steps of the first start. The form of the server is a [ServerEditorController], so that validation, passwords,
 * the saved state and the saving are those of the server editor. Nothing is stored before a test of the address
 * succeeded or the user chose to save anyway.
 */
class OnboardingController(
    private val state: ServerEditorState,
    private val env: OnboardingEnv,
    private val defaultName: String,
    private val demoName: String,
    private val changed: () -> Unit = {},
) {
    var step = OnboardingStep.WELCOME
        private set

    /** Set when onboarding is done: false when the user gave up. */
    var finished: Boolean? = null
        private set

    /** The server on its way is the demo server. */
    var demo = false
        private set

    /** The form; null until a way to connect was chosen. */
    var editor: ServerEditorController? = null
        private set

    private var started = false
    private var session = 0

    /** The stored server the form edits; null for a new one. */
    private var targetId: String? = null
    private var targetName: String? = null

    /** The test of the first address succeeded. */
    val passed: Boolean
        get() = editor?.let { it.testing == null && it.results[TestedAddress.REMOTE] is ConnectionTestResult.Ok } == true

    val listDamaged: Boolean get() = env.listDamaged()

    fun start() {
        if (started) return
        started = true
        restore()
    }

    fun connect() {
        if (finished != null) return
        // what was typed before going back is still there
        if (editor == null || demo || editor?.finished != null) {
            demo = false
            open(env.active()?.takeIf(::isUsable))
        }
        go(OnboardingStep.ADDRESS)
    }

    fun tryDemo() {
        if (finished != null) return
        val stored = env.servers().filter(::isDemo)
        val existing = stored.firstOrNull { it.isEnabled } ?: stored.firstOrNull()
        // a switched off server is never used: it is switched on first
        if (existing != null && enable(existing)) {
            env.activate(existing)
            env.setCompleted(true)
            return finish(true)
        }
        demo = true
        val form = open(null, demoName)
        val side = TestedAddress.REMOTE
        form.setAddress(side, DEMO_HOST)
        form.setUsername(side, DEMO_LOGIN)
        form.setPassword(side, DEMO_PASSWORD)
        test()
    }

    private fun enable(server: ServerInfo): Boolean {
        if (server.isEnabled) return true
        // an update keeps the stored flag, so it has its own call
        if (!env.enable(server)) return false
        server.isEnabled = true
        return true
    }

    fun next() {
        if (finished != null) return
        val form = editor
        when (step) {
            OnboardingStep.ADDRESS ->
                if (form?.check(setOf(Field.NAME, Field.REMOTE_ADDRESS, Field.REMOTE_PORT)) == true) go(OnboardingStep.LOGIN)
            OnboardingStep.LOGIN -> test()
            OnboardingStep.TEST -> if (passed) store()
            OnboardingStep.HOME -> {
                form?.save()
                // the server is gone by now: the user asked to save, so it is added
                if (form?.step == EditorStep.GONE) form.addAsNew()
                if (form?.finished == true) go(OnboardingStep.DONE) else changed()
            }
            OnboardingStep.DONE -> finish(true)
            OnboardingStep.WELCOME -> Unit
        }
    }

    /** The server has no login: nothing of an earlier one is sent. */
    fun withoutLogin() {
        val form = editor ?: return
        form.removeLogin(TestedAddress.REMOTE)
        test()
    }

    /** Runs the test of the first address (again). A password that has to be typed again is asked for first. */
    fun test() {
        val form = editor ?: return
        if (finished != null) return
        form.cancelTest()
        form.test(TestedAddress.REMOTE)
        go(
            when {
                form.passwordView(TestedAddress.REMOTE) == PasswordView.RETYPE -> OnboardingStep.LOGIN
                form.issues.any { it.blocks } -> OnboardingStep.ADDRESS
                else -> OnboardingStep.TEST
            },
        )
    }

    fun saveAnyway() {
        if (finished == null && step == OnboardingStep.TEST && editor?.testing == null) store()
    }

    fun changeAddress() = leaveTest(OnboardingStep.ADDRESS)

    fun changeLogin() = leaveTest(OnboardingStep.LOGIN)

    private fun leaveTest(to: OnboardingStep) {
        if (step != OnboardingStep.TEST) return
        editor?.cancelTest()
        go(to)
    }

    /** Leaves the home address for later. */
    fun skip() {
        if (step == OnboardingStep.HOME) go(OnboardingStep.DONE)
    }

    fun back() {
        if (finished != null) return
        when (step) {
            OnboardingStep.WELCOME -> finish(false)
            OnboardingStep.ADDRESS -> go(OnboardingStep.WELCOME)
            OnboardingStep.LOGIN -> go(OnboardingStep.ADDRESS)
            OnboardingStep.TEST -> leaveTest(if (demo) OnboardingStep.WELCOME else OnboardingStep.LOGIN)
            // the server is stored by now
            OnboardingStep.HOME -> go(OnboardingStep.DONE)
            OnboardingStep.DONE -> finish(true)
        }
    }

    /** A backup was restored. With [notice] there is something to read first, so onboarding does not end by itself. */
    fun imported(notice: Boolean) {
        if (finished != null) return
        editor?.cancelTest()
        editor = null
        demo = false
        val usable = env.active()?.takeIf(::isUsable)
            ?: env.servers().firstOrNull { it.isEnabled && isUsable(it) }?.also { env.activate(it) }
        env.setCompleted(usable != null)
        when {
            usable == null -> {
                open(null)
                go(OnboardingStep.ADDRESS)
            }
            notice -> go(OnboardingStep.DONE)
            else -> finish(true)
        }
    }

    private fun store() {
        val form = editor ?: return
        form.save()
        // the server that was edited is gone: the user asked to save, so it is added
        if (form.finished == null && form.step == EditorStep.GONE) form.addAsNew()
        val stored = form.storedAs
        if (form.finished == true && stored != null) {
            env.setCompleted(true)
            if (demo) return go(OnboardingStep.DONE)
            open(stored)
            go(OnboardingStep.HOME)
        } else if (form.passwordView(TestedAddress.REMOTE) == PasswordView.RETYPE) {
            go(OnboardingStep.LOGIN)
        } else if (form.issues.any { it.blocks }) {
            go(OnboardingStep.ADDRESS)
        } else {
            changed()
        }
    }

    /** A new form over [target], or for a new server named [newName] (made unique). */
    private fun open(target: ServerInfo?, newName: String = defaultName): ServerEditorController {
        editor?.cancelTest()
        session++
        targetId = target?.serverUniqueId
        targetName = target?.serverName
        val form = form()
        editor = form
        form.start(targetId, targetName)
        if (form.draft.name.isBlank()) form.setName(freeName(newName))
        return form
    }

    private fun form(): ServerEditorController {
        val prefix = "onboarding_$session/"
        val own = object : ServerEditorState {
            override fun get(key: String): String? = state[prefix + key]
            override fun set(key: String, value: String?) {
                state[prefix + key] = value
            }
        }
        val target = object : ServerEditorEnv by env {
            /** A new server takes the place of the blank one of a new install, and is used right away. */
            override fun add(server: ServerInfo): ServerUtil.Result {
                val blank = env.active()?.takeUnless(::isUsable)
                val result = if (blank != null) env.update(blank.serverUniqueId, blank.serverName.orEmpty(), server)
                else env.add(server)
                if (result == ServerUtil.Result.OK) env.activate(server)
                return result
            }
        }
        return ServerEditorController(own, target) { changed() }
    }

    private fun freeName(wanted: String): String {
        val taken = env.servers().filter(::isUsable).map { it.serverName.orEmpty().trim().lowercase() }.toSet()
        var name = wanted
        var n = 2
        while (name.lowercase() in taken) name = "$wanted ${n++}"
        return name
    }

    private fun isUsable(server: ServerInfo) =
        !server.remoteServerUrl.isNullOrBlank() || !server.localServerUrl.isNullOrBlank()

    private fun isDemo(server: ServerInfo) =
        server.remoteServerUrl == DEMO_HOST && server.remoteServerUsername == DEMO_LOGIN

    private fun go(to: OnboardingStep) {
        step = to
        persist()
        changed()
    }

    private fun finish(done: Boolean) {
        editor?.cancelTest()
        finished = done
        persist()
        changed()
    }

    private fun persist() {
        val json = JSONObject()
            .put("step", step.name)
            .put("demo", demo)
            .put("session", session)
            .put("form", editor != null)
        // a null leaves the key out
        json.put("id", targetId).put("name", targetName)
        finished?.let { json.put("finished", it) }
        state[KEY] = json.toString()
    }

    private fun restore() {
        val json = state[KEY]?.let { runCatching { JSONObject(it) }.getOrNull() } ?: return
        step = OnboardingStep.valueOf(json.getString("step"))
        demo = json.getBoolean("demo")
        session = json.getInt("session")
        targetId = if (json.has("id")) json.getString("id") else null
        targetName = if (json.has("name")) json.getString("name") else null
        if (json.has("finished")) finished = json.getBoolean("finished")
        if (!json.getBoolean("form")) return
        val form = form()
        editor = form
        form.start(targetId, targetName)
        // the one password the app knows itself
        if (demo && form.finished == null) form.setPassword(TestedAddress.REMOTE, DEMO_PASSWORD)
        // the result was lost with the process
        if (step == OnboardingStep.TEST && finished == null) test()
    }

    companion object {
        /** The step whose card holds [field]: an error can only be shown there. */
        fun stepOf(field: Field): OnboardingStep = when (field) {
            Field.NAME, Field.REMOTE_ADDRESS, Field.REMOTE_PORT -> OnboardingStep.ADDRESS
            Field.LOCAL_ADDRESS, Field.LOCAL_PORT -> OnboardingStep.HOME
        }

        private const val KEY = "onboarding"

        /** The public demo server of Domoticz, with its published login. */
        private const val DEMO_HOST = "gandalf.domoticz.com"
        private const val DEMO_LOGIN = "demo"
        private const val DEMO_PASSWORD = "@domoticz"
    }
}
