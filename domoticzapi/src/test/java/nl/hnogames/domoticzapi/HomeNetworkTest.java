package nl.hnogames.domoticzapi;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import nl.hnogames.domoticzapi.Containers.ServerInfo;
import nl.hnogames.domoticzapi.Utils.HomeNetwork;

import org.junit.Test;

import java.util.Collections;

public class HomeNetworkTest {
    private int made;

    private final HomeNetwork network = new HomeNetwork(() -> {
        made++;
        return new HomeNetwork.Wifi() {
            @Override
            public boolean isConnected() {
                return true;
            }

            @Override
            public String currentSsid() {
                return "\"Attic\"";
            }
        };
    });

    /** "Always use this address" switched off in an instance which was made while it was on. */
    @Test
    public void theSettingCanBeSwitchedOffWhileInUse() {
        ServerInfo server = new ServerInfo();
        server.setUseOnlyLocal(true);
        server.setIsLocalServerAddressDifferent(true);
        server.setLocalServerSsid(Collections.singleton("Attic "));
        assertTrue(network.isLocal(server));
        assertEquals(0, made);

        server.setUseOnlyLocal(false);

        assertTrue(network.isLocal(server));
        server.setIsLocalServerAddressDifferent(false);
        assertFalse(network.isLocal(server));
        assertEquals(1, made);
    }
}
