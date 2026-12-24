package nl.hnogames.domoticz.routines

import com.google.gson.JsonObject
import com.google.gson.JsonParser

/**
 * Pure part of the "scope triggers to a server" migration. Works on the stored JSON so nothing else in an
 * entry (known or unknown fields) is touched. Entries that already name a server are never changed.
 */
object TriggerMigration {
    /** Pref flag set once every stored list has been stamped. */
    const val FLAG = "triggers_server_scoped_migrated"

    data class Server(val id: String?, val name: String?) {
        /** A server counts as active only when it can be identified by id or name. */
        val usable: Boolean get() = !id.isNullOrEmpty() || !name.isNullOrEmpty()
    }

    /**
     * The list [raw] with every unstamped entry stamped with [server], or null when nothing has to be
     * written: no usable server, unreadable list, or every entry already stamped. Idempotent.
     */
    @JvmStatic
    fun stamp(raw: String?, server: Server?): String? {
        if (server == null || !server.usable) return null
        val array = TriggerJson.parseArray(raw) ?: return null
        var changed = false
        for (element in array) {
            if (element == null || !element.isJsonObject) continue
            val obj = element.asJsonObject
            if (isStamped(obj)) continue
            if (!server.id.isNullOrEmpty()) obj.addProperty("serverId", server.id)
            if (!server.name.isNullOrEmpty()) obj.addProperty("serverName", server.name)
            changed = true
        }
        return if (changed) com.google.gson.Gson().toJson(array) else null
    }

    /** True when [raw] is a readable list with at least one unstamped entry. */
    @JvmStatic
    fun needsStamp(raw: String?): Boolean {
        val array = TriggerJson.parseArray(raw) ?: return false
        return array.any { it != null && it.isJsonObject && !isStamped(it.asJsonObject) }
    }

    /**
     * The active server read straight from the stored "active_server" and "remote_servers" JSON, with no
     * ServerUtil (whose constructor writes). Id and name are taken as stored; a generated id is never used.
     * Falls back to the first stored server; null when neither JSON names a usable server.
     */
    @JvmStatic
    fun activeServerFromPrefs(activeJson: String?, serversJson: String?): Server? {
        serverOf(activeJson?.let { parseObject(it) })?.let { return it }
        val list = try {
            JsonParser.parseString(serversJson ?: return null)
        } catch (e: Exception) {
            return null
        }
        if (!list.isJsonArray) return null
        val first = list.asJsonArray.firstOrNull { it != null && it.isJsonObject } ?: return null
        return serverOf(first.asJsonObject)
    }

    private fun parseObject(raw: String): JsonObject? = try {
        JsonParser.parseString(raw).takeIf { it.isJsonObject }?.asJsonObject
    } catch (e: Exception) {
        null
    }

    private fun serverOf(obj: JsonObject?): Server? {
        if (obj == null) return null
        val server = Server(obj.stringOrNull("SERVER_UNIQUE_ID"), obj.stringOrNull("SERVER_NAME"))
        return if (server.usable) server else null
    }

    private fun isStamped(obj: JsonObject): Boolean =
        !obj.stringOrNull("serverId").isNullOrEmpty() || !obj.stringOrNull("serverName").isNullOrEmpty()

    private fun JsonObject.stringOrNull(key: String): String? {
        val v = get(key)
        return if (v == null || v.isJsonNull || !v.isJsonPrimitive) null else v.asString
    }

    /** Next geofence id: above every id of every server, so ids stay unique in the one shared list. */
    @JvmStatic
    fun nextGeofenceId(existing: Collection<Int>?): Int = (existing?.maxOrNull() ?: 0) + 1
}
