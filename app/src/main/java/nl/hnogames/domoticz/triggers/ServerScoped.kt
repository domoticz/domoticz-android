package nl.hnogames.domoticz.triggers

/** A stored trigger entry that belongs to one server. Both null: saved before scoping, follows the active server. */
interface ServerScoped {
    var serverId: String?
    var serverName: String?
}

object TriggerStamp {
    /**
     * Stamps every entry of [items] that names no server with [server]. Entries that name one are never changed.
     * Returns true when something was stamped. Does nothing without a usable server.
     */
    @JvmStatic
    fun stampUnstamped(items: List<ServerScoped?>?, server: TriggerMigration.Server?): Boolean {
        if (items == null || server == null || !server.usable) return false
        var changed = false
        for (item in items) {
            if (item == null || !item.serverId.isNullOrEmpty() || !item.serverName.isNullOrEmpty()) continue
            if (!server.id.isNullOrEmpty()) item.serverId = server.id
            if (!server.name.isNullOrEmpty()) item.serverName = server.name
            changed = true
        }
        return changed
    }
}
