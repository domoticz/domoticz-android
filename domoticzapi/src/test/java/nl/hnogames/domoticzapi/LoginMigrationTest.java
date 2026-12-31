package nl.hnogames.domoticzapi;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;
import static nl.hnogames.domoticzapi.FakePrefs.server;

import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.Map;

import nl.hnogames.domoticzapi.Containers.ServerInfo;
import nl.hnogames.domoticzapi.Utils.FakeKeys;
import nl.hnogames.domoticzapi.Utils.LoginMigration;
import nl.hnogames.domoticzapi.Utils.LoginVault;
import nl.hnogames.domoticzapi.Utils.LoginVaults;
import nl.hnogames.domoticzapi.Utils.ServerUtil;

/** Saving and migrating logins sealed. */
public class LoginMigrationTest {
    @Rule
    public final TemporaryFolder folder = new TemporaryFolder();

    private final FakeKeys keys = new FakeKeys();
    private long now = 1000;

    @Before
    public void vault() {
        restart();
    }

    @After
    public void usualVault() {
        LoginVaults.use(null);
    }

    /** A vault which remembers nothing, as in a new process. */
    private void restart() {
        LoginVaults.use(new LoginVault(keys, () -> now));
    }

    private static ServerInfo home(String name, String password) {
        ServerInfo server = server(name, "id-" + name, "user");
        server.setRemoteServerPassword(password);
        server.setLocalServerPassword(password + "-local");
        return server;
    }

    /** Three servers in clear text, the first in use, and what the oldest versions left. */
    private static FakePrefs clear() throws Exception {
        FakePrefs prefs = FakePrefs.with(home("A", "one-secret"), home("B", "two-secret"), home("C", "tri-secret"));
        prefs.map.put("active_server", list(prefs).getJSONObject(0).toString());
        prefs.map.put("remote_server_password", "old-secret");
        prefs.map.put("local_server_password", "old-secret");
        return prefs;
    }

    private static JSONArray list(FakePrefs prefs) throws Exception {
        return new JSONArray((String) prefs.map.get("remote_servers"));
    }

    private static JSONObject active(FakePrefs prefs) throws Exception {
        return new JSONObject((String) prefs.map.get("active_server"));
    }

    private boolean run(FakePrefs prefs) {
        return LoginMigration.run(prefs, folder.getRoot());
    }

    private static void holdsNoSecret(FakePrefs prefs) {
        assertFalse(prefs.map.toString().contains("secret"));
    }

    private void readsAll(FakePrefs prefs) {
        restart();
        ServerUtil util = new ServerUtil(prefs);
        String[] passwords = {"one-secret", "two-secret", "tri-secret"};
        assertEquals(passwords.length, util.getServerList().size());
        for (int i = 0; i < passwords.length; i++) {
            ServerInfo server = util.getServerList().get(i);
            assertEquals(passwords[i], server.getRemoteServerPassword());
            assertEquals(passwords[i] + "-local", server.getLocalServerPassword());
        }
        assertEquals("one-secret", util.getActiveServer().getRemoteServerPassword());
    }

    @Test
    public void everyLoginIsSealedAndReadsTheSame() throws Exception {
        FakePrefs prefs = clear();
        assertTrue(run(prefs));

        holdsNoSecret(prefs);
        assertFalse(prefs.map.containsKey("remote_server_password"));
        assertFalse(prefs.map.containsKey("local_server_password"));
        // the list entry and its copy are one sealed text
        assertEquals(list(prefs).getJSONObject(0).getString("LOGIN_SEALED"), active(prefs).getString("LOGIN_SEALED"));
        assertEquals(3, keys.encrypts);
        readsAll(prefs);
    }

    @Test
    public void aSecondRunAndASaveChangeNothing() throws Exception {
        FakePrefs prefs = clear();
        run(prefs);
        Map<String, Object> sealed = new HashMap<>(prefs.map);
        int writes = prefs.writes;
        restart();

        assertTrue(run(prefs));
        assertEquals(writes, prefs.writes);
        new ServerUtil(prefs).saveDomoticzServers(true);
        assertEquals(3, keys.encrypts);
        JSONArray before = new JSONArray((String) sealed.get("remote_servers"));
        for (int i = 0; i < before.length(); i++)
            assertEquals(before.getJSONObject(i).getString("LOGIN_SEALED"),
                    list(prefs).getJSONObject(i).getString("LOGIN_SEALED"));
        readsAll(prefs);
    }

    @Test
    public void aProcessKilledBeforeTheCommitLeavesTheOldTextByteForByte() throws Exception {
        FakePrefs prefs = clear();
        Map<String, Object> before = new HashMap<>(prefs.map);
        prefs.killed = true;
        assertFalse(run(prefs));
        assertEquals(before, prefs.map);
    }

    @Test
    public void aFailedCommitIsNoMigrationAndTheNextRunTriesAgain() throws Exception {
        FakePrefs prefs = clear();
        Map<String, Object> before = new HashMap<>(prefs.map);
        File copy = folder.newFile("damaged_servers_1.json");
        Files.write(copy.toPath(), "{\"REMOTE_SERVER_PASSWORD\":\"copy-secret\"".getBytes(StandardCharsets.UTF_8));
        prefs.commitFails = true;
        prefs.failedCommitStaysInMemory = true;

        assertFalse(run(prefs));
        assertEquals(before, prefs.map);
        assertTrue(read(copy).contains("copy-secret"));

        prefs.commitFails = false;
        assertTrue(run(prefs));
        holdsNoSecret(prefs);
        assertFalse(read(copy).contains("copy-secret"));
    }

    @Test
    public void oneServerWhichCannotBeSealedStaysClearAndTheOthersAreSealed() throws Exception {
        FakePrefs prefs = clear();
        keys.failFor = "two-secret";

        assertTrue(run(prefs));
        assertEquals("two-secret", list(prefs).getJSONObject(1).getString("REMOTE_SERVER_PASSWORD"));
        assertFalse(list(prefs).getJSONObject(1).has("LOGIN_SEALED"));
        assertFalse(list(prefs).getJSONObject(0).has("REMOTE_SERVER_PASSWORD"));
        assertFalse(list(prefs).getJSONObject(2).has("REMOTE_SERVER_PASSWORD"));
        readsAll(prefs);

        // a save tries again, and so does the next start
        keys.failFor = null;
        now += 31_000;
        assertTrue(run(prefs));
        holdsNoSecret(prefs);
        readsAll(prefs);
    }

    @Test
    public void aChangeMadeWhileItSealsSurvives() throws Exception {
        FakePrefs prefs = clear();
        keys.onEncrypt = () -> {
            keys.onEncrypt = null;
            prefs.map.put("remote_servers",
                    ((String) prefs.map.get("remote_servers")).replace("two-secret\"", "new-secret\""));
        };

        assertTrue(run(prefs));
        holdsNoSecret(prefs);
        restart();
        assertEquals("new-secret", new ServerUtil(prefs).getServerList().get(1).getRemoteServerPassword());
    }

    @Test
    public void serversWhichKeepChangingAreLeftToTheNextStart() throws Exception {
        FakePrefs prefs = clear();
        keys.onEncrypt = () -> prefs.map.put("active_server", prefs.map.get("active_server") + " ");

        assertFalse(run(prefs));
        assertEquals(0, prefs.writes);
        assertTrue(((String) prefs.map.get("remote_servers")).contains("one-secret"));
    }

    @Test
    public void aSlowKeyHoldsNoLockOfTheServers() throws Exception {
        FakePrefs prefs = clear();
        boolean[] blocked = {false};
        keys.onEncrypt = () -> {
            Thread other = new Thread(() -> ServerUtil.locked(() -> null));
            other.start();
            try {
                other.join(2000);
            } catch (InterruptedException e) {
                throw new AssertionError();
            }
            blocked[0] |= other.isAlive();
        };

        assertTrue(run(prefs));
        assertFalse(blocked[0]);
    }

    @Test
    public void anInstanceFromBeforeTheMigrationKeepsItsChange() throws Exception {
        FakePrefs prefs = clear();
        ServerUtil old = new ServerUtil(prefs);
        ServerUtil other = new ServerUtil(prefs);
        run(prefs);

        old.getActiveServer().setRemoteServerUsername("someone");
        old.saveDomoticzServers(true);
        assertEquals("someone", list(prefs).getJSONObject(0).getString("REMOTE_SERVER_USERNAME"));
        holdsNoSecret(prefs);

        // one which changed nothing does not write its copy over it
        other.saveDomoticzServers(true);
        assertEquals("someone", list(prefs).getJSONObject(0).getString("REMOTE_SERVER_USERNAME"));
        readsAll(prefs);
    }

    @Test
    public void anActiveServerWhichIsNotInTheListIsSealedOnItsOwn() throws Exception {
        FakePrefs prefs = clear();
        ServerInfo gone = home("Gone", "for-secret");
        prefs.map.put("active_server", new JSONArray((String) FakePrefs.with(gone).map.get("remote_servers"))
                .getJSONObject(0).toString());

        assertTrue(run(prefs));
        holdsNoSecret(prefs);
        assertEquals(3, list(prefs).length());
        restart();
        assertEquals("for-secret", new ServerUtil(prefs).getActiveServer().getRemoteServerPassword());
    }

    @Test
    public void serversWhichShareAnIdKeepTheirOwnLogins() throws Exception {
        FakePrefs prefs = clear();
        JSONArray servers = list(prefs);
        servers.getJSONObject(1).put("SERVER_UNIQUE_ID", "id-A");
        prefs.map.put("remote_servers", servers.toString());

        assertTrue(run(prefs));
        holdsNoSecret(prefs);
        readsAll(prefs);
        new ServerUtil(prefs).saveDomoticzServers(true);
        readsAll(prefs);
    }

    @Test
    public void aLoginIdUsedTwiceIsGivenToOneEntryOnly() throws Exception {
        FakePrefs prefs = clear();
        run(prefs);
        JSONArray servers = list(prefs);
        String id = servers.getJSONObject(0).getString("LOGIN_ID");
        // as an import can leave it: the next entry has the id of the first and a clear password
        JSONObject second = servers.getJSONObject(1);
        second.remove("LOGIN_SEALED");
        second.put("LOGIN_ID", id).put("REMOTE_SERVER_PASSWORD", "two-secret")
                .put("LOCAL_SERVER_PASSWORD", "two-secret-local");
        String imported = servers.toString();
        for (boolean migrate : new boolean[]{true, false}) {
            prefs.map.put("remote_servers", imported);
            restart();
            if (migrate) assertTrue(run(prefs));
            else new ServerUtil(prefs).saveDomoticzServers(true);
            holdsNoSecret(prefs);
            assertEquals(id, list(prefs).getJSONObject(0).getString("LOGIN_ID"));
            assertNotEquals(id, list(prefs).getJSONObject(1).getString("LOGIN_ID"));
            readsAll(prefs);
        }
    }

    @Test
    public void aListWhichDoesNotParseIsNotWritten() {
        FakePrefs prefs = new FakePrefs();
        prefs.map.put("remote_servers", "[{\"REMOTE_SERVER_PASSWORD\":\"one-secret\"");
        prefs.map.put("remote_server_password", "old-secret");
        Map<String, Object> before = new HashMap<>(prefs.map);

        assertFalse(run(prefs));
        assertEquals(0, prefs.writes);
        assertEquals(before, prefs.map);
    }

    @Test
    public void withoutAServerListTheOldPasswordsStay() {
        for (String list : new String[]{null, "", "[]"}) {
            FakePrefs prefs = new FakePrefs();
            if (list != null) prefs.map.put("remote_servers", list);
            prefs.map.put("remote_server_password", "old-secret");

            assertTrue(run(prefs));
            assertEquals("old-secret", prefs.map.get("remote_server_password"));
        }
    }

    @Test
    public void anEntryWhichCannotBeReadStaysAsItIs() throws Exception {
        FakePrefs prefs = clear();
        String broken = "{\"SERVER_NAME\":null,\"REMOTE_SERVER_PASSWORD\":\"bad\",\"X\":null}";
        String stored = (String) prefs.map.get("remote_servers");
        prefs.map.put("remote_servers", stored.substring(0, stored.length() - 1) + "," + broken + ",7]");

        assertTrue(run(prefs));
        assertTrue(((String) prefs.map.get("remote_servers")).endsWith("," + broken + ",7]"));
        holdsNoSecret(prefs);
    }

    @Test
    public void aTemporaryKeyFailureWritesTextAndIdBackUnchanged() throws Exception {
        FakePrefs prefs = clear();
        run(prefs);
        String list = (String) prefs.map.get("remote_servers");
        keys.failing = true;
        restart();

        assertTrue(run(prefs));
        ServerUtil util = new ServerUtil(prefs);
        util.saveDomoticzServers(true);
        JSONObject entry = list(prefs).getJSONObject(0);
        assertEquals(new JSONArray(list).getJSONObject(0).getString("LOGIN_SEALED"), entry.getString("LOGIN_SEALED"));
        assertEquals(new JSONArray(list).getJSONObject(0).getString("LOGIN_ID"), entry.getString("LOGIN_ID"));

        keys.failing = false;
        now += 60_000;
        util.openActiveLogin();
        assertEquals("one-secret", util.getActiveServer().getRemoteServerPassword());
        // the entry of the list recovers with the copy in use: a save writes neither over the other
        assertEquals("one-secret", util.getServerList().get(0).getRemoteServerPassword());
        assertFalse(util.getServerList().get(0).hasUnreadableLogin());
        util.saveDomoticzServers(true);
        readsAll(prefs);
    }

    @Test
    public void aGoneKeyKeepsTheOldTextAndNewLoginsGetANewKey() throws Exception {
        FakePrefs prefs = clear();
        run(prefs);
        String old = list(prefs).getJSONObject(1).getString("LOGIN_SEALED");
        keys.keys.clear();
        restart();

        ServerUtil util = new ServerUtil(prefs);
        ServerInfo typed = ServerUtil.copyOf(util.getServerList().get(0));
        typed.setRemoteServerPassword("new-secret");
        typed.setLocalServerPassword("new-secret-local");
        assertEquals(ServerUtil.Result.OK, util.updateServer("id-A", "A", typed));

        holdsNoSecret(prefs);
        assertEquals(old, list(prefs).getJSONObject(1).getString("LOGIN_SEALED"));
        assertTrue(list(prefs).getJSONObject(0).getString("LOGIN_SEALED").startsWith("v1:2:"));
    }

    @Test
    public void aPhoneWhichCannotSealSavesInClearAndTriesAgain() throws Exception {
        FakePrefs prefs = clear();
        keys.failing = true;
        ServerUtil util = new ServerUtil(prefs);
        util.saveDomoticzServers(true);
        assertEquals("one-secret", list(prefs).getJSONObject(0).getString("REMOTE_SERVER_PASSWORD"));
        assertEquals("one-secret", active(prefs).getString("REMOTE_SERVER_PASSWORD"));
        assertFalse(list(prefs).getJSONObject(0).has("LOGIN_ID"));

        keys.failing = false;
        now += 31_000;
        util.saveDomoticzServers(true);
        assertFalse(((String) prefs.map.get("remote_servers")).contains("secret"));
        assertFalse(((String) prefs.map.get("active_server")).contains("secret"));
    }

    @Test
    public void addingAndEditingWriteSealed() throws Exception {
        FakePrefs prefs = clear();
        prefs.map.remove("remote_server_password");
        prefs.map.remove("local_server_password");
        ServerUtil util = new ServerUtil(prefs);
        assertEquals(ServerUtil.Result.OK, util.addServer(home("D", "for-secret")));
        holdsNoSecret(prefs);
        ServerInfo edited = ServerUtil.copyOf(util.getServerList().get(0));
        edited.setRemoteServerPassword("new-secret");
        assertEquals(ServerUtil.Result.OK, util.updateServer("id-A", "A", edited));
        holdsNoSecret(prefs);
        assertEquals(list(prefs).getJSONObject(0).getString("LOGIN_SEALED"), active(prefs).getString("LOGIN_SEALED"));
    }

    @Test
    public void aPinnedSaveWritesSealedAndKeepsWhatWasTypedElsewhere() throws Exception {
        for (boolean unreadable : new boolean[]{true, false}) {
            keys.failing = false;
            FakePrefs prefs = clear();
            run(prefs);
            keys.failing = unreadable;
            restart();
            ServerInfo pin = ServerUtil.copyOf(new ServerUtil(prefs).getServerList().get(1));
            assertEquals(unreadable, pin.hasUnreadableLogin());
            ServerUtil pinned = new ServerUtil(prefs, pin);
            keys.failing = false;
            now += 60_000;

            ServerInfo typed = ServerUtil.copyOf(new ServerUtil(prefs).getServerList().get(1));
            typed.setRemoteServerPassword("new-secret");
            typed.setLocalServerPassword("new-secret-local");
            assertEquals(ServerUtil.Result.OK, new ServerUtil(prefs).updateServer("id-B", "B", typed));
            String list = (String) prefs.map.get("remote_servers");

            pinned.saveDomoticzServers(true);
            assertEquals(list, prefs.map.get("remote_servers"));

            // what is typed on the pinned one itself is stored
            pin.setRemoteServerPassword("pin-secret");
            pinned.saveDomoticzServers(true);
            holdsNoSecret(prefs);
            restart();
            assertEquals("pin-secret", new ServerUtil(prefs).getServerList().get(1).getRemoteServerPassword());
        }
    }

    @Test
    public void aPinnedServerWhoseLoginIsReadLaterStillSaves() throws Exception {
        FakePrefs prefs = clear();
        run(prefs);
        keys.failing = true;
        restart();
        ServerInfo pin = ServerUtil.copyOf(new ServerUtil(prefs).getServerList().get(0));
        ServerUtil pinned = new ServerUtil(prefs, pin);
        keys.failing = false;
        now += 60_000;
        pinned.openActiveLogin();
        assertEquals("one-secret", pin.getRemoteServerPassword());

        pin.setServerUniqueId("id-A");
        pin.setEnabled(false);
        pinned.saveDomoticzServers(true);
        assertFalse(list(prefs).getJSONObject(0).getBoolean("ENABLED"));
        readsAll(prefs);
    }

    @Test
    public void anUnreadableLoginIsNeverSealedAgain() throws Exception {
        FakePrefs prefs = clear();
        run(prefs);
        keys.failing = true;
        restart();
        ServerUtil util = new ServerUtil(prefs);
        keys.failing = false;
        int encrypts = keys.encrypts;

        util.saveDomoticzServers(true);
        assertTrue(run(prefs));
        assertEquals(encrypts, keys.encrypts);
    }

    @Test
    public void damagedCopiesLoseTheirPasswordsAndKeepTheirServers() throws Exception {
        File unparsable = folder.newFile("damaged_servers_1.json");
        Files.write(unparsable.toPath(), ("[{\"SERVER_NAME\":\"Home\",\"REMOTE_SERVER_PASSWORD\":\"a-secret\\\"}\","
                + "\"LOCAL_SERVER_PASSWORD\" : 12345,\"mUsers\":[{\"Password\":\"hash-secret\"}],"
                + "\"REMOTE_SERVER_URL\":\"home.example\"},{\"LOCAL_SERVER_PASSWORD\":\"cut-secret\\")
                .getBytes(StandardCharsets.UTF_8));
        File other = folder.newFile("other.json");
        Files.write(other.toPath(), "{\"Password\":\"b-secret\"}".getBytes(StandardCharsets.UTF_8));

        assertTrue(run(clear()));
        String stripped = read(unparsable);
        assertFalse(stripped, stripped.contains("secret"));
        assertFalse(stripped, stripped.contains("12345"));
        assertTrue(stripped.contains("home.example"));
        assertTrue(stripped.contains("Home"));
        assertTrue(read(other).contains("b-secret"));
        assertEquals(2, folder.getRoot().list().length);
    }

    @Test
    public void anErrorStopsTheMigrationButNotTheStart() {
        SharedPreferences broken = (SharedPreferences) Proxy.newProxyInstance(
                SharedPreferences.class.getClassLoader(), new Class<?>[]{SharedPreferences.class},
                (proxy, method, args) -> {
                    // nothing may be written after it
                    assertEquals("getString", method.getName());
                    throw new ExceptionInInitializerError();
                });
        assertFalse(LoginMigration.run(broken, folder.getRoot()));
    }

    @Test
    public void damagedCopiesLoseTheLoginsInAddressesAndInQuotedServers() throws Exception {
        String quoted = new JSONObject().put("SERVER_NAME", "Quoted").put("REMOTE_SERVER_PASSWORD", "one-se\"cret\\")
                .put("LOCAL_SERVER_URL", "https://admin:two-secret@quoted.example").toString();
        String list = new JSONArray()
                .put(quoted)
                .put(new JSONObject().put("SERVER_NAME", "Home")
                        .put("REMOTE_SERVER_URL", "admin:tri-secret@home.example")
                        .put("LOCAL_SERVER_URL", "http://admin:for-secret@local.example/path")
                        .put("REMOTE_SERVER_DIRECTORY", "admin:fiv-secret@host/folder")
                        .put("LOCAL_SERVER_DIRECTORY", "my@folder"))
                .toString();
        File copy = folder.newFile("damaged_servers_1.json");
        Files.write(copy.toPath(), (list + "[").getBytes(StandardCharsets.UTF_8));

        assertTrue(run(clear()));

        String stripped = read(copy);
        assertFalse(stripped, stripped.contains("secret"));
        assertFalse(stripped, stripped.contains("cret"));
        for (String kept : new String[]{"Quoted", "quoted.example", "home.example", "local.example", "host/folder",
                "my@folder"})
            assertTrue(kept + " in " + stripped, stripped.replace("\\/", "/").contains(kept));
        JSONArray readable = new JSONArray(stripped.substring(0, stripped.length() - 1));
        assertEquals(2, readable.length());
        assertEquals("Quoted", new JSONObject(readable.getString(0)).getString("SERVER_NAME"));
    }

    @Test
    public void aNewDamagedCopyHoldsNoPasswordAndTheNewListIsSealed() throws Exception {
        FakePrefs prefs = new FakePrefs();
        prefs.map.put("remote_servers", "[{\"REMOTE_SERVER_PASSWORD\":\"one-secret\"");
        prefs.map.put("active_server", new JSONArray((String) FakePrefs.with(home("A", "two-secret")).map
                .get("remote_servers")).getJSONObject(0).toString());

        assertTrue(new ServerUtil(prefs).replaceDamagedList(folder.getRoot()));
        holdsNoSecret(prefs);
        assertFalse(read(folder.getRoot().listFiles()[0]).contains("secret"));
    }

    private static String read(File file) throws Exception {
        return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
    }
}
