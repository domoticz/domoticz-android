package nl.hnogames.domoticzapi;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static nl.hnogames.domoticzapi.FakePrefs.server;

import android.content.SharedPreferences;

import org.json.JSONArray;
import org.junit.Test;

import nl.hnogames.domoticzapi.Containers.ServerInfo;
import nl.hnogames.domoticzapi.Utils.ServerUtil;

public class ServerUtilPinnedTest {

    @Test
    public void savePinnedKeepsPinAndWritesPinnedEntry() throws Exception {
        ServerInfo a = server("A", "id-a", "userA");
        ServerInfo b = server("B", "id-b", "userB");
        FakePrefs prefs = FakePrefs.with(a, b);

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
        FakePrefs prefs = FakePrefs.with(server("A", "id-a", "x"), server("B", "id-b", "y"));
        ServerInfo pin = server("B", "id-b", "y");
        ServerUtil util = new ServerUtil(prefs, pin);
        util.saveDomoticzServers(true);
        util.saveDomoticzServers(true);
        assertSame(pin, util.getActiveServer());
    }

    @Test
    public void pinnedSaveSkipsTheWriteAfterAParseError() throws Exception {
        FakePrefs prefs = FakePrefs.with(server("A", "id-a", "x"), server("B", "id-b", "y"));
        // damage the second entry
        JSONArray list = new JSONArray((String) prefs.map.get("remote_servers"));
        list.getJSONObject(1).remove("SERVER_NAME");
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
}
