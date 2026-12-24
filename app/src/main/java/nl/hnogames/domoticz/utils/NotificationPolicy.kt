package nl.hnogames.domoticz.utils

/** Which incoming messages are shown. */
object NotificationPolicy {
    /**
     * False when notifications are off or the message is muted. A null list means nothing was ever muted.
     * The mute list offers the title, or the text for a message titled with the app name, and older mutes hold
     * the text: both are matched.
     */
    @JvmStatic
    fun shouldShow(enabled: Boolean, muted: List<String>?, title: String?, text: String?, appName: String): Boolean {
        if (!enabled) return false
        if (muted == null) return true
        return text !in muted && (title == appName || title !in muted)
    }
}
