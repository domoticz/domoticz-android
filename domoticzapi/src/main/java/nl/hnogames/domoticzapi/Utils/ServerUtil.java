
package nl.hnogames.domoticzapi.Utils;

import android.content.Context;
import android.content.SharedPreferences;
import android.preference.PreferenceManager;
import android.util.Log;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Map;
import java.util.HashMap;
import java.util.Set;
import java.util.UUID;

import nl.hnogames.domoticzapi.Containers.ConfigInfo;
import nl.hnogames.domoticzapi.Containers.ServerInfo;
import nl.hnogames.domoticzapi.Containers.ServerUpdateInfo;

public class ServerUtil {

    /**
     * Outcome of an operation on the server list. Only OK changes anything.
     */
    public enum Result {OK, DUPLICATE_NAME, NOT_FOUND, LAST_SERVER, ACTIVE_SERVER, NOT_SAVED}

    private final String SERVER_PREFS = "remote_servers";
    private final String SERVER_PREFS_ACTIVE = "active_server";

    /**
     * Held by every instance around one load, change and write of the stored servers. Nothing
     * inside it waits for the network.
     */
    private static final Object LOCK = new Object();

    /** Work on the stored servers which no instance may save in between. */
    public interface Locked<T> {
        T run();
    }

    /**
     * Runs [work] under the lock of the stored servers. Taken after the routine lock and before the cookie lock and the
     * login vault.
     */
    public static <T> T locked(Locked<T> work) {
        synchronized (LOCK) {
            return work.run();
        }
    }

    private Context mContext;

    private ServerInfo mActiveServer;
    private ArrayList<ServerInfo> mServerList;

    private SharedPreferences prefs;
    private SharedPreferences.Editor editor;

    private Gson gson;

    /**
     * True when this instance is pinned to one server (see {@link #ServerUtil(Context, ServerInfo)}).
     */
    private boolean pinned = false;

    /** The login of the pinned server as it was pinned or last saved, see {@link #savePinned}. */
    private List<String> pinnedLogin;

    /** False for a reader which only looks at names and addresses: sealed logins are then left closed. */
    private boolean openLogins = true;

    /**
     * True when the last load of the persisted server list could not read all of it. A pinned save
     * must not write then.
     */
    private boolean serverListLoadFailed = false;

    /**
     * True when nothing of the persisted server list could be read. The list in memory is then only
     * a stand-in and nothing is ever written, see {@link #replaceDamagedList()}.
     */
    private boolean serverListDamaged = false;

    /**
     * Stored entries that could not be read, as raw JSON. Every save writes them back.
     */
    private final List<String> unreadableEntries = new ArrayList<>();

    /**
     * The stored list and the active server as this instance last read or wrote them, to notice
     * that another instance saved in between or that nothing was changed here.
     */
    private String seenList = "";
    private String seenActive = "";
    /** The stored text of the active server at that moment. */
    private String seenStoredActive = "";

    /**
     * Constructor ServerUtils
     *
     * @param mContext Application Context
     */
    public ServerUtil(Context mContext) {
        this.mContext = mContext;
        if (mContext != null) {
            GsonBuilder gsonBuilder = new GsonBuilder().excludeFieldsWithoutExposeAnnotation();
            gson = gsonBuilder.create();

            prefs = PreferenceManager.getDefaultSharedPreferences(mContext);
            loadOrRecover();
        }
    }

    /**
     * Same as {@link #ServerUtil(Context)} reading from the given preferences directly (no
     * Context); for JVM tests.
     */
    public ServerUtil(SharedPreferences prefs) {
        this.gson = new GsonBuilder().excludeFieldsWithoutExposeAnnotation().create();
        this.prefs = prefs;
        if (prefs != null)
            loadOrRecover();
    }

    private void loadOrRecover() {
        synchronized (LOCK) {
            loadDomoticzServers();
            // an empty list here means nothing is stored; a damaged one has a stand-in entry
            if (mServerList.isEmpty()) {
                //try to recover from previous settings framework:
                Log.i(this.getClass().getSimpleName(), "Recovering old settings to new Object model");
                loadPreviousSettingsToServerInfo();
            }
        }
    }

    /**
     * Pinned constructor: the given server is the "active" server of this instance, in memory only.
     * Pinned mode never writes active_server, never runs the legacy settings recovery and
     * setActiveServer does not persist. saveDomoticzServers only replaces the pinned server's own
     * entry (matched by unique id, then name) in the freshly re-read persisted server list, so
     * credential updates survive but the app's active server is untouched. If the pinned server is
     * not in the persisted list nothing is written.
     *
     * @param mContext Application Context
     * @param pinned   the server to pin to
     */
    public ServerUtil(Context mContext, ServerInfo pinned) {
        this.mContext = mContext;
        this.pinned = true;
        if (mContext != null) {
            GsonBuilder gsonBuilder = new GsonBuilder().excludeFieldsWithoutExposeAnnotation();
            gson = gsonBuilder.create();
            prefs = PreferenceManager.getDefaultSharedPreferences(mContext);
            synchronized (LOCK) {
                loadDomoticzServers();
            }
        }
        this.mActiveServer = pinned;
        this.pinnedLogin = loginOf(pinned);
    }

    /**
     * Pinned constructor reading from the given preferences directly (no Context); for JVM tests.
     * Null preferences are tolerated: nothing is loaded and nothing is ever written.
     */
    public ServerUtil(SharedPreferences prefs, ServerInfo pinned) {
        this.pinned = true;
        this.gson = new GsonBuilder().excludeFieldsWithoutExposeAnnotation().create();
        this.prefs = prefs;
        if (prefs != null) {
            synchronized (LOCK) {
                loadDomoticzServers();
            }
        }
        this.mActiveServer = pinned;
        this.pinnedLogin = loginOf(pinned);
    }

    public boolean isPinned() {
        return pinned;
    }

    /**
     * Returns a copy of the list with the entry matching the pinned server replaced by it,
     * or null if the list has no entry with both its id and its name. Pure; used for pinned-mode
     * saves.
     */
    public static ArrayList<ServerInfo> replacePinnedInList(List<ServerInfo> list, ServerInfo pinned) {
        if (list == null || pinned == null)
            return null;
        int i = indexOf(list, pinned.getServerUniqueId(), pinned.getServerName());
        if (i < 0)
            return null;
        ArrayList<ServerInfo> result = new ArrayList<>(list);
        result.set(i, pinned);
        return result;
    }

    /**
     * Load settings from sharedprefs. Every stored entry is read on its own, so one bad entry never
     * costs the others.
     */
    private void loadDomoticzServers() {
        String serverSettings = prefs.getString(SERVER_PREFS, "");
        seenList = serverSettings;
        seenStoredActive = prefs.getString(SERVER_PREFS_ACTIVE, "");
        List<String> storedNames = readList(serverSettings, new ArrayList<ServerInfo>());
        serverListLoadFailed = serverListDamaged || !unreadableEntries.isEmpty();
        if (serverListLoadFailed)
            Log.w("ServerUtil", "Stored server list is not fully readable");

        if (!mServerList.isEmpty()) {
            mActiveServer = mServerList.get(0);         //set default
            ServerInfo active = readStoredActiveServer();
            if (active != null) {
                takeListName(active, storedNames);
                mActiveServer = active;
            }
        } else if (serverListDamaged) {
            ServerInfo standIn = readStoredActiveServer();
            if (standIn == null)
                standIn = readPreviousSettings();
            mActiveServer = standIn;
            mServerList.add(standIn);
        }
        if (!serverListDamaged)
            splitSharedIds(mServerList, mActiveServer, unreadableEntries);
        takeListLoginId();
        seenActive = activeAsJson();
    }

    /** The copy of the server in use carries the login id of its entry. */
    private void takeListLoginId() {
        int i = activeIndex();
        // a sealed text stays with the id it is bound to
        if (i >= 0 && !mActiveServer.hasUnreadableLogin() && mServerList.get(i).getLoginId() != null)
            mActiveServer.setLoginId(mServerList.get(i).getLoginId());
    }

    /**
     * Gives every server whose id another stored entry has too an id of its own, which is the same on every load, and
     * notes what entries stored before mean it by ({@link ServerMatch}). The next save stores it.
     */
    private static void splitSharedIds(List<ServerInfo> servers, ServerInfo active, List<String> unreadable) {
        List<String> ids = new ArrayList<>();
        for (ServerInfo server : servers)
            ids.add(server.getServerUniqueId());
        for (String raw : unreadable) {
            try {
                ids.add(new JSONObject(raw).optString("SERVER_UNIQUE_ID", ""));
            } catch (JSONException ignored) {
                // no object: it has no id
            }
        }
        for (ServerInfo server : servers) {
            String id = server.getServerUniqueId();
            if (Collections.frequency(ids, id) > 1) {
                server.setSharedIdentity(id, server.getServerName());
                server.setServerUniqueId(UsefulBits.getMd5String(id + "\n" + server.getServerName()));
            }
        }
        if (active == null)
            return;
        // the active server is stored on its own, also with the id of before
        for (ServerInfo server : servers) {
            if (active != server && active.getServerUniqueId().equals(server.getSharedServerId())
                    && active.getServerName().equals(server.getServerName())) {
                active.setServerUniqueId(server.getServerUniqueId());
                active.setSharedIdentity(server.getSharedServerId(), server.getPinName());
                return;
            }
        }
    }

    /**
     * Reads a stored list into the list in memory, without names or ids used twice. {@code readable}
     * gets every entry that could be read, also the ones that are dropped as duplicates.
     *
     * @return the names as stored, in the order of the list
     */
    private List<String> readList(String serverSettings, List<ServerInfo> readable) {
        serverListDamaged = false;
        unreadableEntries.clear();
        mServerList = new ArrayList<>();
        List<String> storedNames = new ArrayList<>();
        if (UsefulBits.isEmpty(serverSettings))
            return storedNames;
        try {
            JSONArray jsonSettingsArray = new JSONArray(serverSettings);
            for (int i = 0; i < jsonSettingsArray.length(); i++) {
                Object entry = jsonSettingsArray.opt(i);
                ServerInfo server = entry instanceof JSONObject ? parseServer((JSONObject) entry) : null;
                if (server != null)
                    readable.add(server);
                else
                    unreadableEntries.add(toRawJson(entry));
            }
        } catch (JSONException e) {
            // never log the exception: its message can quote the stored text and passwords
            serverListDamaged = true;
        }
        storedNames = addWithUniqueNames(readable);
        if (mServerList.isEmpty() && !unreadableEntries.isEmpty())
            serverListDamaged = true;
        return storedNames;
    }

    /** The copy of an entry which got a suffixed name takes that name too. */
    private void takeListName(ServerInfo active, List<String> storedNames) {
        for (int i = 0; i < storedNames.size(); i++) {
            if (storedNames.get(i).equals(active.getServerName())
                    && mServerList.get(i).getServerUniqueId().equals(active.getServerUniqueId())) {
                active.setServerName(mServerList.get(i).getServerName());
                return;
            }
        }
    }

    /**
     * A stored server list and active server as a ServerUtil reads them, from these two texts alone.
     * It holds addresses and passwords: never log it.
     */
    public static final class StoredServers {
        private final List<ServerInfo> servers;
        private final ServerInfo active;
        /** Id and name of every stored entry as stored, duplicates and unreadable ones included. */
        private final List<String[]> readable;
        private final List<String[]> rejected;

        private StoredServers(List<ServerInfo> servers, ServerInfo active, List<String[]> readable,
                              List<String[]> rejected) {
            this.servers = servers;
            this.active = active;
            this.readable = readable;
            this.rejected = rejected;
        }

        /** The servers a send chooses from. */
        public List<ServerInfo> getServers() {
            return servers;
        }

        public ServerInfo getActive() {
            return active;
        }

        /**
         * True when more than one stored entry has this id or name, or an unreadable one has: which
         * of them is used then depends on details of the stored text.
         */
        public boolean isAmbiguous(String serverId, String serverName) {
            for (String[] entry : rejected)
                if (matches(entry, serverId, serverName))
                    return true;
            int found = 0;
            for (String[] entry : readable)
                if (matches(entry, serverId, serverName))
                    found++;
            return found > 1;
        }

        private static boolean matches(String[] entry, String serverId, String serverName) {
            return !UsefulBits.isEmpty(serverId) && serverId.equals(entry[0])
                    || !UsefulBits.isEmpty(serverName) && serverName.equals(entry[1]);
        }
    }

    /**
     * Reads the stored texts as the constructor does, without preferences: nothing is written and
     * nothing recovered. Null when the list holds no server that can be read.
     */
    public static StoredServers readStored(String list, String active) {
        return readStored(list, active, false);
    }

    private static StoredServers readStored(String list, String active, boolean openLogins) {
        ServerUtil reader = new ServerUtil((SharedPreferences) null);
        reader.openLogins = openLogins;
        List<ServerInfo> entries = new ArrayList<>();
        // the names are taken before the list gives a second entry of one name a suffix
        List<String[]> readable = new ArrayList<>();
        List<String[]> rejected = new ArrayList<>();
        try {
            JSONArray stored = new JSONArray(list == null ? "" : list);
            for (int i = 0; i < stored.length(); i++) {
                JSONObject entry = stored.optJSONObject(i);
                if (entry == null)
                    continue;
                ServerInfo server = reader.parseServer(entry);
                if (server != null)
                    readable.add(new String[]{server.getServerUniqueId(), server.getServerName()});
                else
                    rejected.add(new String[]{text(entry, "SERVER_UNIQUE_ID"), text(entry, "SERVER_NAME")});
            }
        } catch (JSONException e) {
            return null;
        }
        List<String> storedNames = reader.readList(list, entries);
        if (reader.mServerList.isEmpty())
            return null;
        ServerInfo now = null;
        if (!UsefulBits.isEmpty(active)) {
            try {
                now = reader.parseServer(new JSONObject(active));
            } catch (JSONException e) {
                // unreadable: the first one, as on a load
            }
        }
        if (now == null)
            now = reader.mServerList.get(0);
        else
            reader.takeListName(now, storedNames);
        splitSharedIds(reader.mServerList, now, reader.unreadableEntries);
        return new StoredServers(reader.mServerList, now, readable, rejected);
    }

    private static String text(JSONObject json, String key) {
        return json.isNull(key) ? null : String.valueOf(json.opt(key));
    }

    /** The server in use in a comparable form. */
    private String activeAsJson() {
        if (mActiveServer != null)
            mActiveServer.getServerUniqueId(); // made on first use, which is not a change
        return comparable(mActiveServer);
    }

    /** Without the login id: the same login sealed and in clear text is no change. */
    private String comparable(ServerInfo server) {
        if (server == null)
            return gson.toJson(server);
        ServerInfo copy = copyOf(server);
        copy.setLoginId(null);
        return gson.toJson(copy);
    }

    private ServerInfo readStoredActiveServer() {
        String stored = prefs.getString(SERVER_PREFS_ACTIVE, "");
        if (UsefulBits.isEmpty(stored))
            return null;
        try {
            return parseServer(new JSONObject(stored));
        } catch (JSONException e) {
            return null;
        }
    }

    /**
     * True while the stored active server is still the one this instance last read or wrote.
     */
    private boolean isStoredActiveUnchanged() {
        String stored = prefs.getString(SERVER_PREFS_ACTIVE, "");
        return stored.equals(seenStoredActive) || canonical(stored).equals(canonical(seenStoredActive));
    }

    /** One stored server in a comparable form. */
    private static String canonical(String stored) {
        if (UsefulBits.isEmpty(stored))
            return "";
        try {
            // without a Context, so reading writes no cache files
            ServerUtil reader = new ServerUtil((SharedPreferences) null);
            ServerInfo server = reader.parseServer(new JSONObject(stored));
            if (server == null)
                return stored;
            server.getServerUniqueId();
            return reader.comparable(server);
        } catch (JSONException e) {
            return stored;
        }
    }

    /**
     * False for a stored server list that would load as damaged: not a JSON array, or only entries
     * that cannot be read.
     */
    public static boolean isReadableServerList(String stored) {
        if (UsefulBits.isEmpty(stored))
            return true;
        try {
            JSONArray list = new JSONArray(stored);
            ServerUtil reader = new ServerUtil((SharedPreferences) null);
            reader.openLogins = false;
            for (int i = 0; i < list.length(); i++) {
                Object entry = list.opt(i);
                if (entry instanceof JSONObject && reader.parseServer((JSONObject) entry) != null)
                    return true;
            }
            return list.length() == 0;
        } catch (JSONException e) {
            return false;
        }
    }

    /** Whether a stored entry is one a load can read. Opens nothing. */
    static boolean isReadableEntry(JSONObject entry) {
        ServerUtil reader = new ServerUtil((SharedPreferences) null);
        reader.openLogins = false;
        return reader.parseServer(entry) != null;
    }

    /**
     * Reads one stored server, or null when it is unreadable. A name is required; any other missing
     * or null value gets the default of {@link ServerInfo}.
     */
    private ServerInfo parseServer(JSONObject json) {
        try {
            if (json.isNull("SERVER_NAME"))
                return null;
            ServerInfo server = new ServerInfo();
            server.setServerName(json.getString("SERVER_NAME"));
            if (!json.isNull("SERVER_UNIQUE_ID"))
                server.setServerUniqueId(json.getString("SERVER_UNIQUE_ID"));
            if (!json.isNull("SHARED_SERVER_ID"))
                server.setSharedIdentity(json.getString("SHARED_SERVER_ID"), string(json, "PIN_NAME"));
            server.setRemoteServerUsername(string(json, "REMOTE_SERVER_USERNAME"));
            server.setRemoteServerPassword(string(json, "REMOTE_SERVER_PASSWORD"));
            server.setRemoteServerUrl(string(json, "REMOTE_SERVER_URL"));
            server.setRemoteServerDirectory(string(json, "REMOTE_SERVER_DIRECTORY"));
            server.setRemoteServerPort(string(json, "REMOTE_SERVER_PORT"));
            server.setRemoteServerSecure(bool(json, "REMOTE_SERVER_SECURE", server.getRemoteServerSecure()));
            server.setRemoteServerAuthentication(bool(json, "REMOTE_SERVER_AUTHENTICATION_METHOD", false));
            server.setIsLocalServerAddressDifferent(bool(json, "IS_LOCAL_SERVER_ADDRESS_DIFFERENT", false));
            server.setUseOnlyLocal(bool(json, "USE_ONLY_LOCAL", false));
            server.setLocalServerUsername(string(json, "LOCAL_SERVER_USERNAME"));
            server.setLocalServerPassword(string(json, "LOCAL_SERVER_PASSWORD"));
            server.setLocalServerUrl(string(json, "LOCAL_SERVER_URL"));
            server.setLocalServerPort(string(json, "LOCAL_SERVER_PORT"));
            server.setLocalServerDirectory(string(json, "LOCAL_SERVER_DIRECTORY"));
            server.setLocalServerSecure(bool(json, "LOCAL_SERVER_SECURE", false));
            server.setLocalServerAuthentication(bool(json, "LOCAL_SERVER_AUTHENTICATION_METHOD", false));
            if (!json.isNull("LOGIN_ID"))
                server.setLoginId(json.getString("LOGIN_ID"));
            server.setSealedLogin(string(json, "LOGIN_SEALED"));
            if (openLogins)
                server.openLogin();
            if (!json.isNull("LOCAL_SERVER_SSID")) {
                JSONArray jsonSSIDList = json.getJSONArray("LOCAL_SERVER_SSID");
                List<String> ssidList = new ArrayList<>();
                for (int j = 0; j < jsonSSIDList.length(); j++)
                    ssidList.add(jsonSSIDList.getString(j));
                server.setLocalServerSsid(ssidList);
            }
            server.setEnabled(bool(json, "ENABLED", true));
            readCachedInfo(json, server);
            return server;
        } catch (JSONException e) {
            return null;
        }
    }

    /**
     * Config and update info are only a cache (kept in their own files); a broken one is ignored.
     */
    private void readCachedInfo(JSONObject json, ServerInfo server) {
        if (mContext == null)
            return;
        String JSON_VALUE_PAIRS = "nameValuePairs";
        String JSON_OBJECT = "jsonObject";
        try {
            if (json.has("serverUpdateInfo")) {
                JSONObject jsonUpdate = json.getJSONObject("serverUpdateInfo")
                        .getJSONObject(JSON_OBJECT).getJSONObject(JSON_VALUE_PAIRS);
                server.setServerUpdateInfo(mContext, new ServerUpdateInfo(jsonUpdate));
            }
            if (json.has("configInfo")) {
                JSONObject configInfoJson = json.getJSONObject("configInfo");
                long dateOfConfig = configInfoJson.getLong("dateOfConfig");
                JSONObject jsonConfig = configInfoJson.getJSONObject(JSON_OBJECT).getJSONObject(JSON_VALUE_PAIRS);
                ConfigInfo loadedConfigInfo = new ConfigInfo(jsonConfig);
                loadedConfigInfo.setDateOfConfig(dateOfConfig);
                server.setConfigInfo(mContext, loadedConfigInfo);
            }
        } catch (Exception e) {
            Log.w("ServerUtil", "Ignoring unreadable cached server info");
        }
    }

    private static String string(JSONObject json, String key) throws JSONException {
        return json.isNull(key) ? "" : json.getString(key);
    }

    private static boolean bool(JSONObject json, String key, boolean fallback) throws JSONException {
        return json.isNull(key) ? fallback : json.getBoolean(key);
    }

    private static String toRawJson(Object entry) {
        if (entry == null)
            return "null";
        return entry instanceof String ? JSONObject.quote((String) entry) : entry.toString();
    }

    /**
     * The same name with the same id is one server stored twice. With another id it is another
     * server, which keeps its place under a suffixed name.
     */
    private List<String> addWithUniqueNames(List<ServerInfo> readable) {
        Set<String> taken = new HashSet<>();
        for (ServerInfo s : readable)
            taken.add(s.getServerName());
        List<String> storedNames = new ArrayList<>();
        for (ServerInfo server : readable) {
            String name = server.getServerName();
            boolean sameName = false;
            boolean duplicate = false;
            for (int i = 0; i < mServerList.size(); i++) {
                if (storedNames.get(i).equals(name)) {
                    sameName = true;
                    duplicate |= mServerList.get(i).getServerUniqueId().equals(server.getServerUniqueId());
                }
            }
            if (duplicate)
                continue;
            if (sameName) {
                int n = 2;
                while (taken.contains(name + " (" + n + ")"))
                    n++;
                server.setServerName(name + " (" + n + ")");
                taken.add(server.getServerName());
            }
            storedNames.add(name);
            mServerList.add(server);
        }
        return storedNames; // as stored, in the order of the list
    }

    /**
     * True when nothing of the stored server list could be read. It is then never written over.
     */
    public boolean isServerListDamaged() {
        return serverListDamaged;
    }

    /**
     * True when some stored entries could not be read. They are not in the list and are kept as stored.
     */
    public boolean hasUnreadableServers() {
        return !unreadableEntries.isEmpty();
    }

    /**
     * Replaces a damaged stored list with the servers in memory. Only for an explicit user choice.
     * The stored text is first copied to the no-backup folder, without its passwords; the copy holds
     * names and addresses and must never be exported, logged or backed up.
     *
     * @return false when the list is not damaged or the copy could not be written
     */
    public boolean replaceDamagedList() {
        return mContext != null && replaceDamagedList(mContext.getNoBackupFilesDir());
    }

    /**
     * {@link #replaceDamagedList()} with the folder for the copy; for JVM tests.
     */
    public boolean replaceDamagedList(File backupDir) {
        if (pinned || !serverListDamaged || backupDir == null)
            return false;
        String stored = prefs.getString(SERVER_PREFS, "");
        if (!copyDamagedList(stored, backupDir))
            return false;
        synchronized (LOCK) {
            // only what was copied may be replaced
            if (!stored.equals(prefs.getString(SERVER_PREFS, "")))
                return false;
            serverListDamaged = false;
            serverListLoadFailed = false;
            unreadableEntries.clear();
            write();
        }
        return true;
    }

    /**
     * Writes a damaged list, without its passwords, to a new file in the no-backup folder.
     *
     * @return false when it could not be written: the list must then stay as it is
     */
    public static boolean copyDamagedList(String stored, File backupDir) {
        if (stored == null || backupDir == null)
            return false;
        File copy = new File(backupDir, "damaged_servers_" + System.currentTimeMillis() + ".json");
        try (FileOutputStream out = new FileOutputStream(copy)) {
            out.write(LoginMigration.withoutPasswords(stored).getBytes(StandardCharsets.UTF_8));
            out.getFD().sync();
            return true;
        } catch (IOException | RuntimeException | LinkageError e) {
            return false;
        }
    }

    /**
     * Saves all Domoticz servers to shared preferences. When another instance switched or changed
     * the active server since this one read it, nothing is written.
     *
     * @param saveActiveServer true if active server should be updated
     */
    public void saveDomoticzServers(boolean saveActiveServer) {
        synchronized (LOCK) {
            save(saveActiveServer, false);
        }
    }

    /**
     * @param switching true when the user chose the active server, which then counts
     */
    private void save(boolean saveActiveServer, boolean switching) {
        if (pinned) {
            savePinned(saveActiveServer);
            return;
        }
        if (serverListDamaged)
            return;

        ServerInfo ours = mActiveServer;
        boolean sameActive = isStoredActiveUnchanged();
        if (!sameActive || !prefs.getString(SERVER_PREFS, "").equals(seenList)) {
            // another instance saved since we read: only apply our own change to theirs
            boolean changed = !activeAsJson().equals(seenActive);
            loadDomoticzServers();
            if (serverListDamaged || (!switching && (!sameActive || (saveActiveServer && !changed))))
                return;
            int i = ours == null ? -1 : indexOf(ours.getServerUniqueId(), ours.getServerName());
            if (i < 0)
                return; // deleted in between, it stays gone
            mActiveServer = saveActiveServer ? ours : mServerList.get(i);
        }
        if (saveActiveServer && mActiveServer != null) {
            // never adds: a server which is not in the list was deleted
            int i = indexOf(mActiveServer.getServerUniqueId(), mActiveServer.getServerName());
            if (i >= 0)
                mServerList.set(i, mActiveServer);
        }
        write();
    }

    private void write() {
        if (editor == null)
            editor = prefs.edit();
        String list = serializedList();
        seenActive = activeAsJson();
        takeSealedLoginId();
        String active = gson.toJson(storedForm(mActiveServer));
        editor.putString(SERVER_PREFS_ACTIVE, active)
                .putString(SERVER_PREFS, list)
                .apply();
        seenList = list;
        seenStoredActive = active;
    }

    /** The copy of the server in use shares the sealed login of its entry, where both hold the same one. */
    private void takeSealedLoginId() {
        int i = activeIndex();
        if (i < 0 || mActiveServer.hasUnreadableLogin())
            return;
        ServerInfo entry = mServerList.get(i);
        if (entry.getLoginId() != null
                && Objects.equals(entry.getRemoteServerPassword(), mActiveServer.getRemoteServerPassword())
                && Objects.equals(entry.getLocalServerPassword(), mActiveServer.getLocalServerPassword()))
            mActiveServer.setLoginId(entry.getLoginId());
    }

    /**
     * A server as it is stored: with its passwords sealed where the phone can do that, else as it is, to be tried again
     * at the next save. The server in memory only gets the id of its login.
     */
    private static ServerInfo storedForm(ServerInfo server) {
        // the passwords of an unreadable login are empty: its text is stored as it is
        if (server == null || server.hasUnreadableLogin())
            return server;
        String remote = server.getRemoteServerPassword();
        String local = server.getLocalServerPassword();
        if (UsefulBits.isEmpty(remote) && UsefulBits.isEmpty(local))
            return server;
        String id = server.getLoginId() != null ? server.getLoginId() : UUID.randomUUID().toString();
        String sealed = LoginVaults.get().seal("login:" + id, new LoginVault.Logins(remote, local, null));
        if (sealed == null)
            return server;
        server.setLoginId(id);
        ServerInfo stored = copyOf(server);
        stored.storeSealed(sealed);
        return stored;
    }

    private String serializedList() {
        // a login id belongs to one entry; after an import two can have the same
        Set<String> taken = new HashSet<>();
        for (ServerInfo server : mServerList)
            if (server.hasUnreadableLogin())
                taken.add(server.getLoginId());
        List<ServerInfo> stored = new ArrayList<>(mServerList.size());
        for (ServerInfo server : mServerList) {
            if (!server.hasUnreadableLogin() && server.getLoginId() != null && !taken.add(server.getLoginId()))
                server.setLoginId(null);
            stored.add(storedForm(server));
        }
        String json = gson.toJson(stored);
        if (unreadableEntries.isEmpty())
            return json;
        StringBuilder result = new StringBuilder(json.substring(0, json.length() - 1));
        for (String entry : unreadableEntries) {
            if (result.length() > 1)
                result.append(',');
            result.append(entry);
        }
        return result.append(']').toString();
    }

    private void savePinned(boolean saveActiveServer) {
        if (!saveActiveServer || prefs == null || mActiveServer == null)
            return;
        // re-read so changes by the app are not overwritten; the reload reassigns mActiveServer
        // to the app's active server, so keep the pin and restore it afterwards
        ServerInfo pin = mActiveServer;
        boolean typedHere = !pin.hasUnreadableLogin() && !loginOf(pin).equals(pinnedLogin);
        loadDomoticzServers();
        mActiveServer = pin;
        if (serverListLoadFailed)
            return; // part of the list is unreadable; leave it to the app's own saves
        ArrayList<ServerInfo> updated = replacePinnedInList(mServerList, pin);
        if (updated == null)
            return;
        if (!typedHere) {
            ServerInfo stored = mServerList.get(indexOf(pin.getServerUniqueId(), pin.getServerName()));
            // a login typed elsewhere since this one was pinned is not written over with the old one
            if (!loginOf(stored).equals(pinnedLogin))
                return;
            if (!pin.hasUnreadableLogin() && stored.getLoginId() != null)
                pin.setLoginId(stored.getLoginId());
        }
        mServerList = updated;
        if (editor == null)
            editor = prefs.edit();
        editor.putString(SERVER_PREFS, serializedList()).apply();
        pinnedLogin = loginOf(pin);
    }

    private static List<String> loginOf(ServerInfo s) {
        return s == null ? null : Arrays.asList(s.getRemoteServerUsername(), s.getRemoteServerPassword(),
                s.getLocalServerUsername(), s.getLocalServerPassword(), s.getSealedLogin());
    }

    /**
     * Replaces the server with the given name where it is, or adds it at the end.
     */
    public void putServerInList(String serverNameToUpdate, ServerInfo server) {
        if (server == null)
            return;
        if (mServerList == null)
            mServerList = new ArrayList<>();
        for (int i = 0; i < mServerList.size(); i++) {
            if (mServerList.get(i).getServerName().equals(serverNameToUpdate)) {
                mServerList.set(i, server);
                return;
            }
        }
        mServerList.add(server);
    }

    /**
     * Adds a new server. A name already in use is refused. A server at the same address as another
     * one gets an id of its own.
     */
    public Result addServer(ServerInfo server) {
        synchronized (LOCK) {
            if (!startOperation())
                return Result.NOT_SAVED;
            if (isNameTaken(server.getServerName(), -1))
                return Result.DUPLICATE_NAME;
            // an id made from the address would be that of a deleted server at this address, and pick up its routines
            boolean taken = server.getServerUniqueId().equals(server.createUniqueServerId());
            for (ServerInfo s : mServerList)
                taken |= s.getServerUniqueId().equals(server.getServerUniqueId());
            if (taken)
                server.setServerUniqueId(UUID.randomUUID().toString());
            server.setSharedIdentity(null, null);
            ServerInfo added = copyOf(server);
            // a copy gets a login id of its own, except where the sealed text is bound to the one it has
            if (!added.hasUnreadableLogin())
                added.setLoginId(null);
            mServerList.add(added);
            if (!isPlaceholder(server))
                dropPlaceholders(added);
            write();
            forgetSession(server.getServerName());
            return Result.OK;
        }
    }

    /**
     * Removes the blank entries of a new or skipped setup, which show as empty cards; {@code added} takes over when
     * one of them was in use.
     */
    private void dropPlaceholders(ServerInfo added) {
        for (int i = mServerList.size() - 1; i >= 0; i--)
            if (isPlaceholder(mServerList.get(i)))
                mServerList.remove(i);
        if (mActiveServer == null || isPlaceholder(mActiveServer))
            mActiveServer = copyOf(added);
    }

    /** True when nothing was ever typed for this server: no name, address, login or network. */
    private static boolean isPlaceholder(ServerInfo s) {
        for (String typed : new String[]{s.getServerName(), s.getRemoteServerUrl(), s.getRemoteServerDirectory(),
                s.getRemoteServerUsername(), s.getRemoteServerPassword(), s.getLocalServerUrl(),
                s.getLocalServerDirectory(), s.getLocalServerUsername(), s.getLocalServerPassword(),
                s.getSealedLogin()})
            if (!UsefulBits.isEmpty(typed))
                return false;
        return s.getLocalServerSsid() == null || s.getLocalServerSsid().isEmpty();
    }

    /**
     * Stores an edited server over the original one. It keeps its place, id and enabled state.
     *
     * @param originalId   id of the server when editing started
     * @param originalName name of the server when editing started
     * @param edited       a changed copy of that server, see {@link #copyOf(ServerInfo)}
     */
    public Result updateServer(String originalId, String originalName, ServerInfo edited) {
        synchronized (LOCK) {
            if (!startOperation())
                return Result.NOT_SAVED;
            int i = indexOf(originalId, originalName);
            ServerInfo current;
            boolean active;
            if (i >= 0) {
                current = mServerList.get(i);
                active = i == activeIndex();
            } else {
                // the server in use can be missing from the list; editing it puts it back
                current = mActiveServer;
                if (current == null || !current.getServerName().equals(originalName)
                        || !current.getServerUniqueId().equals(originalId))
                    return Result.NOT_FOUND;
                active = true;
            }
            // an unchanged name stays valid, also when another one looks much like it; a server which
            // goes back into the list needs a free one
            if ((i < 0 || !current.getServerName().equals(edited.getServerName()))
                    && isNameTaken(edited.getServerName(), i))
                return Result.DUPLICATE_NAME;

            edited.setServerUniqueId(current.getServerUniqueId());
            edited.setSharedIdentity(current.getSharedServerId(), current.getPinName());
            edited.setEnabled(current.isEnabled());
            // a sealed text stays with its own id, and a password typed over one gets a new id
            if (!edited.hasUnreadableLogin() && !current.hasUnreadableLogin())
                edited.setLoginId(current.getLoginId());
            // a stored cookie is for that name, address and login alone
            if (!sessionTarget(current).equals(sessionTarget(edited))) {
                forgetSession(current.getServerName());
                forgetSession(edited.getServerName());
            }
            if (i >= 0)
                mServerList.set(i, copyOf(edited));
            else
                mServerList.add(copyOf(edited));
            if (active) {
                mActiveServer = copyOf(edited);
            }
            write();
            return Result.OK;
        }
    }

    /**
     * Removes a server. The last one stays. When the active one goes, the next enabled server takes
     * over, or else the next one, which is then enabled.
     */
    public Result deleteServer(String serverId, String serverName) {
        synchronized (LOCK) {
            if (!startOperation())
                return Result.NOT_SAVED;
            int i = indexOf(serverId, serverName);
            if (i < 0)
                return Result.NOT_FOUND;
            if (mServerList.size() <= 1)
                return Result.LAST_SERVER;
            boolean active = i == activeIndex();
            forgetSession(mServerList.remove(i).getServerName());
            if (active) {
                int size = mServerList.size();
                ServerInfo next = mServerList.get(successorIndex(mServerList, i));
                next.setEnabled(true);
                mActiveServer = next;
                // the unscoped session was the deleted server's: it is not sent to the next one
                SessionUtil.removeSession(prefs, null);
            }
            write();
            return Result.OK;
        }
    }

    /**
     * The session keys which must go when the stored server list and active server are replaced: those of every server
     * whose name, address or login is not the same before and after, and the unscoped session when that holds for the
     * active server. When one of the two cannot be read, nothing tells whose a session is, and all of them go.
     *
     * @param stored the keys in the preferences, to find the sessions when a list cannot be read
     */
    public static Set<String> staleSessionKeys(Set<String> stored, String oldList, String oldActive, String newList,
                                               String newActive) {
        Set<String> stale = new HashSet<>();
        if (Objects.equals(oldList, newList) && Objects.equals(oldActive, newActive))
            return stale;
        StoredServers before = readStored(oldList, oldActive, true);
        StoredServers after = readStored(newList, newActive, true);
        if (before == null || after == null) {
            for (String key : SessionUtil.withPendingKeys(stored))
                if (SessionUtil.isSessionKey(key))
                    stale.add(key);
            return stale;
        }
        Map<String, List<Object>> old = targets(before);
        Map<String, List<Object>> now = targets(after);
        Set<String> names = new HashSet<>(old.keySet());
        names.addAll(now.keySet());
        for (String name : names)
            if (!Objects.equals(old.get(name), now.get(name)))
                stale.addAll(SessionUtil.sessionKeys(SessionUtil.serverScope(name)));
        if (!sessionTarget(before.getActive()).equals(sessionTarget(after.getActive())))
            stale.addAll(SessionUtil.sessionKeys(null));
        return stale;
    }

    /** What the session of each stored server is for, by name. */
    private static Map<String, List<Object>> targets(StoredServers stored) {
        Map<String, List<Object>> targets = new HashMap<>();
        for (ServerInfo server : stored.getServers())
            targets.put(server.getServerName(), sessionTarget(server));
        // the server in use can be missing from the list and still have a session of its own
        ServerInfo active = stored.getActive();
        if (!targets.containsKey(active.getServerName()))
            targets.put(active.getServerName(), sessionTarget(active));
        return targets;
    }

    private void forgetSession(String serverName) {
        SessionUtil.removeSession(prefs, SessionUtil.serverScope(serverName));
    }

    private static List<Object> sessionTarget(ServerInfo s) {
        return Arrays.asList(s.getServerName(), s.getRemoteServerUrl(), s.getRemoteServerPort(),
                s.getRemoteServerDirectory(), s.getRemoteServerSecure(), s.getRemoteServerUsername(),
                s.getRemoteServerPassword(), s.getIsLocalServerAddressDifferent(), s.getUseOnlyLocal(),
                s.getLocalServerUrl(), s.getLocalServerPort(), s.getLocalServerDirectory(),
                s.getLocalServerSecure(), s.getLocalServerUsername(), s.getLocalServerPassword(),
                s.getSealedLogin());
    }

    /**
     * The place in {@code remaining} of the server that takes over when the active one, which was at
     * {@code removed}, is deleted.
     */
    public static int successorIndex(List<ServerInfo> remaining, int removed) {
        int size = remaining.size();
        for (int n = 0; n < size; n++) {
            int i = (removed + n) % size;
            if (remaining.get(i).isEnabled())
                return i;
        }
        return removed % size;
    }

    /**
     * Enables or disables a server. The active one can't be disabled.
     */
    public Result setServerEnabled(String serverId, String serverName, boolean enabled) {
        synchronized (LOCK) {
            if (!startOperation())
                return Result.NOT_SAVED;
            int i = indexOf(serverId, serverName);
            if (i < 0)
                return Result.NOT_FOUND;
            boolean active = i == activeIndex();
            if (active && !enabled)
                return Result.ACTIVE_SERVER;
            mServerList.get(i).setEnabled(enabled);
            if (active)
                mActiveServer.setEnabled(enabled);
            write();
            return Result.OK;
        }
    }

    /**
     * A copy to edit, so the stored server only changes when the edit is saved.
     */
    public static ServerInfo copyOf(ServerInfo server) {
        Gson gson = new GsonBuilder().excludeFieldsWithoutExposeAnnotation().create();
        return gson.fromJson(gson.toJson(server), ServerInfo.class);
    }

    /**
     * The value to store for a form field: the stored one when the field was not touched, else the
     * typed text without surrounding spaces.
     */
    public static String typedValue(String field, String stored) {
        return field.equals(stored) ? stored : field.trim();
    }

    /**
     * Operations work on a fresh read, so they never write an old copy over a newer list.
     */
    private boolean startOperation() {
        if (pinned || prefs == null)
            return false;
        loadDomoticzServers();
        return !serverListDamaged;
    }

    private int indexOf(String serverId, String serverName) {
        return indexOf(mServerList, serverId, serverName);
    }

    /**
     * The entry to write to: id and name must both match. Entries at the same address can share an
     * id, so an id alone may be another server.
     */
    private static int indexOf(List<ServerInfo> list, String serverId, String serverName) {
        for (int i = 0; i < list.size(); i++) {
            ServerInfo s = list.get(i);
            if (s.getServerName().equals(serverName) && s.getServerUniqueId().equals(serverId))
                return i;
        }
        return -1;
    }

    private int activeIndex() {
        return mActiveServer == null ? -1
                : indexOf(mActiveServer.getServerUniqueId(), mActiveServer.getServerName());
    }

    private boolean isNameTaken(String name, int except) {
        for (int i = 0; i < mServerList.size(); i++) {
            if (i != except && mServerList.get(i).getServerName().trim().equalsIgnoreCase(name.trim()))
                return true;
        }
        return false;
    }

    /**
     * Get current active server settings
     */
    public ServerInfo getActiveServer() {
        if (mActiveServer == null)
            mActiveServer = new ServerInfo();
        return mActiveServer;
    }

    /**
     * Reads the logins of the server in use and of the list once more, when they could not be read before; both
     * recover together. Stores nothing.
     */
    public void openActiveLogin() {
        ServerInfo active = mActiveServer;
        List<ServerInfo> closed = new ArrayList<>();
        synchronized (LOCK) {
            if (active != null && active.hasUnreadableLogin())
                closed.add(active);
            if (mServerList != null)
                for (ServerInfo server : mServerList)
                    if (server != active && server.hasUnreadableLogin())
                        closed.add(server);
        }
        // the keys are asked before the lock is taken again; what was read is remembered
        boolean readable = false;
        for (ServerInfo server : closed)
            readable |= server.readableLogin() != null;
        if (!readable)
            return;
        synchronized (LOCK) {
            // reading them is not a change of this instance
            boolean unchanged = activeAsJson().equals(seenActive);
            boolean asPinned = pinned && Objects.equals(loginOf(mActiveServer), pinnedLogin);
            for (ServerInfo server : closed)
                server.openLogin();
            if (unchanged)
                seenActive = activeAsJson();
            if (asPinned)
                pinnedLogin = loginOf(mActiveServer);
        }
    }

    /**
     * Set server as active server
     */
    public void setActiveServer(ServerInfo mActiveServer) {
        synchronized (LOCK) {
            this.mActiveServer = mActiveServer;
            if (pinned) {
                pinnedLogin = loginOf(mActiveServer);
                return; // in memory only
            }
            save(false, true);
        }
    }

    /**
     * Get all servers (enabled and disabled)
     */
    public ArrayList<ServerInfo> getServerList() {
        return mServerList;
    }

    /**
     * Get all servers that are Enabled
     */
    public ArrayList<ServerInfo> getEnabledServerList() {
        ArrayList<ServerInfo> activeServers = new ArrayList<>();
        for (ServerInfo s : mServerList) {
            if (s.isEnabled())
                activeServers.add(s);
        }
        return activeServers;
    }

    /**
     * this method is to parse the previous settings from shared preferences into the new structure
     */
    public void loadPreviousSettingsToServerInfo() {
        ServerInfo oPrefServer = readPreviousSettings();

        if (mServerList == null)
            mServerList = new ArrayList<>();
        mServerList.add(oPrefServer);
        setActiveServer(oPrefServer);
    }

    private ServerInfo readPreviousSettings() {
        String REMOTE_SERVER_USERNAME = "remote_server_username";
        String REMOTE_SERVER_PASSWORD = "remote_server_password";
        String REMOTE_SERVER_URL = "remote_server_url";
        String REMOTE_SERVER_PORT = "remote_server_port";
        String REMOTE_SERVER_DIRECTORY = "remote_server_directory";
        String REMOTE_SERVER_SECURE = "remote_server_secure";
        String REMOTE_SERVER_AUTHENTICATION_METHOD =
                "remote_server_authentication_method";
        String IS_LOCAL_SERVER_ADDRESS_DIFFERENT = "local_server_different_address";
        String USE_ONLY_LOCAL = "use_ony_local";
        String LOCAL_SERVER_USERNAME = "local_server_username";
        String LOCAL_SERVER_PASSWORD = "local_server_password";
        String LOCAL_SERVER_URL = "local_server_url";
        String LOCAL_SERVER_PORT = "local_server_port";
        String LOCAL_SERVER_DIRECTORY = "local_server_directory";
        String LOCAL_SERVER_SECURE = "local_server_secure";
        String LOCAL_SERVER_AUTHENTICATION_METHOD =
                "local_server_authentication_method";
        String LOCAL_SERVER_SSID = "local_server_ssid";

        ServerInfo oPrefServer = new ServerInfo();
        oPrefServer.setRemoteServerUsername(prefs.getString(REMOTE_SERVER_USERNAME, ""));
        oPrefServer.setRemoteServerPassword(prefs.getString(REMOTE_SERVER_PASSWORD, ""));
        oPrefServer.setRemoteServerUrl(prefs.getString(REMOTE_SERVER_URL, ""));
        oPrefServer.setRemoteServerDirectory(prefs.getString(REMOTE_SERVER_DIRECTORY, ""));
        oPrefServer.setRemoteServerPort(prefs.getString(REMOTE_SERVER_PORT, ""));
        oPrefServer.setRemoteServerSecure(prefs.getBoolean(REMOTE_SERVER_SECURE, true));
        oPrefServer.setRemoteServerAuthentication(prefs.getBoolean(REMOTE_SERVER_AUTHENTICATION_METHOD, true));

        if (!prefs.getBoolean(IS_LOCAL_SERVER_ADDRESS_DIFFERENT, false))
            oPrefServer.setLocalSameAddressAsRemote();

        oPrefServer.setUseOnlyLocal(prefs.getBoolean(USE_ONLY_LOCAL, false));
        oPrefServer.setIsLocalServerAddressDifferent(prefs.getBoolean(IS_LOCAL_SERVER_ADDRESS_DIFFERENT, false));
        oPrefServer.setLocalServerUsername(prefs.getString(LOCAL_SERVER_USERNAME, ""));
        oPrefServer.setLocalServerPassword(prefs.getString(LOCAL_SERVER_PASSWORD, ""));
        oPrefServer.setLocalServerUrl(prefs.getString(LOCAL_SERVER_URL, ""));
        oPrefServer.setLocalServerPort(prefs.getString(LOCAL_SERVER_PORT, ""));
        oPrefServer.setLocalServerDirectory(prefs.getString(LOCAL_SERVER_DIRECTORY, ""));
        oPrefServer.setLocalServerSecure(prefs.getBoolean(LOCAL_SERVER_SECURE, false));
        oPrefServer.setLocalServerAuthentication(prefs.getBoolean(LOCAL_SERVER_AUTHENTICATION_METHOD, false));
        oPrefServer.setLocalServerSsid(prefs.getStringSet(LOCAL_SERVER_SSID, null));
        oPrefServer.setEnabled(true);
        return oPrefServer;
    }

    /**
     * Get specific ServerInfo
     */
    public ServerInfo getServerInfo(String updateServerName) {
        if (UsefulBits.isEmpty(updateServerName) || this.mServerList == null || this.mServerList.size() <= 0)
            return null;

        for (ServerInfo s : mServerList) {
            if (s.getServerName().equals(updateServerName))
                return s;
        }

        return null;//not found
    }
}