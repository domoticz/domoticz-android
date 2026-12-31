package nl.hnogames.domoticz.security

/**
 * A file which was picked while the app is locked, kept until it is unlocked. It is run once. The host writes [code]
 * and [uri] into its saved state and gives them back after it was made again.
 */
class HeldResult(code: Int = 0, uri: String? = null) {
    var code = code
        private set

    var uri = uri
        private set

    /** A newer result takes the place of an older one. */
    fun hold(code: Int, uri: String) {
        this.code = code
        this.uri = uri
    }

    /** Runs [run] with what is held, unless the app is [locked]. */
    fun release(locked: Boolean, run: (code: Int, uri: String) -> Unit) {
        val held = uri ?: return
        if (locked) return
        // forgotten first: what runs may show a screen and come back here
        uri = null
        run(code, held)
    }
}
