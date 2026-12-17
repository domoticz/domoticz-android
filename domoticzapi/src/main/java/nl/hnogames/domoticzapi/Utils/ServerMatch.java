package nl.hnogames.domoticzapi.Utils;

import java.util.List;

import nl.hnogames.domoticzapi.Containers.ServerInfo;

/**
 * Pure helper to find a server in a list by unique id, falling back to name.
 */
public final class ServerMatch {
    private ServerMatch() {
    }

    /**
     * Index of the matching server: unique id match first, then name match, else -1.
     */
    public static int indexOf(List<ServerInfo> servers, String serverId, String serverName) {
        if (servers == null || servers.isEmpty())
            return -1;
        if (serverId != null && !serverId.isEmpty()) {
            for (int i = 0; i < servers.size(); i++) {
                ServerInfo s = servers.get(i);
                if (s != null && serverId.equals(s.getServerUniqueId()))
                    return i;
            }
        }
        if (serverName != null && !serverName.isEmpty()) {
            for (int i = 0; i < servers.size(); i++) {
                ServerInfo s = servers.get(i);
                if (s != null && serverName.equals(s.getServerName()))
                    return i;
            }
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
