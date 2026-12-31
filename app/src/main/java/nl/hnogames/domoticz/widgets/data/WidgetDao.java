package nl.hnogames.domoticz.widgets.data;

import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;

import java.util.List;

@Dao
public interface WidgetDao {
    @Query("SELECT * FROM widgets WHERE widgetId = :widgetId")
    WidgetEntity getWidget(int widgetId);

    @Query("SELECT * FROM widgets WHERE widgetId = :widgetId")
    LiveData<WidgetEntity> getWidgetLiveData(int widgetId);

    @Query("SELECT * FROM widgets")
    LiveData<List<WidgetEntity>> getAllWidgets();

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void insertWidget(WidgetEntity widget);

    @Query("DELETE FROM widgets WHERE widgetId = :widgetId")
    void deleteWidget(int widgetId);

    @Query("UPDATE widgets SET lastUpdate = :timestamp WHERE widgetId = :widgetId")
    void updateTimestamp(int widgetId, long timestamp);

    @Query("SELECT * FROM widgets")
    List<WidgetEntity> getAll();

    @Query("UPDATE widgets SET cacheJson = :cacheJson, cachedAt = :cachedAt WHERE widgetId = :widgetId")
    void updateCache(int widgetId, String cacheJson, long cachedAt);

    @Query("UPDATE widgets SET lastAttemptAt = :lastAttemptAt, lastErrorCode = :lastErrorCode WHERE widgetId = :widgetId")
    void markAttempt(int widgetId, long lastAttemptAt, int lastErrorCode);

    @Query("UPDATE widgets SET serverId = :serverId, serverName = :serverName WHERE widgetId = :widgetId")
    void pinServer(int widgetId, String serverId, String serverName);

    /** Writes [sealed] only while the row still holds [old]. */
    @Query("UPDATE widgets SET password = :sealed WHERE widgetId = :widgetId AND password = :old")
    void replacePassword(int widgetId, String old, String sealed);
}
