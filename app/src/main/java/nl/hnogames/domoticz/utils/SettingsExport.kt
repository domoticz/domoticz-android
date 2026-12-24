package nl.hnogames.domoticz.utils

import java.io.ObjectOutputStream
import java.io.OutputStream
import java.util.concurrent.Callable

/** Writes a settings export. It holds passwords, so a file which was not finished does not stay. */
object SettingsExport {
    /** Writes [content] to the stream of [open]; [remove] takes the file away when that fails. */
    @JvmStatic
    fun write(content: Any, open: Callable<OutputStream?>, remove: Runnable): Boolean {
        return try {
            val stream = open.call() ?: return false.also { remove.run() }
            stream.use { file -> ObjectOutputStream(file).use { it.writeObject(content) } }
            true
        } catch (e: Exception) {
            remove.run()
            false
        } catch (e: OutOfMemoryError) {
            remove.run()
            false
        } catch (e: StackOverflowError) {
            remove.run()
            false
        }
    }
}
