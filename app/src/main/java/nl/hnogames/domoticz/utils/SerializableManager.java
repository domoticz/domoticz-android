
package nl.hnogames.domoticz.utils;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import java.io.File;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.function.Predicate;

import nl.hnogames.domoticz.cache.JsonCacheManager;
import nl.hnogames.domoticzapi.Containers.ServerInfo;
import nl.hnogames.domoticzapi.Utils.ServerUtil;

public class SerializableManager {
    private static final Executor executor = Executors.newSingleThreadExecutor();
    private static JsonCacheManager jsonCacheManager;

    /** The one Room cache of the app; created on first use. Call it off the main thread (the first call opens the database). */
    public static synchronized JsonCacheManager getJsonCacheManager(Context context) {
        if (jsonCacheManager == null)
            jsonCacheManager = new JsonCacheManager(context.getApplicationContext());
        return jsonCacheManager;
    }

    public static void initialize(Context context, InitializationCallback callback) {
        executor.execute(() -> {
            getJsonCacheManager(context);
            new Handler(Looper.getMainLooper()).post(callback::onInitialized);
        });
    }

    public static void cleanAllSerializableObjects(Context context) {
        executor.execute(() -> {
            if (jsonCacheManager == null) {
                initialize(context, () -> executor.execute(() -> jsonCacheManager.clearAllCache()));
            } else {
                executor.execute(() -> jsonCacheManager.clearAllCache());
            }
        });
    }

    public static <T> void saveSerializable(Context context, T objectToSave, String fileName) {
        executor.execute(() -> {
            Gson gson = new GsonBuilder().serializeSpecialFloatingPointValues().create();
            String json = gson.toJson(objectToSave);
            if (jsonCacheManager == null) {
                initialize(context, () -> executor.execute(() -> jsonCacheManager.saveJson(fileName, json)));
            } else {
                executor.execute(() -> jsonCacheManager.saveJson(fileName, json));
            }
        });
    }

    public static <T> void readSerializedObject(Context context, String fileName, Type typeOfT, JsonCacheCallback<T> callback) {
        executor.execute(() -> {
            if (jsonCacheManager == null) {
                initialize(context, () -> executor.execute(() -> {
                    try {
                        T result = new Gson().fromJson(jsonCacheManager.getJson(fileName), typeOfT);
                        new Handler(Looper.getMainLooper()).post(() -> callback.onObjectLoaded(result));
                    } catch (Exception e) {
                        // If deserialization fails, remove the cache object
                        unreadable(context, fileName, callback);
                    }
                }));
            } else {
                executor.execute(() -> {
                    try {
                        T result = new Gson().fromJson(jsonCacheManager.getJson(fileName), typeOfT);
                        new Handler(Looper.getMainLooper()).post(() -> callback.onObjectLoaded(result));
                    } catch (Exception e) {
                        // If deserialization fails, remove the cache object
                        unreadable(context, fileName, callback);
                    }
                });
            }
        });
    }

    public static <T> void readSerializedObject(Context context, String fileName, Class<T> classOfT, JsonCacheCallback<T> callback) {
        executor.execute(() -> {
            if (jsonCacheManager == null) {
                initialize(context, () -> executor.execute(() -> {
                    try {
                        T result = new Gson().fromJson(jsonCacheManager.getJson(fileName), classOfT);
                        new Handler(Looper.getMainLooper()).post(() -> callback.onObjectLoaded(result));
                    } catch (Exception e) {
                        // If deserialization fails, remove the cache object
                        unreadable(context, fileName, callback);
                    }
                }));
            } else {
                executor.execute(() -> {
                    try {
                        T result = new Gson().fromJson(jsonCacheManager.getJson(fileName), classOfT);
                        new Handler(Looper.getMainLooper()).post(() -> callback.onObjectLoaded(result));
                    } catch (Exception e) {
                        // If deserialization fails, remove the cache object
                        unreadable(context, fileName, callback);
                    }
                });
            }
        });
    }

    /** A cache which cannot be read goes, and the caller hears that there is nothing: it must not wait for ever. */
    private static <T> void unreadable(Context context, String fileName, JsonCacheCallback<T> callback) {
        new Handler(Looper.getMainLooper()).post(() -> callback.onObjectLoaded(null));
        removeSerializable(context, fileName);
    }

    /** {@link #readSerializedObject} with the time at which the object was saved. */
    public static <T> void readSerializedWithAge(Context context, String fileName, Type typeOfT, AgedCallback<T> callback) {
        executor.execute(() -> {
            try {
                JsonCacheManager.Aged aged = getJsonCacheManager(context).getJsonWithAge(fileName);
                T result = aged == null ? null : new Gson().fromJson(aged.json, typeOfT);
                long savedAt = aged == null ? 0 : ListCache.savedAt(aged.savedAt, System.currentTimeMillis());
                new Handler(Looper.getMainLooper()).post(() -> callback.onObjectLoaded(result, savedAt));
            } catch (Exception e) {
                // the page must hear that there is nothing, or it never asks the server
                new Handler(Looper.getMainLooper()).post(() -> callback.onObjectLoaded(null, 0));
                removeSerializable(context, fileName);
            }
        });
    }

    public interface AgedCallback<T> {
        void onObjectLoaded(T object, long savedAt);
    }

    /** Deletes what earlier versions cached of the logs, events and user variables; nothing ever read it, the lists
     * which were not kept per server and those of removed servers, see {@link ListCache}. */
    public static void removeUnreadCaches(Context context) {
        Context app = context.getApplicationContext();
        executor.execute(() -> {
            // not on the calling thread: at start that is the main one, and Domoticz must not be built there yet
            Set<String> servers = serverKeys(app);
            try {
                getJsonCacheManager(app).removeCaches(Arrays.asList("Logs", "Events", "UserVariables", "ConfigInfo",
                        "Switches", "Devices", "Plans", "Scenes", "TemperatureDevices", "WeatherDevices", "UtilityDevices"));
                removeKeys(app, key -> ListCache.INSTANCE.isObsolete(key, servers));
            } catch (Exception e) {
                Log.w("SerializableManager", "Removing old caches failed: " + e.getClass().getSimpleName());
            }
        });
    }

    /** Deletes the cached lists of a server, as what they hold is of another address or login. */
    public static void removeListCaches(Context context, String serverId) {
        Context app = context.getApplicationContext();
        executor.execute(() -> {
            try {
                removeKeys(app, key -> ListCache.INSTANCE.isOfServer(key, serverId));
            } catch (Exception e) {
                Log.w("SerializableManager", "Removing list caches failed: " + e.getClass().getSimpleName());
            }
        });
    }

    /**
     * Takes the password hashes of older versions out of the cached server configs, once: the marker is written when
     * all are done. Runs before any later read of the cache.
     */
    public static void removeCachedUserHashes(Context context) {
        Context app = context.getApplicationContext();
        executor.execute(() -> {
            File marker = new File(app.getNoBackupFilesDir(), "config_cache_hashes_removed");
            if (marker.exists()) return;
            try {
                for (String key : getJsonCacheManager(app).keys()) {
                    if (!key.startsWith("ConfigInfo")) continue;
                    String json = getJsonCacheManager(app).getJson(key);
                    if (json == null) continue;
                    String clean = StoredHashes.strip(json);
                    if (!clean.equals(json)) getJsonCacheManager(app).saveJson(key, clean);
                }
                marker.createNewFile();
            } catch (Exception e) {
                // no marker: again at the next start
                Log.w("SerializableManager", "Cleaning cached configs failed: " + e.getClass().getSimpleName());
            }
        });
    }

    private static void removeKeys(Context app, Predicate<String> which) {
        List<String> keys = new ArrayList<>(getJsonCacheManager(app).keys());
        keys.removeIf(which.negate());
        for (int from = 0; from < keys.size(); from += 500)
            getJsonCacheManager(app).removeCaches(keys.subList(from, Math.min(from + 500, keys.size())));
    }

    /** {@link ListCache} keys of an empty base for every server; empty when they cannot all be read. */
    private static Set<String> serverKeys(Context app) {
        Set<String> keys = new HashSet<>();
        try {
            ServerUtil servers = new ServerUtil(app);
            List<ServerInfo> all = new ArrayList<>(servers.getServerList());
            all.add(servers.getActiveServer());
            keys.addAll(ListCache.INSTANCE.serverKeys(all,
                    servers.isServerListDamaged() || servers.hasUnreadableServers()));
        } catch (Exception e) {
            keys.clear();
        }
        return keys;
    }

    public static void removeSerializable(Context context, String filename) {
        executor.execute(() -> {
            if (jsonCacheManager == null) {
                initialize(context, () -> executor.execute(() -> jsonCacheManager.removeCache(filename)));
            } else {
                executor.execute(() -> jsonCacheManager.removeCache(filename));
            }
        });
    }

    public interface InitializationCallback {
        void onInitialized();
    }

    public interface JsonCacheCallback<T> {
        void onObjectLoaded(T object);
    }
}