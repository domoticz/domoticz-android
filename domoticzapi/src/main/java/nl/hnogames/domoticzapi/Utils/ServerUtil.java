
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
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import nl.hnogames.domoticzapi.Containers.ConfigInfo;
import nl.hnogames.domoticzapi.Containers.ServerInfo;
import nl.hnogames.domoticzapi.Containers.ServerUpdateInfo;
import nl.hnogames.domoticzapi.Domoticz;

public class ServerUtil {

    private final String SERVER_PREFS = "remote_servers";
    private final String SERVER_PREFS_ACTIVE = "active_server";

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
        loadDomoticzServers();
        // an empty list here means nothing is stored; a damaged one has a stand-in entry
        if (mServerList.isEmpty()) {
            //try to recover from previous settings framework:
            Log.i(this.getClass().getSimpleName(), "Recovering old settings to new Object model");
            loadPreviousSettingsToServerInfo();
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
            loadDomoticzServers();
        }
        this.mActiveServer = pinned;
    }

    /**
     * Pinned constructor reading from the given preferences directly (no Context); for JVM tests.
     * Null preferences are tolerated: nothing is loaded and nothing is ever written.
     */
    public ServerUtil(SharedPreferences prefs, ServerInfo pinned) {
        this.pinned = true;
        this.gson = new GsonBuilder().excludeFieldsWithoutExposeAnnotation().create();
        this.prefs = prefs;
        if (prefs != null)
            loadDomoticzServers();
        this.mActiveServer = pinned;
    }

    public boolean isPinned() {
        return pinned;
    }

    /**
     * Returns a copy of the list with the entry matching the pinned server replaced by it,
     * or null if the list has no such entry. Pure; used for pinned-mode saves.
     */
    public static ArrayList<ServerInfo> replacePinnedInList(List<ServerInfo> list, ServerInfo pinned) {
        if (list == null || pinned == null)
            return null;
        int i = ServerMatch.indexOf(list, pinned.getServerUniqueId(), pinned.getServerName());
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
        serverListDamaged = false;
        unreadableEntries.clear();
        mServerList = new ArrayList<>();

        String serverSettings = prefs.getString(SERVER_PREFS, "");
        if (!UsefulBits.isEmpty(serverSettings)) {
            List<ServerInfo> readable = new ArrayList<>();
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
            addWithUniqueNames(readable);
            if (mServerList.isEmpty() && !unreadableEntries.isEmpty())
                serverListDamaged = true;
        }
        serverListLoadFailed = serverListDamaged || !unreadableEntries.isEmpty();
        if (serverListLoadFailed)
            Log.w("ServerUtil", "Stored server list is not fully readable");

        if (!mServerList.isEmpty()) {
            mActiveServer = mServerList.get(0);         //set default
            ServerInfo active = readStoredActiveServer();
            if (active != null)
                mActiveServer = active;
        } else if (serverListDamaged) {
            ServerInfo standIn = readStoredActiveServer();
            if (standIn == null)
                standIn = readPreviousSettings();
            mActiveServer = standIn;
            mServerList.add(standIn);
        }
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
    private void addWithUniqueNames(List<ServerInfo> readable) {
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
    }

    /**
     * True when nothing of the stored server list could be read. It is then never written over.
     */
    public boolean isServerListDamaged() {
        return serverListDamaged;
    }

    /**
     * Replaces a damaged stored list with the servers in memory. Only for an explicit user choice.
     * The stored text is first copied to the no-backup folder; that copy holds passwords and must
     * never be exported, logged or backed up.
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
        File copy = new File(backupDir, "damaged_servers_" + System.currentTimeMillis() + ".json");
        try (FileOutputStream out = new FileOutputStream(copy)) {
            out.write(prefs.getString(SERVER_PREFS, "").getBytes(StandardCharsets.UTF_8));
            out.getFD().sync();
        } catch (IOException e) {
            return false;
        }
        serverListDamaged = false;
        serverListLoadFailed = false;
        unreadableEntries.clear();
        saveDomoticzServers(false);
        return true;
    }

    /**
     * Saves all Domoticz servers to shared preferences
     *
     * @param saveActiveServer true if active server should be updated
     */
    public void saveDomoticzServers(boolean saveActiveServer) {
        if (pinned) {
            savePinned(saveActiveServer);
            return;
        }
        if (saveActiveServer)
            putServerInList(mActiveServer.getServerName(), mActiveServer);

        if (serverListDamaged)
            return;

        if (editor == null)
            editor = prefs.edit();

        editor.putString(SERVER_PREFS_ACTIVE, gson.toJson(mActiveServer))
                .putString(SERVER_PREFS, serializedList())
                .apply();
    }

    private String serializedList() {
        String json = gson.toJson(mServerList);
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
        loadDomoticzServers();
        mActiveServer = pin;
        if (serverListLoadFailed)
            return; // part of the list is unreadable; leave it to the app's own saves
        ArrayList<ServerInfo> updated = replacePinnedInList(mServerList, pin);
        if (updated == null)
            return;
        mServerList = updated;
        if (editor == null)
            editor = prefs.edit();
        editor.putString(SERVER_PREFS, gson.toJson(mServerList)).apply();
    }

    /**
     * Add a ServerInfo to the list, or update if Server with name already exists
     *
     * @param server ServerInfo object to be saved
     */
    public void putServerInList(String serverNameToUpdate, ServerInfo server) {
        if (server != null) {
            if (mServerList == null) {
                mServerList = new ArrayList<>();
                mServerList.add(server);
            } else {
                boolean found = false;
                int i = 0;
                for (ServerInfo s : mServerList) {
                    if (s.getServerName().equals(serverNameToUpdate)) {
                        found = true;
                        break;
                    }
                    i++;
                }
                if (found) {
                    mServerList.remove(i);
                }
                mServerList.add(server);
            }
        }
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
     * Set server as active server
     */
    public void setActiveServer(ServerInfo mActiveServer) {
        this.mActiveServer = mActiveServer;
        Domoticz.BasicAuthDetected = false;
        if (pinned)
            return; // in memory only
        saveDomoticzServers(false);
    }

    /**
     * Remove a ServerInfo from the list of servers
     *
     * @param server ServerInfo object to be removed
     */
    public void removeServer(ServerInfo server) {
        if (server == null || mServerList == null || mServerList.size() <= 0)
            return;

        boolean found = false;
        int i = 0;
        for (ServerInfo s : mServerList) {
            if (s.getServerName().equals(server.getServerName())) {
                found = true;
                break;
            }
            i++;
        }
        if (found) {
            mServerList.remove(i);
        }
        saveDomoticzServers(false);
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
     * add new Domoticz server to the list
     *
     * @param server ServerInfo add new server to the list
     */
    public boolean addDomoticzServer(ServerInfo server) {
        if (mServerList == null)
            mServerList = new ArrayList<>();

        boolean alreadyContains = false;
        for (ServerInfo s : mServerList) {
            if (s.getServerName().equals(server.getServerName()))
                alreadyContains = true;
        }

        if (!alreadyContains) {
            mServerList.add(server);
            saveDomoticzServers(false);
            return true;
        } else
            return false;
    }

    /**
     * Check if server name is unique
     *
     * @param server ServerInfo to check the name from
     */
    public boolean checkUniqueServerName(ServerInfo server) {
        boolean alreadyContains = false;
        for (ServerInfo s : mServerList) {
            if (s.getServerName().equals(server.getServerName()))
                alreadyContains = true;
        }
        return !alreadyContains;
    }

    /**
     * Update / Save specific ServerInfo object (so not the active!!)
     *
     * @param server ServerInfo to be saved
     */
    public void updateServerInfo(ServerInfo server) {
        putServerInList(server.getServerName(), server);
        saveDomoticzServers(false);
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