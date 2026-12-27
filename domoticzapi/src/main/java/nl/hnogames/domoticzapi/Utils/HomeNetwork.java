package nl.hnogames.domoticzapi.Utils;

import java.util.Set;

import nl.hnogames.domoticzapi.Containers.ServerInfo;

/**
 * Whether the address at home of a server is the one to use. The Wi-Fi is only asked for when needed, and then: the
 * settings of the server of an instance can change while it lives.
 */
public final class HomeNetwork {
    public interface Wifi {
        boolean isConnected();

        /** The name as Android gives it, or null. */
        String currentSsid();
    }

    public interface Factory {
        Wifi create();
    }

    private final Factory factory;
    private Wifi wifi;

    public HomeNetwork(Factory factory) {
        this.factory = factory;
    }

    public boolean isLocal(ServerInfo server) {
        if (server.getUseOnlyLocal())
            return true;
        if (!server.getIsLocalServerAddressDifferent())
            return false;
        Set<String> localSsid = server.getLocalServerSsid();
        if (wifi == null)
            wifi = factory.create();
        if (!wifi.isConnected() || localSsid == null)
            return false;
        return isHomeName(localSsid, wifi.currentSsid());
    }

    /** Whether [name], as Android gives it, is one of the home networks. */
    public static boolean isHomeName(Set<String> homeNames, String name) {
        String current = normalize(name);
        if (current.isEmpty())
            return false;
        for (String ssid : homeNames) {
            if (normalize(ssid).equals(current))
                return true;
        }
        return false;
    }

    private static String normalize(String ssid) {
        if (UsefulBits.isEmpty(ssid))
            return "";
        String name = ssid.trim();
        if (name.length() > 1 && name.startsWith("\"") && name.endsWith("\""))
            name = name.substring(1, name.length() - 1);
        return "<unknown ssid>".equalsIgnoreCase(name) ? "" : name.trim();
    }
}
