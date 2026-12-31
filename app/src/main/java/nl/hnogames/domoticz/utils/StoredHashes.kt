package nl.hnogames.domoticz.utils

import android.content.SharedPreferences
import com.google.gson.JsonElement
import com.google.gson.JsonParser
import nl.hnogames.domoticzapi.Containers.ConfigInfo
import nl.hnogames.domoticzapi.Containers.ServerInfo
import nl.hnogames.domoticzapi.Utils.ServerUtil
import java.io.File
import java.io.ObjectInputStream
import java.io.ObjectOutputStream

/**
 * Older versions kept the hash of every user's password with the server's config, and the hash is as good as the
 * password at a login. This takes it out of what they wrote.
 */
object StoredHashes {
    /** The preferences which hold servers with their config. */
    private val SERVER_PREFS = setOf("remote_servers", "active_server")

    /** The files older versions cached in: the config with the hashes, and lists. Nothing reads them. */
    private val OLD_CACHES = listOf(
        "ConfigInfo", "Cameras", "Dashboard", "Events", "Logs", "Plans", "Scenes", "Switches", "Temperatures",
        "UserVariables", "Utilities", "Weathers",
    ).map { "$it.txt" }

    /** [json] without the passwords of the users in it; [json] itself when it holds none or cannot be read. */
    @JvmStatic
    fun strip(json: String): String {
        if ("\"mUsers\"" !in json || "\"Password\"" !in json) return json
        return runCatching {
            val root = JsonParser.parseString(json)
            if (remove(root)) root.toString() else json
        }.getOrDefault(json)
    }

    /** The value of the preference [key] as it may be stored or exported. */
    @JvmStatic
    fun strip(key: String, value: Any): Any = if (key in SERVER_PREFS && value is String) strip(value) else value

    private fun remove(element: JsonElement): Boolean {
        var removed = false
        if (element.isJsonArray) for (child in element.asJsonArray) removed = remove(child) || removed
        if (element.isJsonObject) for ((name, child) in element.asJsonObject.entrySet()) {
            if (name == "mUsers" && child.isJsonArray) {
                for (user in child.asJsonArray)
                    if (user.isJsonObject && user.asJsonObject.remove("Password") != null) removed = true
            } else removed = remove(child) || removed
        }
        return removed
    }

    /** Takes the hashes out of the server preferences; does nothing when there are none. */
    @JvmStatic
    fun cleanPreferences(prefs: SharedPreferences) {
        // no save may come between the read and the write of a list
        ServerUtil.locked {
            for (key in SERVER_PREFS) {
                val stored = prefs.all[key] as? String ?: continue
                val clean = strip(stored)
                if (clean != stored) prefs.edit().putString(key, clean).apply()
            }
        }
    }

    /** Deletes what older versions left in [filesDir]; at every start, as a restored backup can bring it back. */
    @JvmStatic
    fun deleteOldCaches(filesDir: File) {
        for (name in OLD_CACHES) File(filesDir, name).delete()
    }

    /**
     * Writes every config file in [filesDir] anew, which leaves the hashes out, once: [marker] is written when none of
     * an older version is left. A file which cannot be written anew goes; the server sends its config again.
     */
    @JvmStatic
    fun cleanConfigFiles(filesDir: File, marker: File) {
        if (marker.exists()) return
        val files = filesDir.listFiles() ?: return
        var clean = true
        for (file in files) {
            if (!file.isFile || !file.name.startsWith(ServerInfo.CONFIG_FILE_PREFIX)) continue
            if (!rewrite(file) && !file.delete() && file.exists()) clean = false
        }
        if (clean) runCatching { marker.createNewFile() }
    }

    private fun rewrite(file: File): Boolean {
        val copy = File(file.path + ".new")
        val written = runCatching {
            val config = ObjectInputStream(file.inputStream()).use { it.readObject() as ConfigInfo }
            ObjectOutputStream(copy.outputStream()).use { it.writeObject(config) }
            copy.renameTo(file)
        }.getOrDefault(false)
        if (!written) copy.delete()
        return written
    }
}
