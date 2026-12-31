package nl.hnogames.domoticz.ui.message

/** Where a message goes, what it replaces and how long it stays. */
object MessageRules {
    const val SHORT = 4_000
    const val LONG = 7_000
    const val WITH_ACTION = 10_000

    /** Snackbar.LENGTH_INDEFINITE. */
    const val STICKY = -2

    enum class Place { NOWHERE, TOAST, SHEET, SCREEN }

    enum class Replace { SHOW, KEEP, TOAST }

    fun duration(message: AppMessage): Int = when {
        message.sticky -> STICKY
        message.hasAction -> WITH_ACTION
        message.long -> LONG
        else -> SHORT
    }

    /**
     * Whether the app lock holds messages back. An exempt screen in front is not locked, the lock screen is. Else the
     * lock of the app counts once one of its screens was open in this process: without any, toasts of widgets, tiles
     * and NFC tags would vanish.
     */
    fun locked(exemptInFront: Boolean, lockInFront: Boolean, screenSeen: Boolean, appLocked: Boolean): Boolean =
        !exemptInFront && (lockInFront || screenSeen && appLocked)

    /**
     * [locked]: the app lock is pending, and nothing may show over it. [resumed]: there is a screen to show on.
     * [fixed]: the text holds no names, so without a screen it is told although the lock is pending.
     * [sheet]: one of the app's sheets is open on it. [anchored]: the caller named a view of the screen. [focused]:
     * the screen's own window has the focus; without it a dialog may cover a bar on the screen.
     */
    fun place(
        locked: Boolean, resumed: Boolean, sheet: Boolean, anchored: Boolean, hasAction: Boolean, focused: Boolean,
        fixed: Boolean,
    ): Place = when {
        locked && (resumed || !fixed) -> Place.NOWHERE
        !resumed -> Place.TOAST
        sheet -> Place.SHEET
        !focused && !anchored && !hasAction -> Place.TOAST
        else -> Place.SCREEN
    }

    /** Behind the app lock only a text without names is told: a [fixed] one, else the [generic] one. */
    fun text(locked: Boolean, fixed: Boolean, text: String, generic: String?): String =
        if (locked && !fixed) generic ?: text else text

    /** What is said aloud of a text which may hold words of the server: as a bar, never more. */
    fun spoken(locked: Boolean, text: String, hosts: Collection<String>, generic: String): String =
        text(locked, false, MessageText.safe(text, hosts, generic), generic)

    /**
     * [current] is the message of this kind of bar which still shows. [offer] says that some bar on the screen has a
     * button, such as Undo: news without one does not take its place, and is told beside it.
     */
    fun replace(next: AppMessage, current: AppMessage?, offer: Boolean): Replace {
        if (current != null && !next.hasAction && !current.hasAction &&
            current.key == next.key && current.text == next.text
        ) return Replace.KEEP
        val held = offer || current != null &&
            (current.sticky || current.hasAction || current.kind == MessageKind.UNDO)
        val news = next.kind == MessageKind.SUCCESS || next.kind == MessageKind.INFO
        return if (held && news && !next.hasAction) Replace.TOAST else Replace.SHOW
    }
}
