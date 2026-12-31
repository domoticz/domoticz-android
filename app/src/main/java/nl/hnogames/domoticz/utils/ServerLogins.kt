package nl.hnogames.domoticz.utils

import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.JsonPrimitive
import nl.hnogames.domoticzapi.Utils.LoginMigration
import nl.hnogames.domoticzapi.Utils.LoginVault
import nl.hnogames.domoticzapi.Utils.LoginVaults
import nl.hnogames.domoticzapi.Utils.ServerUtil

/**
 * Server logins stay on the phone: an export holds none, and an import keeps the phone's login only for a server which
 * the file connects to in the same way. Everything here works on the stored JSON, so that a login which cannot be read
 * is carried as it is.
 */
object ServerLogins {
    private const val SERVERS = "remote_servers"
    private const val ACTIVE = "active_server"
    private const val REMOTE_PASSWORD = "REMOTE_SERVER_PASSWORD"
    private const val LOCAL_PASSWORD = "LOCAL_SERVER_PASSWORD"
    private const val SEALED = "LOGIN_SEALED"
    private val PASSWORDS = listOf(REMOTE_PASSWORD, LOCAL_PASSWORD)
    private val LOGIN = PASSWORDS + "LOGIN_ID" + SEALED
    /** These can hold a login of their own, as in "user:password@host". */
    private val ADDRESSES = listOf(
        "REMOTE_SERVER_URL", "REMOTE_SERVER_DIRECTORY", "LOCAL_SERVER_URL", "LOCAL_SERVER_DIRECTORY",
    )

    /** Where the oldest versions kept the passwords. */
    val OLD_PASSWORD_KEYS = listOf("remote_server_password", "local_server_password")

    /** The preferences of the oldest versions which say where their one server is and how to sign in to it. */
    private fun isOldSetting(key: String) =
        key.startsWith("remote_server_") || key.startsWith("local_server_") || key == "use_ony_local"

    /** What has to be equal for a password to go where it went before, with the value of a missing field. */
    private val CONNECTION = mapOf(
        "REMOTE_SERVER_USERNAME" to "", "REMOTE_SERVER_URL" to "", "REMOTE_SERVER_PORT" to "",
        "REMOTE_SERVER_DIRECTORY" to "", "REMOTE_SERVER_SECURE" to "true",
        "LOCAL_SERVER_USERNAME" to "", "LOCAL_SERVER_URL" to "", "LOCAL_SERVER_PORT" to "",
        "LOCAL_SERVER_DIRECTORY" to "", "LOCAL_SERVER_SECURE" to "false",
        "IS_LOCAL_SERVER_ADDRESS_DIFFERENT" to "false", "USE_ONLY_LOCAL" to "false",
    )

    /** The value of the preference [key] as an export holds it, or null when it is left out. */
    fun forExport(key: String, value: Any): Any? = when {
        isOldSetting(key) && (key.endsWith("_url") || key.endsWith("_directory")) && value is String ->
            LoginMigration.withoutUserInfo(value, key.endsWith("_directory"))
        key != SERVERS && key != ACTIVE -> value
        value !is String -> null
        key == ACTIVE -> (parse(value) as? JsonObject)?.let { write(withoutLogins(it)) }
        else -> exportedList(value)
    }

    private fun exportedList(stored: String): String? {
        if (!ServerUtil.isReadableServerList(stored)) return null
        val list = parse(stored) as? JsonArray ?: return stored.takeIf { it.isEmpty() }
        // an entry which is no object is text which cannot be searched for a password
        val entries = list.filterIsInstance<JsonObject>()
        if (entries.isEmpty() && list.size() > 0) return null
        return write(JsonArray().apply { entries.forEach { add(withoutLogins(it)) } })
    }

    private fun withoutLogins(element: JsonElement): JsonElement {
        if (element is JsonObject) {
            LOGIN.forEach { element.remove(it) }
            ADDRESSES.forEach { name -> address(element, name)?.let { element.addProperty(name, stripped(name, it)) } }
            element.entrySet().forEach { withoutLogins(it.value) }
        }
        if (element is JsonArray) element.forEach { withoutLogins(it) }
        return element
    }

    private fun address(server: JsonObject, name: String): String? =
        (server.get(name) as? JsonPrimitive)?.takeIf { it.isString }?.asString

    private fun stripped(name: String, value: String) =
        LoginMigration.withoutUserInfo(value, name.endsWith("_DIRECTORY"))

    /**
     * [file] with its servers merged with those of the [device]; [passwordless] names the servers which arrive with a
     * user name and no password. [replacesDamaged] is true when the file's list takes the place of one which cannot be
     * read.
     */
    class Merged(val file: Map<String, Any?>, val passwordless: List<String>, val replacesDamaged: Boolean) {
        override fun toString() = "Merged"
    }

    fun merge(file: Map<String, Any?>, device: Map<String, Any?>): Merged {
        val storedList = device[SERVERS] as? String
        val storedActive = device[ACTIVE] as? String
        val phoneList = storedList?.let { parse(it) } as? JsonArray
        val phoneActive = storedActive?.let { parse(it) } as? JsonObject
        val entries = phoneList?.filterIsInstance<JsonObject>().orEmpty()
        // next to a damaged list the server in use still has its login
        val candidates = entries.ifEmpty { listOfNotNull(phoneActive) }
        val result = LinkedHashMap(file)
        // an old password goes to the server the old settings of this phone name, so a file must not change those
        if (OLD_PASSWORD_KEYS.any { !(device[it] as? String).isNullOrEmpty() }) result.keys.removeAll { isOldSetting(it) }
        // an address which the file holds as an export does keeps the login this phone has in it
        result.keys.removeAll { key ->
            isOldSetting(key) && device[key]?.let { forExport(key, it) != it && forExport(key, it) == result[key] } == true
        }
        val damaged = storedList != null && !ServerUtil.isReadableServerList(storedList)
        val passwordless = LinkedHashSet<String>()

        (file[SERVERS] as? String)?.let { text ->
            val theirs = parse(text) as? JsonArray
            // a file without one server which can be read brings none: the servers here stay
            if (theirs == null || theirs.none { isUsable(it) }) {
                result.remove(SERVERS)
                return@let
            }
            val merged = JsonArray()
            theirs.forEach { merged.add(if (it is JsonObject) entry(it, candidates, passwordless) else it) }
            // the entries of this phone which cannot be read, and which no export holds, stay
            val kept = phoneList?.filter { it !is JsonObject && !merged.contains(it) }.orEmpty()
            val same = phoneList != null && merged == JsonArray().apply { phoneList.filter { it !in kept }.forEach { add(it) } }
            result[SERVERS] = if (same) storedList else write(merged.apply { kept.forEach { add(it) } })
        }

        // next to a damaged list the server in use is the one which can still be read: only a new list replaces it
        if (damaged && result[SERVERS] == null) result.remove(ACTIVE)

        (result[ACTIVE] as? String)?.let { text ->
            val theirs = parse(text) as? JsonObject
            if (theirs == null || !isUsable(theirs)) {
                result.remove(ACTIVE)
                return@let
            }
            val inUse = phoneActive?.takeIf { sameServer(it, theirs) && sameConnection(it, theirs) }
            val unnamed = LinkedHashSet<String>()
            val merged = entry(theirs, inUse?.let { listOf(it) } ?: candidates, unnamed)
            result[ACTIVE] = if (merged == phoneActive) storedActive else write(merged)
            if (result[SERVERS] == null) passwordless.addAll(unnamed)
        }
        return Merged(result, passwordless.toList(), damaged && result[SERVERS] != null)
    }

    private fun isUsable(server: JsonElement) =
        server is JsonObject && ServerUtil.isReadableServerList("[$server]")

    /** The entry [theirs] of a file with the login it gets here. Its own sealed login is never taken. */
    private fun entry(theirs: JsonObject, phone: List<JsonObject>, passwordless: MutableSet<String>): JsonObject {
        val result = theirs.deepCopy()
        LOGIN.filterNot { it in PASSWORDS }.forEach { result.remove(it) }
        val mine = match(theirs, phone)?.takeIf { sameConnection(it, theirs) }
        if (mine != null && (hasLogin(mine) && !(isLost(mine) && isComplete(result)) ||
                PASSWORDS.all { text(result, it).isEmpty() })
        ) {
            LOGIN.forEach { result.remove(it) }
            LOGIN.forEach { name -> mine.get(name)?.let { result.add(name, it) } }
        }
        // a login inside an address of this phone, which an export leaves out, stays as it is stored
        if (mine != null) ADDRESSES.forEach { name ->
            address(mine, name)?.takeIf { stripped(name, it) != it }?.let { result.addProperty(name, it) }
        }
        if (text(result, SEALED).isEmpty() && lacksPassword(result)) passwordless.add(text(result, "SERVER_NAME"))
        return result
    }

    /** An address with a user name has no clear password. */
    private fun lacksPassword(server: JsonObject): Boolean {
        val sides = if (text(server, "IS_LOCAL_SERVER_ADDRESS_DIFFERENT").equals("true", true))
            listOf("REMOTE", "LOCAL") else listOf("REMOTE")
        return sides.any {
            text(server, "${it}_SERVER_USERNAME").isNotBlank() && text(server, "${it}_SERVER_PASSWORD").isEmpty()
        }
    }

    /** The file holds a password, and one for every address which has a user name. */
    private fun isComplete(theirs: JsonObject) = PASSWORDS.any { text(theirs, it).isNotEmpty() } && !lacksPassword(theirs)

    /** The login of this phone is sealed and stays unreadable: a passing failure does not count. */
    private fun isLost(mine: JsonObject): Boolean {
        val sealed = text(mine, SEALED)
        if (sealed.isEmpty() || PASSWORDS.any { text(mine, it).isNotEmpty() }) return false
        val bound = "login:" + text(mine, "LOGIN_ID")
        val vault = LoginVaults.get()
        return vault.open(bound, sealed).status != LoginVault.Status.OPENED && vault.isLasting(bound, sealed)
    }

    /** By id and name, then by an id only one has, then the only one connected in the same way. */
    private fun match(theirs: JsonObject, phone: List<JsonObject>): JsonObject? {
        val named = phone.filter { sameServer(it, theirs) }
        if (named.isNotEmpty()) return named.firstOrNull { sameConnection(it, theirs) } ?: named.first()
        val id = text(theirs, "SERVER_UNIQUE_ID")
        return phone.singleOrNull { id.isNotEmpty() && text(it, "SERVER_UNIQUE_ID") == id }
            ?: phone.singleOrNull { sameConnection(it, theirs) }
    }

    private fun sameServer(a: JsonObject, b: JsonObject): Boolean {
        val id = text(a, "SERVER_UNIQUE_ID")
        return id.isNotEmpty() && id == text(b, "SERVER_UNIQUE_ID") && text(a, "SERVER_NAME") == text(b, "SERVER_NAME")
    }

    private fun sameConnection(a: JsonObject, b: JsonObject): Boolean {
        val fields = CONNECTION.all { (name, missing) ->
            val one = text(a, name, missing)
            val other = text(b, name, missing)
            if (missing == "true" || missing == "false") one.equals(other, ignoreCase = true)
            // [b] may hold the address of [a] as an export does. Never strip [b]: "other.host/x@home" would pass as "home"
            else one == other || name in ADDRESSES && stripped(name, one) == other
        }
        if (!fields) return false
        val home = listOf("IS_LOCAL_SERVER_ADDRESS_DIFFERENT", "USE_ONLY_LOCAL")
            .any { text(a, it).equals("true", true) }
        return !home || networks(a) == networks(b)
    }

    private fun networks(server: JsonObject): Set<String> =
        (server.get("LOCAL_SERVER_SSID") as? JsonArray)?.map { it.toString() }?.toSet().orEmpty()

    private fun hasLogin(server: JsonObject) = (PASSWORDS + SEALED).any { text(server, it).isNotEmpty() }

    private fun text(server: JsonObject, name: String, missing: String = ""): String {
        val value = server.get(name) ?: return missing
        return when {
            value.isJsonNull -> missing
            value.isJsonPrimitive -> value.asString
            else -> value.toString()
        }
    }

    private fun parse(text: String): JsonElement? =
        if (text.isBlank()) null else runCatching { JsonParser.parseString(text) }.getOrNull()

    private fun write(element: JsonElement): String = Gson().toJson(element)
}
