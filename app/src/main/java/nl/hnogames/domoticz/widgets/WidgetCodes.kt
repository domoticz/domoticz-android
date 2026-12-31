package nl.hnogames.domoticz.widgets

import nl.hnogames.domoticzapi.Utils.LoginVaults

/** The passcode column of a widget row: clear text, or `<uuid>/<sealed text>`. */
object WidgetCodes {
    private val SEALED =
        Regex("([0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12})/(v[0-9]+:.*)", RegexOption.DOT_MATCHES_ALL)

    /** The code to send; null when there is none, or when it cannot be read. */
    @JvmStatic
    fun open(stored: String?): String? {
        val match = SEALED.matchEntire(stored ?: return null) ?: return stored
        val (id, text) = match.destructured
        return LoginVaults.get().open("widget:$id", text).logins?.token
    }

    /**
     * The value a save writes: the [picked] code, else the [previous] one when it could not be read and the widget
     * keeps the same protected entity ([sameTarget]).
     */
    @JvmStatic
    fun toStore(picked: String?, previous: String?, sameTarget: Boolean): String? =
        picked ?: previous?.takeIf { sameTarget && open(it) == null }
}
