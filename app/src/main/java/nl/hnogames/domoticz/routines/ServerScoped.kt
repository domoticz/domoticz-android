package nl.hnogames.domoticz.routines

/** A stored trigger entry that belongs to one server. Both null: saved before scoping, follows the active server. */
interface ServerScoped {
    var serverId: String?
    var serverName: String?
}
