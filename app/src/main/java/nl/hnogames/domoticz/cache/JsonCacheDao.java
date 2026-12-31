package nl.hnogames.domoticz.cache;

import androidx.room.Dao;
import androidx.room.Delete;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;

import java.util.List;

@Dao
public interface JsonCacheDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void insertCache(JsonCache jsonCache);

    @Query("SELECT * FROM json_cache WHERE key = :key")
    JsonCache getCache(String key);

    @Query("SELECT * FROM json_cache WHERE key = :key AND timestamp >= :minTs")
    JsonCache getFresh(String key, long minTs);

    @Query("DELETE FROM json_cache WHERE key LIKE :prefix || '%' AND timestamp < :ts")
    int pruneOlder(String prefix, long ts);

    /** Deletes without reading the rows, so an entry too large to load can go as well. */
    @Query("DELETE FROM json_cache WHERE `key` IN (:keys)")
    void deleteKeys(List<String> keys);

    @Query("SELECT `key` FROM json_cache")
    List<String> keys();

    @Query("DELETE FROM json_cache")
    void deleteAll();

    @Delete
    void delete(JsonCache jsonCache);
}