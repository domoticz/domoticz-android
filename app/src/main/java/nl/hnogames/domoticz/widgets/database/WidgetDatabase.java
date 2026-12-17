package nl.hnogames.domoticz.widgets.database;

import android.content.Context;

import androidx.room.Database;
import androidx.room.Room;
import androidx.room.RoomDatabase;
import androidx.room.migration.Migration;
import androidx.sqlite.db.SupportSQLiteDatabase;

import nl.hnogames.domoticz.widgets.data.WidgetDao;
import nl.hnogames.domoticz.widgets.data.WidgetEntity;

/**
 * Widget database using Room
 * Ensures data persistence across app updates
 */
@Database(entities = {WidgetEntity.class}, version = 2, exportSchema = true)
public abstract class WidgetDatabase extends RoomDatabase {
    private static final String DATABASE_NAME = "widgets.db";
    private static volatile WidgetDatabase INSTANCE;

    static final Migration MIGRATION_1_2 = new Migration(1, 2) {
        @Override
        public void migrate(SupportSQLiteDatabase db) {
            db.execSQL("ALTER TABLE `widgets` ADD COLUMN `serverId` TEXT");
            db.execSQL("ALTER TABLE `widgets` ADD COLUMN `serverName` TEXT");
            db.execSQL("ALTER TABLE `widgets` ADD COLUMN `kind` TEXT NOT NULL DEFAULT 'device'");
            db.execSQL("ALTER TABLE `widgets` ADD COLUMN `cacheJson` TEXT");
            db.execSQL("ALTER TABLE `widgets` ADD COLUMN `cachedAt` INTEGER NOT NULL DEFAULT 0");
            db.execSQL("ALTER TABLE `widgets` ADD COLUMN `lastAttemptAt` INTEGER NOT NULL DEFAULT 0");
            db.execSQL("ALTER TABLE `widgets` ADD COLUMN `lastErrorCode` INTEGER NOT NULL DEFAULT 0");
        }
    };

    public abstract WidgetDao widgetDao();

    public static WidgetDatabase getInstance(Context context) {
        if (INSTANCE == null) {
            synchronized (WidgetDatabase.class) {
                if (INSTANCE == null) {
                    INSTANCE = Room.databaseBuilder(
                        context.getApplicationContext(),
                        WidgetDatabase.class,
                        DATABASE_NAME
                    )
                    .addMigrations(MIGRATION_1_2)
                    .fallbackToDestructiveMigrationOnDowngrade()
                    .build();
                }
            }
        }
        return INSTANCE;
    }
}
