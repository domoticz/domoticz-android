
package nl.hnogames.domoticz.utils;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import java.lang.reflect.Type;
import java.util.Arrays;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

import nl.hnogames.domoticz.cache.JsonCacheManager;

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
                        removeSerializable(context, fileName);
                    }
                }));
            } else {
                executor.execute(() -> {
                    try {
                        T result = new Gson().fromJson(jsonCacheManager.getJson(fileName), typeOfT);
                        new Handler(Looper.getMainLooper()).post(() -> callback.onObjectLoaded(result));
                    } catch (Exception e) {
                        // If deserialization fails, remove the cache object
                        removeSerializable(context, fileName);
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
                        removeSerializable(context, fileName);
                    }
                }));
            } else {
                executor.execute(() -> {
                    try {
                        T result = new Gson().fromJson(jsonCacheManager.getJson(fileName), classOfT);
                        new Handler(Looper.getMainLooper()).post(() -> callback.onObjectLoaded(result));
                    } catch (Exception e) {
                        // If deserialization fails, remove the cache object
                        removeSerializable(context, fileName);
                    }
                });
            }
        });
    }

    /** {@link #readSerializedObject} with the time at which the object was saved. */
    public static <T> void readSerializedWithAge(Context context, String fileName, Type typeOfT, AgedCallback<T> callback) {
        executor.execute(() -> {
            try {
                JsonCacheManager.Aged aged = getJsonCacheManager(context).getJsonWithAge(fileName);
                T result = aged == null ? null : new Gson().fromJson(aged.json, typeOfT);
                long savedAt = aged == null ? 0 : System.currentTimeMillis() - aged.ageMs;
                new Handler(Looper.getMainLooper()).post(() -> callback.onObjectLoaded(result, savedAt));
            } catch (Exception e) {
                removeSerializable(context, fileName);
            }
        });
    }

    public interface AgedCallback<T> {
        void onObjectLoaded(T object, long savedAt);
    }

    /** Deletes what earlier versions cached of the logs, events and user variables; nothing ever read it, and the lists
     * which were not kept per server, see {@link ListCache}. */
    public static void removeUnreadCaches(Context context) {
        Context app = context.getApplicationContext();
        executor.execute(() -> {
            try {
                getJsonCacheManager(app).removeCaches(Arrays.asList("Logs", "Events", "UserVariables",
                        "Switches", "Devices", "Plans", "Scenes", "TemperatureDevices", "WeatherDevices", "UtilityDevices"));
            } catch (Exception e) {
                Log.w("SerializableManager", "Removing old caches failed: " + e.getClass().getSimpleName());
            }
        });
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