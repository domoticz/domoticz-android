package nl.hnogames.domoticz.utils

import nl.hnogames.domoticzapi.Utils.ServerUtil
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.InvalidClassException
import java.io.InvalidObjectException
import java.io.ObjectInputStream
import java.io.ObjectStreamClass

/** Reads a settings export and checks all of it, so that nothing is written from a bad file. */
object SettingsImport {
    // far above any real export, which is some kilobytes
    private const val MAX_BYTES = 10 * 1024 * 1024

    // what SharedPreferences.getAll() can hold, besides strings, which need no class
    private val exportClasses = listOf(
        java.util.HashMap::class.java,
        java.util.HashSet::class.java,
        java.util.LinkedHashSet::class.java,
        java.lang.Boolean::class.java,
        java.lang.Integer::class.java,
        java.lang.Long::class.java,
        java.lang.Float::class.java,
        java.lang.Number::class.java,
    ).map { it.name }.toSet()

    private class ExportStream(input: InputStream) : ObjectInputStream(input) {
        override fun resolveClass(desc: ObjectStreamClass): Class<*> {
            if (desc.name !in exportClasses) throw InvalidClassException(desc.name, "Not part of a settings export")
            return super.resolveClass(desc)
        }

        override fun resolveProxyClass(interfaces: Array<out String>): Class<*> =
            throw InvalidClassException("Not part of a settings export")
    }

    /**
     * The settings in [input]. Throws when it is no export, is too large or nested too deeply, or its
     * server list cannot be read.
     */
    @JvmStatic
    @Throws(IOException::class, ClassNotFoundException::class)
    fun read(input: InputStream): Map<String, Any?> = try {
        check(ByteArrayInputStream(readLimited(input)))
    } catch (e: StackOverflowError) {
        throw InvalidObjectException("Not a settings export")
    } catch (e: OutOfMemoryError) {
        throw InvalidObjectException("Not a settings export")
    }

    private fun readLimited(input: InputStream): ByteArray {
        val bytes = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) return bytes.toByteArray()
            if (bytes.size() + count > MAX_BYTES) throw InvalidObjectException("Too large for a settings export")
            bytes.write(buffer, 0, count)
        }
    }

    private fun check(input: InputStream): Map<String, Any?> {
        val content = ExportStream(input).use { it.readObject() } as? Map<*, *>
            ?: throw InvalidObjectException("Not a settings export")
        val entries = LinkedHashMap<String, Any?>()
        for ((key, value) in content) {
            if (key !is String || (value is Set<*> && value.any { it != null && it !is String }))
                throw InvalidObjectException("Not a settings export")
            // an export of an older version holds password hashes: they are not stored
            entries[key] = if (value == null) null else StoredHashes.strip(key, value)
        }
        val servers = entries["remote_servers"]
        if (servers != null && (servers !is String || !ServerUtil.isReadableServerList(servers)))
            throw InvalidObjectException("The server list cannot be read")
        val active = entries["active_server"]
        if (active != null && active !is String)
            throw InvalidObjectException("The active server cannot be read")
        return entries
    }
}
