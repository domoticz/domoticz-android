package nl.hnogames.domoticz.interfaces

/** A page whose columns follow the content width of MainActivity. */
interface ContentWidthListener {
    /** The width changed without the page being rebuilt. Never called during a layout pass. */
    fun onContentWidthChanged()
}
