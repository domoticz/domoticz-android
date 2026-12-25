package nl.hnogames.domoticzapi.Utils;

import java.util.List;

import nl.hnogames.domoticzapi.Containers.ServerInfo;

/**
 * Pure helper to find the server which a routine, widget or other stored entry means by its id and name. Such an entry
 * must never go to another server than that one.
 * <p>
 * Old versions gave two servers at one address the same id. Each of them now has an id of its own and remembers the
 * shared one and its name of then (see {@link ServerUtil}), which is what an old entry holds.
 */
public final class ServerMatch {
    private ServerMatch() {
    }

    /**
     * Index of the meant server, else -1. A unique id wins, also after a rename. A shared id only counts together with
     * the name, and by name alone only moves on to a server at the address it was made from. An unknown id falls back to the
     * name.
     */
    public static int indexOf(List<ServerInfo> servers, String serverId, String serverName) {
        if (servers == null || servers.isEmpty())
            return -1;
        boolean named = !UsefulBits.isEmpty(serverName);
        boolean shared = false;
        if (!UsefulBits.isEmpty(serverId)) {
            int found = -1;
            int count = 0;
            int byName = -1;
            for (int i = 0; i < servers.size(); i++) {
                ServerInfo s = servers.get(i);
                if (s == null)
                    continue;
                if (serverId.equals(s.getSharedServerId())) {
                    shared = true;
                    if (named && serverName.equals(s.getPinName()))
                        return i;
                }
                if (serverId.equals(s.getServerUniqueId())) {
                    count++;
                    found = i;
                    if (named && byName < 0 && serverName.equals(s.getServerName()))
                        byName = i;
                }
            }
            if (count == 1 && !shared)
                return found;
            if (count > 0 && !shared)
                return byName;
        }
        if (!named)
            return -1;
        for (int i = 0; i < servers.size(); i++) {
            ServerInfo s = servers.get(i);
            // a shared id was made from an address: only a server there, added again, may be found by name alone; one
            // which shared it and was renamed, or one from elsewhere renamed to that name, is not the meant one
            if (s != null && serverName.equals(s.getServerName())
                    && (!shared || !serverId.equals(s.getSharedServerId()) && serverId.equals(s.createUniqueServerId())))
                return i;
        }
        return -1;
    }

    /**
     * Whether [id] and [name], stored before the server got an id of its own, mean the server which had the shared id
     * [sharedId] under the name [pinName]. The id alone never does.
     */
    public static boolean isSharedPin(String sharedId, String pinName, String id, String name) {
        return !UsefulBits.isEmpty(id) && !UsefulBits.isEmpty(name) && id.equals(sharedId) && name.equals(pinName);
    }

    /**
     * The matching server (see {@link #indexOf}), or null when there is none.
     */
    public static ServerInfo find(List<ServerInfo> servers, String serverId, String serverName) {
        int i = indexOf(servers, serverId, serverName);
        return i < 0 ? null : servers.get(i);
    }
}
