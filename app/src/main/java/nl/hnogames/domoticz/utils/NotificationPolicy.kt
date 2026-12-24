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

    /** The notification id, also the request code of its tap: one per text unless the user keeps only the latest. */
    @JvmStatic
    fun notificationId(overwrite: Boolean, text: String, latestOnly: Int): Int =
        if (overwrite) latestOnly else text.hashCode()

    /** The priority of a push, -2 to 2 on the server; 0 when missing or unreadable. */
    @JvmStatic
    fun priority(value: String?): Int = value?.trim()?.toIntOrNull() ?: 0

    /**
     * The priority to create the channels with. Android lets an app lower a channel's importance but never raise
     * it again, so a low priority message must not reach the channels: it is shown silently instead.
     */
    @JvmStatic
    fun channelPriority(priority: Int): Int = maxOf(priority, 0)

    @JvmStatic
    fun isSilent(priority: Int): Boolean = priority < 0

    /**
     * Whether the answer of the server may still replace the plain notification [id]: only while it is shown, or a
     * notification the user stopped or swiped away would come back. [shown] is null when that cannot be told. Not
     * when a newer notification took the id meanwhile ([latest] is false), as with "latest only".
     */
    @JvmStatic
    fun mayReplace(shown: IntArray?, id: Int, latest: Boolean): Boolean = latest && shown != null && id in shown

    /**
     * [sound] comes first and on the calling thread. [showPlain] follows at once, so an alarm can be stopped while the
     * server has not answered; [withDevice] then asks for the device and replaces it. A sound that fails does not lose
     * the notification: the class name of what it threw is returned, to be logged.
     */
    @JvmStatic
    fun present(withDevice: Boolean, sound: Runnable, showPlain: Runnable, showWithDevice: Runnable): String? {
        val failed = runCatching { sound.run() }.exceptionOrNull()?.javaClass?.simpleName
        showPlain.run()
        if (withDevice) showWithDevice.run()
        return failed
    }
}

/** Which notification took an id last. Posting goes through here, so an older one never lands on a newer one. */
class NotificationTickets {
    private val latest = HashMap<Int, Long>()
    private var next = 0L

    /** A new notification takes [id]. */
    @Synchronized
    fun take(id: Int): Long = (++next).also { latest[id] = it }

    /** Posts the plain notification of one [present]. */
    fun interface Poster {
        fun post(notify: Runnable)
    }

    /** Replaces it once the server has answered, see [replace]. */
    fun interface Replacer {
        fun replace(shown: IntArray?, notify: Runnable)
    }

    fun interface Plain {
        fun show(poster: Poster)
    }

    fun interface WithDevice {
        fun show(replacer: Replacer)
    }

    /** [NotificationPolicy.present] for a new notification under [id]; both ways of showing it share one ticket. */
    fun present(id: Int, withDevice: Boolean, sound: Runnable, plain: Plain, device: WithDevice): String? {
        val ticket = take(id)
        return NotificationPolicy.present(
            withDevice, sound,
            { plain.show { notify -> post(id, ticket, notify) } },
            { device.show { shown, notify -> replace(id, ticket, shown, notify) } },
        )
    }

    /** Runs [post] unless a newer notification took [id]. */
    @Synchronized
    fun post(id: Int, ticket: Long, post: Runnable) {
        if (latest[id] == ticket) post.run()
    }

    /** Runs [post] when the answer for [ticket] may still replace what is shown, see [NotificationPolicy.mayReplace]. */
    @Synchronized
    fun replace(id: Int, ticket: Long, shown: IntArray?, post: Runnable) {
        if (NotificationPolicy.mayReplace(shown, id, latest[id] == ticket)) post.run()
    }
}
