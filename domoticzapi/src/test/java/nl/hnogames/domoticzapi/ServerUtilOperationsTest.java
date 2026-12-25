package nl.hnogames.domoticzapi;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;
import static nl.hnogames.domoticzapi.FakePrefs.server;

import nl.hnogames.domoticzapi.Containers.ServerInfo;
import nl.hnogames.domoticzapi.Domoticz;
import nl.hnogames.domoticzapi.Utils.ServerUtil;
import nl.hnogames.domoticzapi.Utils.ServerUtil.Result;
import nl.hnogames.domoticzapi.Utils.SessionUtil;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class ServerUtilOperationsTest {

    private final FakePrefs prefs = FakePrefs.with(server("A", "id-a", "ua"), server("B", "id-b", "ub"),
            server("C", "id-c", "uc"));

    private List<String> storedNames() throws Exception {
        return storedNames(prefs);
    }

    private static List<String> storedNames(FakePrefs from) throws Exception {
        JSONArray list = new JSONArray((String) from.map.get("remote_servers"));
        List<String> names = new ArrayList<>();
        for (int i = 0; i < list.length(); i++) names.add(list.getJSONObject(i).getString("SERVER_NAME"));
        return names;
    }

    private JSONObject storedActive() throws Exception {
        return new JSONObject((String) prefs.map.get("active_server"));
    }

    private static ServerInfo edit(ServerUtil util, String name) {
        return ServerUtil.copyOf(util.getServerInfo(name));
    }

    @Test
    public void addRefusesATakenName() throws Exception {
        ServerUtil util = new ServerUtil(prefs);

        assertEquals(Result.DUPLICATE_NAME, util.addServer(server(" b ", "id-new", "x")));
        assertEquals(0, prefs.writes);
        assertEquals(Result.OK, util.addServer(server("D", "id-d", "x")));
        assertEquals(Arrays.asList("A", "B", "C", "D"), storedNames());
    }

    @Test
    public void addedServerAtAKnownAddressGetsItsOwnId() {
        ServerUtil util = new ServerUtil(prefs);
        ServerInfo added = server("D", "id-a", "x");

        assertEquals(Result.OK, util.addServer(added));

        assertNotEquals("id-a", added.getServerUniqueId());
        assertEquals(added.getServerUniqueId(), util.getServerInfo("D").getServerUniqueId());
    }

    @Test
    public void aRealServerRemovesTheBlankOneAndTakesItsPlace() throws Exception {
        ServerInfo blank = new ServerInfo();
        blank.setServerName("");
        blank.setServerUniqueId("blank");
        FakePrefs prefs = FakePrefs.with(blank);
        ServerUtil util = new ServerUtil(prefs);

        assertEquals(Result.OK, util.addServer(server("D", "id-d", "x")));

        assertEquals(1, util.getServerList().size());
        assertEquals("D", util.getActiveServer().getServerName());
        assertEquals("D", new JSONObject((String) prefs.map.get("active_server")).getString("SERVER_NAME"));
    }

    @Test
    public void anythingTypedIsNeverRemoved() throws Exception {
        ServerInfo typed = new ServerInfo();
        typed.setServerName("");
        typed.setServerUniqueId("half");
        typed.setRemoteServerPassword("typed");
        FakePrefs prefs = FakePrefs.with(typed, server("A", "id-a", "ua"));
        ServerUtil util = new ServerUtil(prefs);

        assertEquals(Result.OK, util.addServer(server("D", "id-d", "x")));

        assertEquals(Arrays.asList("", "A", "D"), storedNames(prefs));
    }

    @Test
    public void theSessionOfAServerInUseOutsideTheListGoesWhenItsAddressChanges() {
        ServerInfo gone = server("Gone", "id-g", "ug");
        FakePrefs before = FakePrefs.with(server("A", "id-a", "ua"));
        FakePrefs moved = FakePrefs.with(gone);
        String active = ((String) moved.map.get("remote_servers"));
        active = active.substring(1, active.length() - 1);
        String list = (String) before.map.get("remote_servers");

        Set<String> stale = ServerUtil.staleSessionKeys(new HashSet<>(), list, active, list,
                active.replace("\"host\"", "\"elsewhere\""));

        assertTrue(stale.containsAll(SessionUtil.sessionKeys(SessionUtil.serverScope("Gone"))));
        assertFalse(stale.containsAll(SessionUtil.sessionKeys(SessionUtil.serverScope("A"))));
        assertTrue(ServerUtil.staleSessionKeys(new HashSet<>(), list, active, list, active).isEmpty());
    }

    @Test
    public void renameKeepsIdPlaceAndSettings() throws Exception {
        ServerUtil util = new ServerUtil(prefs);
        util.setServerEnabled("id-b", "B", false);
        util.getServerInfo("B").setUseOnlyLocal(true);
        util.getServerInfo("B").setRemoteServerAuthentication(true);
        util.saveDomoticzServers(false);
        ServerInfo edited = edit(util, "B");
        edited.setServerName("B2");
        edited.setRemoteServerUrl("other");
        edited.setServerUniqueId("changed");
        edited.setEnabled(true);

        assertEquals(Result.OK, util.updateServer("id-b", "B", edited));

        assertEquals(Arrays.asList("A", "B2", "C"), storedNames());
        ServerInfo stored = util.getServerInfo("B2");
        assertEquals("id-b", stored.getServerUniqueId());
        assertEquals("other", stored.getRemoteServerUrl());
        assertFalse(stored.isEnabled());
        assertTrue(stored.getUseOnlyLocal());
        assertEquals(Domoticz.Authentication.Method.AUTH_METHOD_LOGIN_FORM,
                stored.getRemoteServerAuthenticationMethod());
        assertEquals("A", storedActive().getString("SERVER_NAME"));
    }

    @Test
    public void editingTheActiveServerUpdatesBothKeys() throws Exception {
        ServerUtil util = new ServerUtil(prefs);
        ServerInfo edited = edit(util, "A");
        edited.setServerName("Home");

        assertEquals(Result.OK, util.updateServer("id-a", "A", edited));

        assertEquals(Arrays.asList("Home", "B", "C"), storedNames());
        assertEquals("Home", storedActive().getString("SERVER_NAME"));
        assertEquals("Home", util.getActiveServer().getServerName());
    }

    @Test
    public void renameToATakenNameIsRefused() {
        ServerUtil util = new ServerUtil(prefs);
        ServerInfo edited = edit(util, "B");
        edited.setServerName("c ");

        assertEquals(Result.DUPLICATE_NAME, util.updateServer("id-b", "B", edited));
        assertEquals(0, prefs.writes);
    }

    @Test
    public void existingLookAlikeNamesCanStillBeEdited() {
        FakePrefs alike = FakePrefs.with(server("Home", "1", "x"), server("home", "2", "y"));
        ServerUtil util = new ServerUtil(alike);

        assertEquals(Result.OK, util.updateServer("2", "home", edit(util, "home")));
    }

    @Test
    public void editingAVanishedServerAddsNothing() throws Exception {
        ServerUtil util = new ServerUtil(prefs);
        ServerInfo edited = edit(util, "B");
        util.deleteServer("id-b", "B");

        assertEquals(Result.NOT_FOUND, util.updateServer("id-b", "B", edited));
        assertEquals(Arrays.asList("A", "C"), storedNames());
    }

    @Test
    public void editingAnActiveServerMissingFromTheListPutsItBack() throws Exception {
        prefs.map.put("active_server", new JSONObject().put("SERVER_NAME", "Gone")
                .put("SERVER_UNIQUE_ID", "id-g").toString());
        ServerUtil util = new ServerUtil(prefs);

        assertEquals(Result.OK, util.updateServer("id-g", "Gone", ServerUtil.copyOf(util.getActiveServer())));
        assertEquals(Arrays.asList("A", "B", "C", "Gone"), storedNames());
    }

    @Test
    public void deletedActiveServerStaysGone() throws Exception {
        ServerUtil stale = new ServerUtil(prefs);
        ServerUtil util = new ServerUtil(prefs);
        util.setServerEnabled("id-b", "B", false);

        assertEquals(Result.OK, util.deleteServer("id-a", "A"));
        assertEquals("C", storedActive().getString("SERVER_NAME"));

        util.saveDomoticzServers(true);
        stale.getActiveServer().setRemoteServerPassword("new");
        stale.saveDomoticzServers(true);
        stale.setActiveServer(stale.getActiveServer());

        assertEquals(Arrays.asList("B", "C"), storedNames());
        assertEquals("C", storedActive().getString("SERVER_NAME"));
    }

    @Test
    public void saveNeverAddsAServer() throws Exception {
        prefs.map.put("active_server", new JSONObject().put("SERVER_NAME", "Gone").toString());
        ServerUtil util = new ServerUtil(prefs);

        util.saveDomoticzServers(true);

        assertEquals(Arrays.asList("A", "B", "C"), storedNames());
        assertEquals("Gone", storedActive().getString("SERVER_NAME"));
    }

    @Test
    public void deletingTheActiveServerEnablesTheNextWhenNoneIsEnabled() throws Exception {
        ServerUtil util = new ServerUtil(prefs);
        util.setServerEnabled("id-b", "B", false);
        util.setServerEnabled("id-c", "C", false);

        util.deleteServer("id-a", "A");

        assertEquals("B", util.getActiveServer().getServerName());
        assertTrue(util.getServerInfo("B").isEnabled());
        assertTrue(storedActive().getBoolean("ENABLED"));
    }

    @Test
    public void lastServerCannotBeDeleted() {
        ServerUtil util = new ServerUtil(FakePrefs.with(server("A", "id-a", "x")));

        assertEquals(Result.LAST_SERVER, util.deleteServer("id-a", "A"));
        assertEquals(1, util.getServerList().size());
    }

    @Test
    public void activeServerCannotBeDisabledAndTogglingKeepsTheOrder() throws Exception {
        ServerUtil util = new ServerUtil(prefs);

        assertEquals(Result.ACTIVE_SERVER, util.setServerEnabled("id-a", "A", false));
        assertEquals(Result.OK, util.setServerEnabled("id-b", "B", false));
        assertEquals(Arrays.asList("A", "B", "C"), storedNames());
        assertFalse(util.getServerInfo("B").isEnabled());
    }

    @Test
    public void oldInstanceDoesNotRevertANewerList() throws Exception {
        ServerUtil old = new ServerUtil(prefs);
        ServerUtil util = new ServerUtil(prefs);
        ServerInfo edited = edit(util, "A");
        edited.setRemoteServerPassword("newer");
        util.updateServer("id-a", "A", edited);
        util.addServer(server("D", "id-d", "x"));

        old.saveDomoticzServers(true); // nothing changed here
        old.saveDomoticzServers(false);

        assertEquals(Arrays.asList("A", "B", "C", "D"), storedNames());
        assertEquals("newer", storedActive().getString("REMOTE_SERVER_PASSWORD"));
    }

    @Test
    public void oldInstanceStillSwitchesAndStoresItsOwnChange() throws Exception {
        ServerUtil old = new ServerUtil(prefs);
        new ServerUtil(prefs).addServer(server("D", "id-d", "x"));

        old.setActiveServer(old.getServerInfo("B"));
        assertEquals("B", storedActive().getString("SERVER_NAME"));

        new ServerUtil(prefs).addServer(server("E", "id-e", "x"));
        old.getActiveServer().setRemoteServerPassword("changed");
        old.saveDomoticzServers(true);

        assertEquals(Arrays.asList("A", "B", "C", "D", "E"), storedNames());
        assertEquals("changed", storedActive().getString("REMOTE_SERVER_PASSWORD"));
    }

    @Test
    public void nothingIsSavedOverADamagedList() {
        prefs.map.put("remote_servers", "nonsense");
        ServerUtil util = new ServerUtil(prefs);

        assertEquals(Result.NOT_SAVED, util.addServer(server("D", "id-d", "x")));
        assertEquals(Result.NOT_SAVED, util.deleteServer("id-a", "A"));
        assertEquals("nonsense", prefs.map.get("remote_servers"));
    }

    /** "Old" is in use but not in the list, which holds another server at the same address. */
    private static FakePrefs missingActiveAtTheSameAddress() {
        FakePrefs prefs = FakePrefs.with(server("Home", "same", "home-user"));
        ServerInfo old = server("Old", "same", "old-user");
        prefs.map.put("active_server", FakePrefs.with(old).map.get("remote_servers").toString()
                .replaceAll("^\\[|\\]$", ""));
        return prefs;
    }

    private static String user(FakePrefs prefs, int index) throws Exception {
        return new JSONArray((String) prefs.map.get("remote_servers")).getJSONObject(index)
                .getString("REMOTE_SERVER_USERNAME");
    }

    @Test
    public void aMissingActiveServerNeverOverwritesOneWithTheSameId() throws Exception {
        FakePrefs prefs = missingActiveAtTheSameAddress();
        ServerUtil util = new ServerUtil(prefs);
        assertEquals("Old", util.getActiveServer().getServerName());

        util.saveDomoticzServers(true);
        assertEquals("home-user", user(prefs, 0));
        assertEquals("Old", storedActive(prefs).getString("SERVER_NAME"));

        assertEquals(Result.OK, util.updateServer("same", "Old", ServerUtil.copyOf(util.getActiveServer())));
        assertEquals("home-user", user(prefs, 0));
        assertEquals("old-user", user(prefs, 1));
    }

    private JSONObject storedActive(FakePrefs from) throws Exception {
        return new JSONObject((String) from.map.get("active_server"));
    }

    @Test
    public void aMissingActiveServerIsNotAddedUnderATakenName() throws Exception {
        prefs.map.put("active_server", new JSONObject().put("SERVER_NAME", "B")
                .put("SERVER_UNIQUE_ID", "id-gone").toString());
        ServerUtil util = new ServerUtil(prefs);

        assertEquals(Result.DUPLICATE_NAME,
                util.updateServer("id-gone", "B", ServerUtil.copyOf(util.getActiveServer())));
        assertEquals(0, prefs.writes);
    }

    @Test
    public void deletingOrDisablingNeedsTheNameAndTheId() {
        ServerUtil util = new ServerUtil(prefs);

        assertEquals(Result.NOT_FOUND, util.deleteServer("id-b", "Old"));
        assertEquals(Result.NOT_FOUND, util.setServerEnabled("id-b", "Old", false));
        assertEquals(Result.NOT_FOUND, util.updateServer("id-b", "Old", edit(util, "B")));
        assertEquals(0, prefs.writes);
    }

    @Test
    public void theActiveCopyTakesTheSuffixedNameOfItsEntry() throws Exception {
        FakePrefs twice = FakePrefs.with(server("A", "id-1", "one"), server("A", "id-2", "two"));
        JSONArray list = new JSONArray((String) twice.map.get("remote_servers"));
        twice.map.put("active_server", list.getJSONObject(1).toString());

        ServerUtil util = new ServerUtil(twice);
        assertEquals("A (2)", util.getActiveServer().getServerName());
        assertEquals(0, twice.writes);
        assertEquals(Result.ACTIVE_SERVER, util.setServerEnabled("id-2", "A (2)", false));

        util.getActiveServer().setRemoteServerUsername("changed");
        util.saveDomoticzServers(true);

        assertEquals("one", user(twice, 0));
        assertEquals("changed", user(twice, 1));
        assertEquals("A (2)", storedActive(twice).getString("SERVER_NAME"));
    }

    @Test
    public void oldInstanceNeverWritesBackItsOldActiveServer() throws Exception {
        for (boolean changed : new boolean[]{false, true}) {
            FakePrefs prefs = FakePrefs.with(server("A", "id-a", "ua"), server("B", "id-b", "ub"));
            ServerUtil old = new ServerUtil(prefs);
            ServerUtil app = new ServerUtil(prefs);
            app.setActiveServer(app.getServerInfo("B")); // the list stays as it was
            if (changed)
                old.getActiveServer().setRemoteServerUsername("stale");

            old.saveDomoticzServers(true);
            old.saveDomoticzServers(false);

            assertEquals("B", storedActive(prefs).getString("SERVER_NAME"));
            assertEquals("ua", user(prefs, 0));
            assertEquals("B", old.getActiveServer().getServerName());
        }
    }

    @Test
    public void oldInstanceCanStillSwitchAfterTheAppSwitched() throws Exception {
        ServerUtil old = new ServerUtil(prefs);
        ServerUtil app = new ServerUtil(prefs);
        app.setActiveServer(app.getServerInfo("B"));

        old.setActiveServer(old.getServerInfo("C"));

        assertEquals("C", storedActive().getString("SERVER_NAME"));
    }

    @Test
    public void aSecondChangeWaitsForTheFirst() throws Exception {
        ServerUtil first = new ServerUtil(prefs);
        ServerUtil second = new ServerUtil(prefs);
        Thread other = new Thread(() -> second.addServer(server("E", "id-e", "x")));
        // between the read and the write of the first change
        prefs.onListRead = () -> {
            other.start();
            try {
                other.join(500);
            } catch (InterruptedException e) {
                throw new AssertionError(e);
            }
        };

        first.addServer(server("D", "id-d", "x"));
        other.join();

        assertEquals(Arrays.asList("A", "B", "C", "D", "E"), storedNames());
    }

    @Test
    public void untouchedFieldsKeepTheirSpaces() {
        assertEquals(" pw ", ServerUtil.typedValue(" pw ", " pw "));
        assertEquals("new", ServerUtil.typedValue(" new ", " pw "));
    }

    @Test
    public void theSessionOfADeletedActiveServerIsNotSentToTheNext() {
        prefs.map.put("SID", "SID=a");
        new ServerUtil(prefs).deleteServer("id-a", "A");
        assertEquals(null, prefs.map.get("SID"));
    }
}
