package nl.hnogames.domoticzapi;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static nl.hnogames.domoticzapi.FakePrefs.server;

import com.android.volley.Answers;
import com.android.volley.Request;
import com.android.volley.RequestQueue;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;

import nl.hnogames.domoticzapi.Containers.PlanInfo;
import nl.hnogames.domoticzapi.Containers.ServerInfo;
import nl.hnogames.domoticzapi.Interfaces.PlansReceiver;
import nl.hnogames.domoticzapi.Utils.BasicOrigins;
import nl.hnogames.domoticzapi.Utils.LoginHeaders;
import nl.hnogames.domoticzapi.Utils.RequestUtil;
import nl.hnogames.domoticzapi.Utils.FakeKeys;
import nl.hnogames.domoticzapi.Utils.LoginVault;
import nl.hnogames.domoticzapi.Utils.LoginVaults;
import nl.hnogames.domoticzapi.Utils.ServerUtil;
import nl.hnogames.domoticzapi.Utils.SessionUtil;
import nl.hnogames.domoticzapi.Utils.SignInNeededException;
import nl.hnogames.domoticzapi.Utils.TwoFactor;

public class SealedLoginTest {
    private static final String LOGIN = "login:L1";

    private final FakeKeys keys = new FakeKeys();
    private long now = 1000;
    private final List<String> asked = new ArrayList<>();
    private String sealed;

    @Before
    public void seal() {
        sealed = new LoginVault(keys).seal(LOGIN, new LoginVault.Logins("remote-pw", "local-pw", null));
        restart();
        BasicOrigins.clear();
        TwoFactor.listener = (server, background) -> asked.add(server);
    }

    @After
    public void reset() {
        LoginVaults.use(null);
        TwoFactor.listener = null;
        BasicOrigins.clear();
    }

    /** A vault which remembers nothing, as in a new process. */
    private void restart() {
        LoginVaults.use(new LoginVault(keys, () -> now));
    }

    private void unreadable() {
        keys.failing = true;
        restart();
    }

    private void readableAgain() {
        keys.failing = false;
        now += 60_000;
    }

    private JSONObject entry(String name, String id) throws Exception {
        FakePrefs one = FakePrefs.with(server(name, id, "user"));
        JSONObject entry = new JSONArray((String) one.map.get("remote_servers")).getJSONObject(0);
        entry.remove("REMOTE_SERVER_PASSWORD");
        entry.remove("LOCAL_SERVER_PASSWORD");
        return entry;
    }

    /** "Home" with a sealed login, in use, and "Other" in clear text. */
    private FakePrefs prefs() throws Exception {
        JSONObject home = entry("Home", "id").put("LOGIN_ID", "L1").put("LOGIN_SEALED", sealed);
        FakePrefs prefs = FakePrefs.with(server("Other", "other", "user"));
        JSONArray list = new JSONArray((String) prefs.map.get("remote_servers"));
        prefs.map.put("remote_servers", new JSONArray().put(home).put(list.getJSONObject(0)).toString());
        prefs.map.put("active_server", home.toString());
        return prefs;
    }

    private static JSONObject stored(FakePrefs prefs, String name) throws Exception {
        JSONArray list = new JSONArray((String) prefs.map.get("remote_servers"));
        for (int i = 0; i < list.length(); i++)
            if (list.getJSONObject(i).getString("SERVER_NAME").equals(name)) return list.getJSONObject(i);
        return null;
    }

    private static JSONObject active(FakePrefs prefs) throws Exception {
        return new JSONObject((String) prefs.map.get("active_server"));
    }

    private void keptWhole(JSONObject server) throws Exception {
        assertEquals(sealed, server.getString("LOGIN_SEALED"));
        assertEquals("L1", server.getString("LOGIN_ID"));
    }

    @Test
    public void anOpenedLoginIsThatOfClearStorage() throws Exception {
        ServerUtil util = new ServerUtil(prefs());
        for (ServerInfo home : new ServerInfo[]{util.getActiveServer(), util.getServerList().get(0)}) {
            assertEquals("remote-pw", home.getRemoteServerPassword());
            assertEquals("local-pw", home.getLocalServerPassword());
            assertFalse(home.hasUnreadableLogin());
            assertEquals("L1", home.getLoginId());
        }
    }

    @Test
    public void anOpenedLoginIsWrittenSealedAsItWas() throws Exception {
        FakePrefs prefs = prefs();
        new ServerUtil(prefs).saveDomoticzServers(true);
        for (JSONObject home : new JSONObject[]{stored(prefs, "Home"), active(prefs)}) {
            keptWhole(home);
            assertFalse(home.has("REMOTE_SERVER_PASSWORD"));
            assertFalse(home.has("LOCAL_SERVER_PASSWORD"));
        }
    }

    @Test
    public void aServerWithoutAPasswordGetsNoNewFields() {
        ServerInfo open = server("Other", "other", "user");
        open.setRemoteServerPassword("");
        FakePrefs prefs = FakePrefs.with(open);
        new ServerUtil(prefs).saveDomoticzServers(true);
        assertFalse(((String) prefs.map.get("remote_servers")).contains("LOGIN_"));
        assertFalse(((String) prefs.map.get("active_server")).contains("LOGIN_"));
    }

    @Test
    public void aClearPasswordCountsBeforeASealedText() throws Exception {
        JSONObject home = entry("Home", "id").put("LOGIN_SEALED", sealed).put("REMOTE_SERVER_PASSWORD", "clear");
        FakePrefs prefs = new FakePrefs();
        prefs.map.put("remote_servers", new JSONArray().put(home).toString());
        ServerInfo read = new ServerUtil(prefs).getActiveServer();
        assertEquals("clear", read.getRemoteServerPassword());
        assertFalse(read.hasUnreadableLogin());
    }

    @Test
    public void anUnreadableLoginSurvivesEverySave() throws Exception {
        FakePrefs prefs = prefs();
        unreadable();
        ServerUtil util = new ServerUtil(prefs);
        assertTrue(util.getActiveServer().hasUnreadableLogin());
        assertEquals("", util.getActiveServer().getRemoteServerPassword());

        util.saveDomoticzServers(true);
        keptWhole(stored(prefs, "Home"));
        keptWhole(active(prefs));

        ServerInfo home = ServerUtil.copyOf(util.getServerList().get(0));
        home.setRemoteServerUsername("someone");
        home.setServerName("House");
        assertEquals(ServerUtil.Result.OK, util.updateServer("id", "Home", home));
        keptWhole(stored(prefs, "House"));
        keptWhole(active(prefs));

        ServerInfo other = util.getServerList().get(1);
        util.setActiveServer(other);
        util.setActiveServer(new ServerUtil(prefs).getServerList().get(0));
        assertEquals(ServerUtil.Result.OK, util.setServerEnabled("other", "Other", false));
        keptWhole(stored(prefs, "House"));
        keptWhole(active(prefs));

        ServerUtil pinned = new ServerUtil(prefs, new ServerUtil(prefs).getServerList().get(0));
        pinned.saveDomoticzServers(true);
        keptWhole(stored(prefs, "House"));
    }

    @Test
    public void anAddedCopyKeepsItsIdAndTextTogether() throws Exception {
        FakePrefs prefs = prefs();
        unreadable();
        ServerUtil util = new ServerUtil(prefs);
        ServerInfo copy = ServerUtil.copyOf(util.getServerList().get(0));
        copy.setServerName("Copy");
        assertEquals(ServerUtil.Result.OK, util.addServer(copy));
        keptWhole(stored(prefs, "Copy"));
        keptWhole(stored(prefs, "Home"));
    }

    @Test
    public void anAddedCopyOfAReadableLoginGetsAnIdOfItsOwn() throws Exception {
        FakePrefs prefs = prefs();
        ServerUtil util = new ServerUtil(prefs);
        ServerInfo copy = ServerUtil.copyOf(util.getServerList().get(0));
        copy.setServerName("Copy");
        assertEquals(ServerUtil.Result.OK, util.addServer(copy));
        assertNotEquals("L1", stored(prefs, "Copy").getString("LOGIN_ID"));
        assertFalse(stored(prefs, "Copy").has("REMOTE_SERVER_PASSWORD"));
        assertEquals("remote-pw", new ServerUtil(prefs).getServerInfo("Copy").getRemoteServerPassword());
    }

    @Test
    public void reassignedServerIdsLeaveTheLoginWhole() throws Exception {
        FakePrefs prefs = prefs();
        JSONArray list = new JSONArray((String) prefs.map.get("remote_servers"));
        list.getJSONObject(1).put("SERVER_UNIQUE_ID", "id");
        prefs.map.put("remote_servers", list.toString());
        unreadable();
        new ServerUtil(prefs).saveDomoticzServers(true);
        assertNotEquals("id", stored(prefs, "Home").getString("SERVER_UNIQUE_ID"));
        keptWhole(stored(prefs, "Home"));
        keptWhole(active(prefs));
        readableAgain();
        assertEquals("remote-pw", new ServerUtil(prefs).getActiveServer().getRemoteServerPassword());
    }

    @Test
    public void aTextOfALaterVersionOrWithATokenIsKept() throws Exception {
        String token = new LoginVault(keys).seal(LOGIN, new LoginVault.Logins("remote-pw", null, "token"));
        for (String later : new String[]{"v2:" + sealed.substring(3), token}) {
            sealed = later;
            FakePrefs prefs = prefs();
            ServerUtil util = new ServerUtil(prefs);
            assertTrue(util.getActiveServer().hasUnreadableLogin());
            util.saveDomoticzServers(true);
            keptWhole(stored(prefs, "Home"));
            keptWhole(active(prefs));
        }
    }

    @Test
    public void aTypedPasswordReplacesAnUnreadableLogin() throws Exception {
        FakePrefs prefs = prefs();
        unreadable();
        ServerUtil util = new ServerUtil(prefs);
        ServerInfo home = ServerUtil.copyOf(util.getServerList().get(0));
        home.setRemoteServerPassword("");
        assertTrue(home.hasUnreadableLogin());
        home.setRemoteServerPassword("typed");
        assertEquals(ServerUtil.Result.OK, util.updateServer("id", "Home", home));
        for (JSONObject written : new JSONObject[]{stored(prefs, "Home"), active(prefs)}) {
            assertEquals("typed", written.getString("REMOTE_SERVER_PASSWORD"));
            assertFalse(written.has("LOGIN_SEALED"));
            assertFalse(written.has("LOGIN_ID"));
        }
    }

    @Test
    public void listChecksDoNotAskForTheKeys() throws Exception {
        FakePrefs prefs = prefs();
        String list = (String) prefs.map.get("remote_servers");
        int decrypts = keys.decrypts;
        assertTrue(ServerUtil.isReadableServerList(list));
        ServerUtil.readStored(list, (String) prefs.map.get("active_server"));
        assertEquals(decrypts, keys.decrypts);
    }

    @Test
    public void theSameLoginSealedAndInClearTextKeepsTheSessions() throws Exception {
        FakePrefs prefs = prefs();
        String sealedList = (String) prefs.map.get("remote_servers");
        String sealedActive = (String) prefs.map.get("active_server");
        new ServerUtil(prefs).saveDomoticzServers(true);
        assertTrue(ServerUtil.staleSessionKeys(new HashSet<>(), sealedList, sealedActive,
                (String) prefs.map.get("remote_servers"), (String) prefs.map.get("active_server")).isEmpty());
    }

    @Test
    public void anOldInstanceStillSavesAfterTheLoginWasWrittenInClearText() throws Exception {
        FakePrefs prefs = prefs();
        ServerUtil old = new ServerUtil(prefs);
        new ServerUtil(prefs).saveDomoticzServers(true);
        old.getActiveServer().setRemoteServerUsername("someone");
        old.saveDomoticzServers(true);
        assertEquals("someone", stored(prefs, "Home").getString("REMOTE_SERVER_USERNAME"));
    }

    @Test
    public void aLoginReadLaterIsNoChangeOfItsOwn() throws Exception {
        FakePrefs prefs = prefs();
        unreadable();
        ServerUtil old = new ServerUtil(prefs);
        readableAgain();
        ServerInfo newer = ServerUtil.copyOf(old.getServerList().get(0));
        newer.openLogin();
        newer.setRemoteServerUsername("newer");
        assertEquals(ServerUtil.Result.OK, new ServerUtil(prefs).updateServer("id", "Home", newer));

        old.openActiveLogin();
        assertEquals("remote-pw", old.getActiveServer().getRemoteServerPassword());
        old.saveDomoticzServers(true);

        assertEquals("newer", stored(prefs, "Home").getString("REMOTE_SERVER_USERNAME"));
    }

    private static final class Queued extends RequestQueue {
        final List<Request<?>> all = new ArrayList<>();

        Queued() {
            super(null, null, 0, null);
        }

        @Override
        public <T> Request<T> add(Request<T> request) {
            all.add(request);
            return request;
        }
    }

    private static final class Read implements PlansReceiver {
        Exception error;

        @Override
        public void OnReceivePlans(ArrayList<PlanInfo> plans) {
        }

        @Override
        public void onError(Exception e) {
            error = e;
        }
    }

    private final Queued queue = new Queued();

    private Domoticz domoticz(FakePrefs prefs, SessionUtil session) {
        return new Domoticz(queue, new ServerUtil(prefs), session, bytes -> "encoded");
    }

    /** Refuses every request there is, and gives how many there were. */
    private int refuseAll() {
        int answered = 0;
        while (answered < queue.all.size() && answered < 10) Answers.refuse(queue.all.get(answered++), 401);
        return answered;
    }

    @Test
    public void aRefusalWithAnUnreadableLoginAsksNobodyForACode() throws Exception {
        final int[] told = {0};
        TwoFactor.listener = new TwoFactor.Listener() {
            @Override
            public void onSignInNeeded(String server, boolean background) {
                asked.add(server);
            }

            @Override
            public void onLoginUnreadable() {
                told[0]++;
            }
        };
        for (TwoFactor.State state : TwoFactor.State.values()) {
            FakePrefs prefs = prefs();
            unreadable();
            SessionUtil session = new SessionUtil(prefs, "s" + state);
            session.setSecondFactor("Home", state);
            queue.all.clear();
            Read read = new Read();
            domoticz(prefs, session).getPlans(read);

            assertTrue(refuseAll() < 10);

            assertTrue(state.name(), read.error instanceof SignInNeededException);
            assertTrue(state.name(), asked.isEmpty());
            assertEquals(state, session.getSecondFactor("Home"));
            // no retry with Basic, and no user name with an empty password
            assertEquals(state.name(), 1, queue.all.size());
            for (Request<?> request : queue.all) {
                assertEquals(Request.Method.GET, request.getMethod());
                assertNull(request.getHeaders().get("Authorization"));
            }
        }
        assertEquals(TwoFactor.State.values().length, told[0]);
    }

    @Test
    public void aRefusedPostWithAnUnreadableLoginCarriesNoAuthorization() throws Exception {
        FakePrefs prefs = prefs();
        unreadable();
        ServerInfo home = new ServerUtil(prefs).getActiveServer();
        LoginHeaders headers = LoginHeaders.password(home.getRemoteServerUsername(), home.getRemoteServerPassword())
                .withoutBasic();
        RequestUtil.makeJsonPostRequest(null, "https://home.example/json.htm", new HashMap<>(),
                new SessionUtil(prefs, "post"), headers, queue, false, new RequestUtil.Attempt());

        assertEquals(1, refuseAll());
        assertEquals(Request.Method.POST, queue.all.get(0).getMethod());
        assertNull(queue.all.get(0).getHeaders().get("Authorization"));
    }

    @Test
    public void aUserSwitchOverAnUnreadableLoginKeepsBothSidesUsable() throws Exception {
        FakePrefs prefs = prefs();
        unreadable();
        domoticz(prefs, new SessionUtil(prefs, "switch")).setUserCredentials("admin", "typed");

        for (JSONObject written : new JSONObject[]{stored(prefs, "Home"), active(prefs)}) {
            assertEquals("typed", written.getString("REMOTE_SERVER_PASSWORD"));
            assertEquals("typed", written.getString("LOCAL_SERVER_PASSWORD"));
            assertEquals("admin", written.getString("LOCAL_SERVER_USERNAME"));
            assertFalse(written.has("LOGIN_SEALED"));
        }
    }

    @Test
    public void aFailureIsLastingOnlyAtASecondTryLater() throws Exception {
        FakePrefs prefs = prefs();
        unreadable();
        assertFalse(new ServerUtil(prefs).getActiveServer().hasLastingUnreadableLogin());
        assertFalse(new ServerUtil(prefs).getActiveServer().hasLastingUnreadableLogin());
        now += 31_000;
        assertTrue(new ServerUtil(prefs).getActiveServer().hasLastingUnreadableLogin());
        readableAgain();
        assertFalse(new ServerUtil(prefs).getActiveServer().hasLastingUnreadableLogin());
    }

    @Test
    public void aLongLivedInstanceReadsTheLoginLater() throws Exception {
        FakePrefs prefs = prefs();
        unreadable();
        Domoticz domoticz = domoticz(prefs, new SessionUtil(prefs, "s"));
        assertEquals("", domoticz.getUserCredentials(Domoticz.Authentication.PASSWORD));
        readableAgain();
        String password = domoticz.getUserCredentials(Domoticz.Authentication.PASSWORD);
        assertTrue(password, password.endsWith("-pw"));
        assertNull(domoticz.getServerUtil().getActiveServer().getSealedLogin());
    }
}
