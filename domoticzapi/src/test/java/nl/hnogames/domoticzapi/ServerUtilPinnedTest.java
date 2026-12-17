package nl.hnogames.domoticzapi;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

import android.content.SharedPreferences;

import com.google.gson.GsonBuilder;

import org.json.JSONArray;
import org.junit.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

import nl.hnogames.domoticzapi.Containers.ServerInfo;
import nl.hnogames.domoticzapi.Utils.ServerUtil;

public class ServerUtilPinnedTest {

    private static ServerInfo server(String name, String id, String user) {
        ServerInfo s = new ServerInfo();
        s.setServerName(name);
        s.setServerUniqueId(id);
        s.setRemoteServerUsername(user);
        s.setRemoteServerPassword("pw");
        s.setRemoteServerUrl("host");
        s.setRemoteServerDirectory("");
        s.setRemoteServerPort("8080");
        s.setRemoteServerSecure(false);
        s.setRemoteServerAuthentication(false);
        s.setIsLocalServerAddressDifferent(false);
        s.setUseOnlyLocal(false);
        s.setLocalServerUsername("");
        s.setLocalServerPassword("");
        s.setLocalServerUrl("");
        s.setLocalServerPort("");
        s.setLocalServerDirectory("");
        s.setLocalServerSecure(false);
        s.setLocalServerAuthentication(false);
        s.setEnabled(true);
        return s;
    }

    private static FakePrefs prefsWith(ServerInfo... servers) {
        ArrayList<ServerInfo> list = new ArrayList<>();
        for (ServerInfo s : servers) list.add(s);
        FakePrefs p = new FakePrefs();
        p.map.put("remote_servers",
                new GsonBuilder().excludeFieldsWithoutExposeAnnotation().create().toJson(list));
        return p;
    }

    @Test
    public void savePinnedKeepsPinAndWritesPinnedEntry() throws Exception {
        ServerInfo a = server("A", "id-a", "userA");
        ServerInfo b = server("B", "id-b", "userB");
        FakePrefs prefs = prefsWith(a, b);

        ServerInfo pin = server("B", "id-b", "userB");
        ServerUtil util = new ServerUtil(prefs, pin);
        // a reload would pick list entry 0 (A) as active server
        pin.setRemoteServerUsername("changed");
        util.saveDomoticzServers(true);

        assertSame(pin, util.getActiveServer());
        JSONArray written = new JSONArray((String) prefs.map.get("remote_servers"));
        assertEquals(2, written.length());
        assertEquals("userA", written.getJSONObject(0).getString("REMOTE_SERVER_USERNAME"));
        assertEquals("changed", written.getJSONObject(1).getString("REMOTE_SERVER_USERNAME"));
        assertEquals(null, prefs.map.get("active_server"));
    }

    @Test
    public void pinSurvivesRepeatedSaves() {
        FakePrefs prefs = prefsWith(server("A", "id-a", "x"), server("B", "id-b", "y"));
        ServerInfo pin = server("B", "id-b", "y");
        ServerUtil util = new ServerUtil(prefs, pin);
        util.saveDomoticzServers(true);
        util.saveDomoticzServers(true);
        assertSame(pin, util.getActiveServer());
    }

    @Test
    public void pinnedSaveSkipsTheWriteAfterAParseError() throws Exception {
        FakePrefs prefs = prefsWith(server("A", "id-a", "x"), server("B", "id-b", "y"));
        // damage the second entry so the load stops part-way
        JSONArray list = new JSONArray((String) prefs.map.get("remote_servers"));
        list.getJSONObject(1).remove("REMOTE_SERVER_URL");
        String damaged = list.toString();
        prefs.map.put("remote_servers", damaged);

        ServerInfo pin = server("A", "id-a", "changed");
        ServerUtil util = new ServerUtil(prefs, pin);
        util.saveDomoticzServers(true);

        assertEquals(damaged, prefs.map.get("remote_servers"));
    }

    @Test
    public void pinnedConstructorToleratesNullPrefs() {
        ServerInfo pin = server("A", "id-a", "x");
        ServerUtil util = new ServerUtil((SharedPreferences) null, pin);
        util.saveDomoticzServers(true);
        assertSame(pin, util.getActiveServer());
    }

    /** Minimal in-memory SharedPreferences; only string get/put is supported. */
    private static class FakePrefs implements SharedPreferences {
        final Map<String, Object> map = new HashMap<>();

        @Override public String getString(String k, String d) {
            return map.containsKey(k) ? (String) map.get(k) : d;
        }
        @Override public Editor edit() {
            return new Editor() {
                @Override public Editor putString(String k, String v) { map.put(k, v); return this; }
                @Override public void apply() { }
                @Override public boolean commit() { return true; }
                @Override public Editor putStringSet(String k, Set<String> v) { throw new UnsupportedOperationException(); }
                @Override public Editor putInt(String k, int v) { throw new UnsupportedOperationException(); }
                @Override public Editor putLong(String k, long v) { throw new UnsupportedOperationException(); }
                @Override public Editor putFloat(String k, float v) { throw new UnsupportedOperationException(); }
                @Override public Editor putBoolean(String k, boolean v) { throw new UnsupportedOperationException(); }
                @Override public Editor remove(String k) { map.remove(k); return this; }
                @Override public Editor clear() { map.clear(); return this; }
            };
        }
        @Override public Map<String, ?> getAll() { return map; }
        @Override public Set<String> getStringSet(String k, Set<String> d) { return d; }
        @Override public int getInt(String k, int d) { return d; }
        @Override public long getLong(String k, long d) { return d; }
        @Override public float getFloat(String k, float d) { return d; }
        @Override public boolean getBoolean(String k, boolean d) { return d; }
        @Override public boolean contains(String k) { return map.containsKey(k); }
        @Override public void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l) { }
        @Override public void unregisterOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l) { }
    }
}
