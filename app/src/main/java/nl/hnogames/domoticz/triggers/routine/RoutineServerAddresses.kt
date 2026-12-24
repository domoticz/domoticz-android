package nl.hnogames.domoticz.triggers.routine

import com.google.gson.JsonObject
import com.google.gson.JsonParser

/** Why an import removed codes of this device. */
enum class LostCodes {
    /** The server of a code has another address after the import. */
    ADDRESS_CHANGED,

    /** The stored server list cannot be read, so the addresses cannot be compared. */
    SERVERS_UNREADABLE,
}

/** Told when an import removed codes. */
fun interface CodeLoss {
    fun lost(why: LostCodes)
}

/**
 * Where the stored server settings send a code, to compare before and after an import. Pure; it reads the values of the
 * "remote_servers" and "active_server" keys as ServerUtil does. It holds addresses, so none of it is ever logged.
 */
internal class RoutineServerAddresses private constructor(private val servers: List<Server>, private val active: Server?) {
    private class Server(val id: String, val name: String, val address: List<String>) {
        override fun toString() = "Server"
    }

    /** Every server a send for [id] / [name] can mean: by id, else by name; with neither, the active one. */
    private fun addresses(id: String?, name: String?): List<List<String>> {
        if (id.isNullOrEmpty() && name.isNullOrEmpty()) {
            val now = active ?: servers.first()
            return if (now.id.isEmpty() && now.name.isEmpty()) emptyList() else addresses(now.id, now.name)
        }
        val byId = if (id.isNullOrEmpty()) emptyList() else servers.filter { it.id == id }
        return byId.ifEmpty { if (name.isNullOrEmpty()) emptyList() else servers.filter { it.name == name } }
            .map { it.address }
    }

    /** True when [code] goes to the same address with [after] as with this. */
    fun sameFor(code: RoutineCode, after: RoutineServerAddresses): Boolean {
        val before = addresses(code.serverId, code.serverName)
        return before.isNotEmpty() && before == after.addresses(code.serverId, code.serverName)
    }

    override fun toString() = "RoutineServerAddresses"

    companion object {
        /** Null when [list] holds no server that can be read. */
        fun read(list: String?, active: String?): RoutineServerAddresses? {
            val servers = runCatching { JsonParser.parseString(list!!).asJsonArray.mapNotNull { server(it.asJsonObject) } }
                .getOrNull()?.takeIf { it.isNotEmpty() } ?: return null
            val now = runCatching { server(JsonParser.parseString(active!!).asJsonObject) }.getOrNull()
            return RoutineServerAddresses(servers, now)
        }

        private fun server(o: JsonObject): Server? = runCatching {
            fun text(key: String) = o.get(key)?.takeUnless { it.isJsonNull }?.asString
            fun flag(key: String, missing: Boolean) = text(key)?.equals("true", ignoreCase = true) ?: missing
            fun at(prefix: String, secure: Boolean) = listOf("URL", "PORT", "DIRECTORY").map { text("${prefix}_SERVER_$it").orEmpty() } +
                flag("${prefix}_SERVER_SECURE", secure).toString()
            val name = text("SERVER_NAME") ?: return null
            val onlyLocal = flag("USE_ONLY_LOCAL", false)
            val different = flag("IS_LOCAL_SERVER_ADDRESS_DIFFERENT", false)
            val address = ArrayList<String>()
            if (!onlyLocal) address += at("REMOTE", true)
            if (onlyLocal || different) {
                address += "local"
                address += at("LOCAL", false)
            }
            // the networks on which the local address is used decide who can answer at it
            if (!onlyLocal && different) {
                address += o.get("LOCAL_SERVER_SSID")?.takeIf { it.isJsonArray }?.asJsonArray
                    ?.map { it.asString }?.sorted().orEmpty()
            }
            Server(text("SERVER_UNIQUE_ID").orEmpty(), name, address)
        }.getOrNull()
    }
}
