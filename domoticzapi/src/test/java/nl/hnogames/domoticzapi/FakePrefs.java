package nl.hnogames.domoticzapi;

import android.content.SharedPreferences;

import com.google.gson.GsonBuilder;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

import nl.hnogames.domoticzapi.Containers.ServerInfo;

/** Minimal in-memory SharedPreferences; only strings are written. */
class FakePrefs implements SharedPreferences {
    final Map<String, Object> map = new HashMap<>();
    /** Runs once, right after the next read of the server list. */
    Runnable onListRead;
    /** Number of editor apply() and commit() calls. */
    int writes;
    /** A commit() writes nothing and says so. */
    boolean commitFails;
    /** As on Android: a commit() which fails to write has changed what is read all the same. */
    boolean failedCommitStaysInMemory;
    /** The process is gone: nothing is written any more. */
    boolean killed;

    static ServerInfo server(String name, String id, String user) {
        ServerInfo s = new ServerInfo();
        s.setServerName(name);
        s.setServerUniqueId(id);
        s.setRemoteServerUsername(user);
        s.setRemoteServerPassword("pw");
        s.setRemoteServerUrl("host");
        s.setRemoteServerPort("8080");
        s.setRemoteServerSecure(false);
        return s;
    }

    static FakePrefs with(ServerInfo... servers) {
        FakePrefs p = new FakePrefs();
        p.map.put("remote_servers", new GsonBuilder().excludeFieldsWithoutExposeAnnotation().create()
                .toJson(new ArrayList<>(Arrays.asList(servers))));
        return p;
    }

    @Override public String getString(String k, String d) {
        String value = map.containsKey(k) ? (String) map.get(k) : d;
        if (onListRead != null && "remote_servers".equals(k)) {
            Runnable run = onListRead;
            onListRead = null;
            run.run();
        }
        return value;
    }
    @Override public boolean getBoolean(String k, boolean d) {
        return map.containsKey(k) ? (Boolean) map.get(k) : d;
    }
    @Override public Editor edit() {
        return new Editor() {
            /** What waits for apply() or commit(); a null value removes. */
            private final Map<String, Object> changes = new LinkedHashMap<>();
            private boolean cleared;

            private void write() {
                if (killed) return;
                if (cleared) map.clear();
                for (Map.Entry<String, Object> change : changes.entrySet()) {
                    if (change.getValue() == null) map.remove(change.getKey());
                    else map.put(change.getKey(), change.getValue());
                }
                changes.clear();
                cleared = false;
            }

            @Override public Editor putString(String k, String v) { changes.put(k, v); return this; }
            @Override public void apply() { writes++; write(); }
            @Override public boolean commit() {
                writes++;
                if (commitFails || killed) {
                    if (failedCommitStaysInMemory) write();
                    failedCommitStaysInMemory = false;
                    return false;
                }
                write();
                return true;
            }
            @Override public Editor putStringSet(String k, Set<String> v) { throw new UnsupportedOperationException(); }
            @Override public Editor putInt(String k, int v) { throw new UnsupportedOperationException(); }
            @Override public Editor putLong(String k, long v) { throw new UnsupportedOperationException(); }
            @Override public Editor putFloat(String k, float v) { throw new UnsupportedOperationException(); }
            @Override public Editor putBoolean(String k, boolean v) { throw new UnsupportedOperationException(); }
            @Override public Editor remove(String k) { changes.put(k, null); return this; }
            @Override public Editor clear() { cleared = true; return this; }
        };
    }
    @Override public Map<String, ?> getAll() { return map; }
    @Override public Set<String> getStringSet(String k, Set<String> d) { return d; }
    @Override public int getInt(String k, int d) { return d; }
    @Override public long getLong(String k, long d) { return d; }
    @Override public float getFloat(String k, float d) { return d; }
    @Override public boolean contains(String k) { return map.containsKey(k); }
    @Override public void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l) { }
    @Override public void unregisterOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l) { }
}
