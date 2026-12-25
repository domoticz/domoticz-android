package nl.hnogames.domoticzapi;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import nl.hnogames.domoticzapi.Containers.ServerInfo;
import nl.hnogames.domoticzapi.Utils.ServerUtil;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

public class ServerUtilStorageTest {

    @Rule
    public final TemporaryFolder folder = new TemporaryFolder();

    private static JSONArray stored(FakePrefs prefs) throws Exception {
        return new JSONArray((String) prefs.map.get("remote_servers"));
    }

    private static List<String> names(ServerUtil util) {
        List<String> names = new ArrayList<>();
        for (ServerInfo s : util.getServerList()) names.add(s.getServerName());
        return names;
    }

    private static FakePrefs threeServers() {
        return FakePrefs.with(FakePrefs.server("A", "id-a", "ua"), FakePrefs.server("B", "id-b", "ub"),
                FakePrefs.server("C", "id-c", "uc"));
    }

    @Test
    public void readStoredReadsAsALoadDoesAndTellsWhatCouldMeanTwo() throws Exception {
        FakePrefs prefs = FakePrefs.with(FakePrefs.server("A", "id-a", "ua"), FakePrefs.server("A", "id-a", "evil"),
                FakePrefs.server("B", "id-b", "ub"), FakePrefs.server("C", "id-c", "uc"),
                FakePrefs.server("C", "id-d", "ud"));
        JSONArray entries = stored(prefs);
        entries.getJSONObject(2).put("ENABLED", "x");
        String list = entries.toString();
        prefs.map.put("remote_servers", list);
        ServerUtil.StoredServers stored = ServerUtil.readStored(list, "");

        ServerUtil util = new ServerUtil(prefs);
        assertEquals(util.getServerList().size(), stored.getServers().size());
        assertEquals("A", stored.getActive().getServerName());
        assertTrue("stored twice", stored.isAmbiguous("id-a", "A"));
        assertTrue("unreadable", stored.isAmbiguous("id-b", null));
        assertTrue("one name", stored.isAmbiguous("id-c", "C"));
        assertFalse(stored.isAmbiguous("id-c", null));
        assertEquals(null, ServerUtil.readStored("broken{", ""));
        assertEquals(null, ServerUtil.readStored("[{}]", ""));
        assertEquals(null, ServerUtil.readStored(null, null));
        assertEquals(0, prefs.writes);
    }

    @Test
    public void goodListLoadsWithoutWritingAndRoundTrips() throws Exception {
        FakePrefs prefs = threeServers();
        String before = (String) prefs.map.get("remote_servers");
        ServerUtil util = new ServerUtil(prefs);

        assertEquals(java.util.Arrays.asList("A", "B", "C"), names(util));
        assertEquals("A", util.getActiveServer().getServerName());
        assertFalse(util.isServerListDamaged());
        assertEquals(0, prefs.writes);

        util.saveDomoticzServers(false);
        assertEquals(before, prefs.map.get("remote_servers"));
        assertEquals("both keys in one edit", 1, prefs.writes);
    }

    @Test
    public void oneBadEntryNeverCostsTheOthers() throws Exception {
        for (int bad = 0; bad < 3; bad++) {
            FakePrefs prefs = threeServers();
            JSONArray list = stored(prefs);
            list.getJSONObject(bad).remove("SERVER_NAME");
            list.getJSONObject(bad).put("extra", JSONObject.NULL);
            String broken = list.getJSONObject(bad).toString();
            prefs.map.put("remote_servers", list.toString());

            ServerUtil util = new ServerUtil(prefs);
            assertEquals(2, util.getServerList().size());
            assertFalse(util.isServerListDamaged());
            assertTrue(util.hasUnreadableServers());
            util.saveDomoticzServers(true);

            JSONArray written = stored(prefs);
            assertEquals(3, written.length());
            JSONObject expected = new JSONObject(broken);
            JSONObject kept = written.getJSONObject(2);
            assertEquals(expected.length(), kept.length());
            for (java.util.Iterator<String> keys = expected.keys(); keys.hasNext(); ) {
                String key = keys.next();
                assertEquals(expected.get(key).toString(), kept.get(key).toString());
            }
        }
    }

    @Test
    public void elementsThatAreNoObjectAreKept() throws Exception {
        FakePrefs prefs = threeServers();
        JSONArray list = stored(prefs);
        list.put("text");
        list.put(5);
        prefs.map.put("remote_servers", list.toString());

        ServerUtil util = new ServerUtil(prefs);
        util.saveDomoticzServers(false);

        assertEquals("text", stored(prefs).getString(3));
        assertEquals(5, stored(prefs).getInt(4));
    }

    @Test
    public void missingAndNullFieldsGetDefaults() throws Exception {
        FakePrefs prefs = threeServers();
        JSONArray list = stored(prefs);
        list.getJSONObject(0).remove("REMOTE_SERVER_URL");
        list.getJSONObject(1).put("REMOTE_SERVER_PASSWORD", JSONObject.NULL);
        list.getJSONObject(1).remove("ENABLED");
        list.getJSONObject(1).remove("USE_ONLY_LOCAL");
        prefs.map.put("remote_servers", list.toString());

        ServerUtil util = new ServerUtil(prefs);

        assertEquals(3, util.getServerList().size());
        assertEquals("", util.getServerList().get(0).getRemoteServerUrl());
        assertEquals("", util.getServerList().get(1).getRemoteServerPassword());
        assertTrue(util.getServerList().get(1).isEnabled());
    }

    @Test
    public void brokenTextIsNeverWritten() {
        for (String broken : new String[]{"[{\"SERVER_NAME\":", "nonsense", "{}", "[{}]"}) {
            FakePrefs prefs = new FakePrefs();
            prefs.map.put("remote_servers", broken);
            prefs.map.put("remote_server_url", "legacy-host");

            ServerUtil util = new ServerUtil(prefs);
            assertTrue(util.isServerListDamaged());
            assertEquals("legacy-host", util.getActiveServer().getRemoteServerUrl());
            util.getActiveServer().setRemoteServerUsername("x");
            util.saveDomoticzServers(true);
            util.setActiveServer(util.getActiveServer());

            assertEquals(broken, prefs.map.get("remote_servers"));
            assertEquals(0, prefs.writes);
        }
    }

    @Test
    public void damagedListUsesTheStoredActiveServer() throws Exception {
        FakePrefs prefs = threeServers();
        prefs.map.put("active_server", stored(prefs).getJSONObject(1).toString());
        prefs.map.put("remote_servers", "nonsense");

        ServerUtil util = new ServerUtil(prefs);

        assertEquals("B", util.getActiveServer().getServerName());
        assertEquals(1, util.getServerList().size());
    }

    @Test
    public void replacingADamagedListKeepsACopyFirst() throws Exception {
        FakePrefs prefs = new FakePrefs();
        prefs.map.put("remote_servers", "nonsense");
        ServerUtil util = new ServerUtil(prefs);

        assertFalse(util.replaceDamagedList(new File(folder.getRoot(), "missing/dir")));
        assertEquals("nonsense", prefs.map.get("remote_servers"));
        assertTrue(util.replaceDamagedList(folder.getRoot()));

        File[] copies = folder.getRoot().listFiles();
        assertEquals(1, copies.length);
        assertEquals("nonsense", new String(Files.readAllBytes(copies[0].toPath()), StandardCharsets.UTF_8));
        assertEquals(1, stored(prefs).length());
        assertFalse(util.isServerListDamaged());
    }

    @Test
    public void freshInstallMakesOneBlankServer() throws Exception {
        for (String nothing : new String[]{null, "", "[]"}) {
            FakePrefs prefs = new FakePrefs();
            if (nothing != null) prefs.map.put("remote_servers", nothing);

            ServerUtil util = new ServerUtil(prefs);

            assertEquals(1, util.getServerList().size());
            assertEquals("", util.getActiveServer().getRemoteServerUrl());
            assertEquals(1, stored(prefs).length());
        }
    }

    @Test
    public void legacySettingsMigrate() throws Exception {
        FakePrefs prefs = new FakePrefs();
        prefs.map.put("remote_server_url", "legacy-host");
        prefs.map.put("remote_server_password", "legacy-pw");
        prefs.map.put("remote_server_secure", false);
        prefs.map.put("local_server_different_address", true);
        prefs.map.put("local_server_url", "home");

        new ServerUtil(prefs);

        JSONObject server = stored(prefs).getJSONObject(0);
        assertEquals("legacy-host", server.getString("REMOTE_SERVER_URL"));
        assertEquals("legacy-pw", server.getString("REMOTE_SERVER_PASSWORD"));
        assertFalse(server.getBoolean("REMOTE_SERVER_SECURE"));
        assertEquals("home", server.getString("LOCAL_SERVER_URL"));
    }

    @Test
    public void activeServerMissingFromTheListIsKeptAsActive() throws Exception {
        FakePrefs prefs = threeServers();
        prefs.map.put("active_server",
                new JSONObject(stored(prefs).getJSONObject(0).toString()).put("SERVER_NAME", "Gone").toString());

        ServerUtil util = new ServerUtil(prefs);

        assertEquals("Gone", util.getActiveServer().getServerName());
        assertEquals(3, util.getServerList().size());
        assertEquals(0, prefs.writes);
    }

    @Test
    public void sameNameIsOnlyDroppedWithTheSameId() {
        FakePrefs prefs = FakePrefs.with(FakePrefs.server("A", "id-1", "x"), FakePrefs.server("A", "id-1", "x"),
                FakePrefs.server("A", "id-2", "y"), FakePrefs.server("A (2)", "id-3", "z"),
                FakePrefs.server("A", "id-2", "y"));

        ServerUtil util = new ServerUtil(prefs);

        assertEquals(java.util.Arrays.asList("A", "A (3)", "A (2)"), names(util));
        assertEquals("id-2", util.getServerList().get(1).getServerUniqueId());
    }
}
