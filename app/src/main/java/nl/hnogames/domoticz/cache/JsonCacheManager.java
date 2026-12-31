package nl.hnogames.domoticz.cache;

import android.content.Context;

import androidx.room.Room;

import java.util.List;

public class JsonCacheManager {
    private static final String DATABASE_NAME = "json_cache_database";
    private AppDatabase db;

    public JsonCacheManager(Context context) {
        db = Room.databaseBuilder(context, AppDatabase.class, DATABASE_NAME).build();
    }

    public void saveJson(String key, String json) {
        JsonCache cache = new JsonCache();
        cache.key = key;
        cache.json = json;
        cache.timestamp = System.currentTimeMillis();
        db.jsonCacheDao().insertCache(cache);
    }

    public String getJson(String key) {
        JsonCache cache = db.jsonCacheDao().getCache(key);
        if (cache != null) {
            return cache.json;
        } else {
            return null;
        }
    }

    /** A cached JSON with its age. */
    public static final class Aged {
        public final String json;
        public final long ageMs;
        /** When it was saved, by the wall clock of then. */
        public final long savedAt;

        Aged(String json, long ageMs, long savedAt) {
            this.json = json;
            this.ageMs = ageMs;
            this.savedAt = savedAt;
        }
    }

    /** The cached JSON of {@code key} with its age when it is at most {@code maxAgeMs} old, else null. */
    public Aged getJsonIfFresh(String key, long maxAgeMs) {
        long now = System.currentTimeMillis();
        JsonCache cache = db.jsonCacheDao().getFresh(key, now - maxAgeMs);
        return cache != null ? new Aged(cache.json, Math.max(0, now - cache.timestamp), cache.timestamp) : null;
    }

    /** The cached JSON of {@code key} with its age, however old it is, or null. */
    public Aged getJsonWithAge(String key) {
        JsonCache cache = db.jsonCacheDao().getCache(key);
        return cache != null ? new Aged(cache.json, Math.max(0, System.currentTimeMillis() - cache.timestamp), cache.timestamp) : null;
    }

    /** Deletes the entries whose key starts with {@code prefix} and that are older than {@code maxAgeMs}. */
    public void prune(String prefix, long maxAgeMs) {
        db.jsonCacheDao().pruneOlder(prefix, System.currentTimeMillis() - maxAgeMs);
    }

    public List<String> keys() {
        return db.jsonCacheDao().keys();
    }

    public void removeCaches(List<String> keys) {
        db.jsonCacheDao().deleteKeys(keys);
    }

    public void clearAllCache() {
        db.jsonCacheDao().deleteAll();
    }

    public void removeCache(String key) {
        JsonCache cache = db.jsonCacheDao().getCache(key);
        if (cache != null) {
            db.jsonCacheDao().delete(cache);
        }
    }
}