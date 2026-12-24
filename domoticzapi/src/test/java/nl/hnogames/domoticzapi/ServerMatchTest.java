package nl.hnogames.domoticzapi;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import nl.hnogames.domoticzapi.Containers.ServerInfo;
import nl.hnogames.domoticzapi.Utils.ServerMatch;
import nl.hnogames.domoticzapi.Utils.ServerUtil;

public class ServerMatchTest {
    private static ServerInfo server(String id, String name) {
        ServerInfo s = new ServerInfo();
        s.setServerUniqueId(id);
        s.setServerName(name);
        return s;
    }

    @Test
    public void idMatchWinsOverNameMatch() {
        ServerInfo byName = server("a", "Home");
        ServerInfo byId = server("b", "Other");
        List<ServerInfo> list = Arrays.asList(byName, byId);
        assertSame(byId, ServerMatch.find(list, "b", "Home"));
    }

    @Test
    public void nameFallbackWhenIdUnknown() {
        ServerInfo home = server("a", "Home");
        List<ServerInfo> list = Arrays.asList(home, server("b", "Other"));
        assertSame(home, ServerMatch.find(list, "zzz", "Home"));
    }

    @Test
    public void noMatchGivesNull() {
        List<ServerInfo> list = Arrays.asList(server("a", "Home"));
        assertNull(ServerMatch.find(list, "x", "Nope"));
    }

    @Test
    public void nullIdUsesName() {
        ServerInfo home = server("a", "Home");
        assertSame(home, ServerMatch.find(Arrays.asList(home), null, "Home"));
        assertNull(ServerMatch.find(Arrays.asList(home), null, null));
    }

    @Test
    public void emptyOrNullList() {
        assertNull(ServerMatch.find(new ArrayList<ServerInfo>(), "a", "Home"));
        assertNull(ServerMatch.find(null, "a", "Home"));
        assertEquals(-1, ServerMatch.indexOf(Collections.<ServerInfo>emptyList(), "a", "b"));
    }

    @Test
    public void replacePinnedReplacesMatchWithoutMutatingInput() {
        ServerInfo old = server("a", "Home");
        ServerInfo other = server("b", "Other");
        List<ServerInfo> list = Arrays.asList(old, other);
        ServerInfo pinned = server("a", "Home");
        ArrayList<ServerInfo> result = ServerUtil.replacePinnedInList(list, pinned);
        assertSame(pinned, result.get(0));
        assertSame(other, result.get(1));
        assertSame(old, list.get(0));
    }

    @Test
    public void replacePinnedReturnsNullWhenNotInList() {
        List<ServerInfo> list = Arrays.asList(server("a", "Home"));
        assertNull(ServerUtil.replacePinnedInList(list, server("x", "Nope")));
        // the id alone or the name alone is another server
        assertNull(ServerUtil.replacePinnedInList(list, server("a", "Nope")));
        assertNull(ServerUtil.replacePinnedInList(list, server("x", "Home")));
        assertNull(ServerUtil.replacePinnedInList(null, server("x", "Nope")));
    }
}
