package nl.hnogames.domoticz.utils

import nl.hnogames.domoticz.routines.engine.RoutineImport
import java.io.ByteArrayOutputStream
import java.io.ObjectOutputStream
import java.io.OutputStream
import java.util.concurrent.Callable

/**
 * Writes a settings export. It holds device codes, so a file which was not finished does not stay. The file may be an
 * older export the user chose to overwrite: it is only taken away once writing to it started, or when it is empty.
 */
object SettingsExport {
    /** What an export holds of the stored [preferences]: no server password, password hash or session. */
    @JvmStatic
    fun content(preferences: Map<String, *>): HashMap<String, Any> {
        val content = HashMap<String, Any>()
        for ((key, value) in preferences) {
            if (value == null || !RoutineImport.exports(key)) continue
            ServerLogins.forExport(key, StoredHashes.strip(key, value))?.let { content[key] = it }
        }
        return content
    }

    /**
     * The received messages of this phone, under any of the key names they had. They are neither exported nor imported:
     * an older export that holds them must not replace the ones here.
     */
    @JvmStatic
    fun isMessageHistory(key: String): Boolean = key in MESSAGE_HISTORY_KEYS

    private val MESSAGE_HISTORY_KEYS = setOf(
        "receivedNotifications", "receivedNotificationsLog", "receivedNotificationsLogv2", "receivedNotificationsLogv3",
    )

    /**
     * Writes [content] to the stream of [open], which is only asked once [content] is serialized. [size] tells how
     * large the file is, or null when that is unknown; [remove] takes it away.
     */
    @JvmStatic
    fun write(content: Any, open: Callable<OutputStream?>, size: Callable<Long?>, remove: Runnable): Boolean {
        var started = false
        fun discard() = if (started) remove.run() else removeIfEmpty(size, remove)
        return try {
            val bytes = ByteArrayOutputStream()
            ObjectOutputStream(bytes).use { it.writeObject(content) }
            val stream = open.call() ?: return false.also { discard() }
            started = true
            stream.use { bytes.writeTo(it) }
            true
        } catch (e: Exception) {
            discard()
            false
        } catch (e: OutOfMemoryError) {
            discard()
            false
        } catch (e: StackOverflowError) {
            discard()
            false
        }
    }

    /** For a failure before anything was written: only a file which holds nothing is taken away. */
    @JvmStatic
    fun removeIfEmpty(size: Callable<Long?>, remove: Runnable) {
        val empty = try {
            size.call() == 0L
        } catch (e: Exception) {
            false
        }
        if (empty) remove.run()
    }
}
