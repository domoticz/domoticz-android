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
     * the name. An unknown id falls back to the name.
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
            // one which shared this id was renamed to the name of another: that is not the meant one
            if (s != null && serverName.equals(s.getServerName())
                    && !(shared && serverId.equals(s.getSharedServerId())))
                return i;
        }
        return -1;
    }

    /**
     * The matching server (see {@link #indexOf}), or null when there is none.
     */
    public static ServerInfo find(List<ServerInfo> servers, String serverId, String serverName) {
        int i = indexOf(servers, serverId, serverName);
        return i < 0 ? null : servers.get(i);
    }
}
