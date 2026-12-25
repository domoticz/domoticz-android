package nl.hnogames.domoticz.ui.signin

/** What to do when a server turns out to wait for a two-factor code. */
enum class SignInAction { PROMPT, NOTIFY, NOTHING }

/** Decides about the one prompt and the one notification of a sign-in. No Android in here. */
class SignInDesk {
    /** The server which is being asked about. */
    var prompting: String? = null
        private set
    private val closed = HashSet<String>()

    /**
     * [onScreen]: the main screen is in front. A [background] request never prompts. [claimNotice] is true only the
     * first time for one wait of a server. Nothing while the app is [locked]: it is asked again after the unlock.
     */
    fun needed(
        server: String, background: Boolean, onScreen: Boolean, claimNotice: () -> Boolean, locked: Boolean = false,
    ): SignInAction {
        if (locked) return SignInAction.NOTHING
        if (background || !onScreen) return if (claimNotice()) SignInAction.NOTIFY else SignInAction.NOTHING
        if (prompting != null || server in closed) return SignInAction.NOTHING
        prompting = server
        return SignInAction.PROMPT
    }

    /** The user cancelled: no new prompt until they ask. */
    fun cancelled(server: String) {
        closed.add(server)
        prompting = null
    }

    fun signedIn(server: String) {
        closed.remove(server)
        prompting = null
    }

    /** The server no longer waits for a code, without the user having signed in here. */
    fun settled(server: String) {
        closed.remove(server)
        if (prompting == server) prompting = null
    }

    /** The prompt is gone without an answer of the user, or could not be shown. */
    fun dropped() {
        prompting = null
    }

    /** The user asks to try again. */
    fun asked() {
        closed.clear()
    }
}
