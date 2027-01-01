package nl.hnogames.domoticz.widgets

import nl.hnogames.domoticz.widgets.data.WidgetDao
import nl.hnogames.domoticzapi.Utils.LoginVault
import nl.hnogames.domoticzapi.Utils.LoginVaults
import java.util.UUID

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
     * [stored] as the row should hold it: sealed, or as it is when it is sealed already or the phone cannot seal it.
     * Asks the keys, so never on the main thread.
     */
    @JvmStatic
    fun seal(stored: String?): String? {
        if (stored.isNullOrEmpty() || SEALED.matches(stored)) return stored
        val id = UUID.randomUUID().toString()
        val text = LoginVaults.get().seal("widget:$id", LoginVault.Logins(null, null, stored))
        return if (text == null) stored else "$id/$text"
    }

    /**
     * Seals the codes stored in clear text, and first opens the sealed ones: that tells the vault which keys were in
     * use before it makes one. A row which holds another code by now, or is gone, is left alone. On the store thread.
     */
    fun sealStored(dao: WidgetDao) {
        val (sealed, clear) = dao.all.mapNotNull { row -> row.password?.let { row.widgetId to it } }
            .partition { SEALED.matches(it.second) }
        sealed.forEach { open(it.second) }
        for ((widgetId, code) in clear) {
            val next = seal(code) ?: continue
            if (next != code) dao.replacePassword(widgetId, code, next)
        }
    }

    /**
     * The value a save writes: the [picked] code, else the [previous] one when the widget keeps the same protected
     * entity ([sameTarget]). No code is picked while the stored one cannot be read, and it may be readable again by
     * the save.
     */
    @JvmStatic
    fun toStore(picked: String?, previous: String?, sameTarget: Boolean): String? =
        picked ?: previous?.takeIf { sameTarget }
}
