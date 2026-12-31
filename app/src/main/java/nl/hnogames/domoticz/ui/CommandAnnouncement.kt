package nl.hnogames.domoticz.ui

/** Whether a command the server took is told to the screen reader. A failed one shows a message, which it reads. */
object CommandAnnouncement {
    /**
     * Only with [touchExploration], so to a screen reader, and never over the app lock ([locked]) or on top of the
     * app's own speech ([appSpeaks]).
     */
    fun wanted(touchExploration: Boolean, locked: Boolean, appSpeaks: Boolean): Boolean =
        touchExploration && !locked && !appSpeaks
}
