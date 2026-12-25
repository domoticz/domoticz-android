package nl.hnogames.domoticzapi;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static nl.hnogames.domoticzapi.FakePrefs.server;

import nl.hnogames.domoticzapi.Containers.ServerInfo;
import nl.hnogames.domoticzapi.Utils.ServerMatch;
import nl.hnogames.domoticzapi.Utils.ServerUtil;
import nl.hnogames.domoticzapi.Utils.ServerUtil.Result;
import nl.hnogames.domoticzapi.Utils.SessionUtil;

import org.junit.Test;

/** Two servers at one address which old versions gave the same id "x": pins hold that id and a name. */
public class ServerSharedIdTest {

    private final FakePrefs prefs = FakePrefs.with(server("admin", "x", "a"), server("guest", "x", "g"),
            server("other", "o", "u"));

    private static String meant(ServerUtil util, String id, String name) {
        ServerInfo found = ServerMatch.find(util.getServerList(), id, name);
        return found == null ? null : found.getServerName();
    }

    @Test
    public void theNameDecidesBetweenServersOfOneId() {
        ServerUtil util = new ServerUtil(prefs);

        assertEquals("admin", meant(util, "x", "admin"));
        assertEquals("guest", meant(util, "x", "guest"));
        assertNull(meant(util, "x", "boss"));
        assertNull(meant(util, "x", null));
        String id = util.getServerInfo("guest").getServerUniqueId();
        assertNotEquals("x", id);
        assertEquals(id, new ServerUtil(prefs).getServerInfo("guest").getServerUniqueId());
        assertEquals(util.getServerInfo("admin").getServerUniqueId(), util.getActiveServer().getServerUniqueId());
    }

    @Test
    public void pinsOfADeletedServerNeverGoToItsNeighbour() {
        ServerUtil util = new ServerUtil(prefs);
        ServerInfo admin = util.getServerInfo("admin");

        assertEquals(Result.OK, util.deleteServer(admin.getServerUniqueId(), "admin"));

        ServerUtil next = new ServerUtil(prefs);
        assertNull(meant(next, "x", "admin"));
        assertEquals("guest", meant(next, "x", "guest"));
    }

    @Test
    public void aRenameKeepsBothKindsOfPins_alsoToTheNameOfADeletedOne() {
        ServerUtil util = new ServerUtil(prefs);
        String id = util.getServerInfo("guest").getServerUniqueId();
        util.deleteServer(util.getServerInfo("admin").getServerUniqueId(), "admin");
        ServerInfo renamed = ServerUtil.copyOf(util.getServerInfo("guest"));
        renamed.setServerName("admin");

        assertEquals(Result.OK, util.updateServer(id, "guest", renamed));

        ServerUtil next = new ServerUtil(prefs);
        assertEquals("admin", meant(next, "x", "guest"));
        assertEquals("admin", meant(next, id, "guest"));
        assertNull(meant(next, "x", "admin"));
    }

    @Test
    public void aServerAddedAgainAtThatAddressIsFoundByItsNameAlone() {
        // the shared id is the one of that address, as old versions made it
        String shared = server("admin", null, "a").createUniqueServerId();
        ServerUtil util = new ServerUtil(FakePrefs.with(server("admin", shared, "a"), server("guest", shared, "a")));
        util.deleteServer(util.getServerInfo("admin").getServerUniqueId(), "admin");
        ServerInfo again = server("admin", null, "a");
        again.setServerUniqueId(again.createUniqueServerId());

        assertEquals(Result.OK, util.addServer(again));

        assertNotEquals(shared, again.getServerUniqueId());
        assertEquals("admin", meant(util, shared, "admin"));
    }

    @Test
    public void aServerFromElsewhereRenamedToTheNameGetsNoPinsOfTheSharedId() {
        ServerUtil util = new ServerUtil(prefs);
        util.deleteServer(util.getServerInfo("admin").getServerUniqueId(), "admin");
        ServerInfo other = ServerUtil.copyOf(util.getServerInfo("other"));
        other.setServerName("admin");

        assertEquals(Result.OK, util.updateServer("o", "other", other));

        assertNull(meant(util, "x", "admin"));
    }

    @Test
    public void anUnreadableEntryOfTheSameIdCounts() {
        FakePrefs stored = FakePrefs.with(server("guest", "x", "g"));
        String list = (String) stored.map.get("remote_servers");
        stored.map.put("remote_servers", list.substring(0, list.length() - 1) + ",{\"SERVER_UNIQUE_ID\":\"x\"}]");

        assertNull(meant(new ServerUtil(stored), "x", "admin"));
    }

    @Test
    public void aComparisonOfStoredTextsSeesTheSameIds() {
        ServerUtil util = new ServerUtil(prefs);
        ServerUtil.StoredServers read = ServerUtil.readStored((String) prefs.map.get("remote_servers"), null);

        assertEquals(util.getServerInfo("guest").getServerUniqueId(),
                ServerMatch.find(read.getServers(), "x", "guest").getServerUniqueId());
        assertFalse(util.hasUnreadableServers());
    }

    @Test
    public void theSessionGoesWithADeletedServerAndWithANewTarget() {
        for (String name : new String[]{"admin", "guest", "other"})
            prefs.map.put("SID_" + SessionUtil.serverScope(name), "cookie");
        ServerUtil util = new ServerUtil(prefs);
        util.deleteServer(util.getServerInfo("guest").getServerUniqueId(), "guest");
        ServerInfo admin = ServerUtil.copyOf(util.getServerInfo("admin"));
        admin.setEnabled(true);
        util.updateServer(admin.getServerUniqueId(), "admin", admin);

        assertFalse(prefs.map.containsKey("SID_" + SessionUtil.serverScope("guest")));
        assertEquals("cookie", prefs.map.get("SID_" + SessionUtil.serverScope("admin")));

        admin.setRemoteServerUrl("elsewhere");
        util.updateServer(admin.getServerUniqueId(), "admin", admin);

        assertFalse(prefs.map.containsKey("SID_" + SessionUtil.serverScope("admin")));
        assertEquals("cookie", prefs.map.get("SID_" + SessionUtil.serverScope("other")));
    }
}
