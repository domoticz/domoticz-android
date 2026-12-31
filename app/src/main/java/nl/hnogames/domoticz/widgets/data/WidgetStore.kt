package nl.hnogames.domoticz.widgets.data

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import nl.hnogames.domoticz.widgets.WidgetCodes
import nl.hnogames.domoticz.widgets.database.WidgetDatabase
import java.util.concurrent.Executors

/**
 * The widget table behind one shared single thread executor for the whole process. Everything that touches the
 * DAO (refreshes, deletes, the config activity) is queued here, so writes of one widget never race each other.
 */
object WidgetStore {
    private const val TAG = "WidgetStore"
    private val executor = Executors.newSingleThreadExecutor { r -> Thread(r, "widget-store") }
    private val main = Handler(Looper.getMainLooper())

    @JvmStatic
    fun dao(context: Context): WidgetDao = WidgetDatabase.getInstance(context.applicationContext).widgetDao()

    /** Runs [block] on the store thread; an exception is logged and does not stop later blocks. */
    @JvmStatic
    fun execute(block: Runnable) {
        executor.execute {
            try {
                block.run()
            } catch (e: Exception) {
                Log.e(TAG, "Widget store task failed", e)
            }
        }
    }

    @JvmStatic
    fun postMain(block: Runnable) {
        main.post(block)
    }

    /**
     * Inserts or replaces the widget row, then runs [onComplete] on the main thread with true when the row was
     * written and false when saving failed.
     */
    @JvmStatic
    fun save(context: Context, entity: WidgetEntity, onComplete: ((Boolean) -> Unit)?) {
        val app = context.applicationContext
        executor.execute {
            val ok = try {
                entity.password = WidgetCodes.seal(entity.password)
                dao(app).insertWidget(entity)
                true
            } catch (e: Exception) {
                Log.e(TAG, "Error saving widget config for ID: ${entity.widgetId}", e)
                false
            }
            if (onComplete != null) main.post { onComplete(ok) }
        }
    }

    /** Seals the passcodes which older versions stored in clear text; one the phone cannot seal waits for the next start. */
    @JvmStatic
    fun sealStoredCodes(context: Context) {
        val app = context.applicationContext
        execute { WidgetCodes.sealStored(dao(app)) }
    }

    @JvmStatic
    fun delete(context: Context, widgetId: Int) {
        val app = context.applicationContext
        execute { dao(app).deleteWidget(widgetId) }
    }
}
