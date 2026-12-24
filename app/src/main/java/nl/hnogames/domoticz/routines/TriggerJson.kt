package nl.hnogames.domoticz.routines

import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import java.lang.reflect.Modifier

/**
 * Tolerant JSON handling for the stored trigger lists. Nothing here throws on bad input and nothing
 * here writes anything: a list that cannot be read is reported as [Parsed.Invalid].
 */
object TriggerJson {
    sealed class Parsed<out T> {
        /** Key absent. */
        object Missing : Parsed<Nothing>()

        /** Present but unusable ("null", empty, bad JSON, wrong shape, an entry that does not map to the DTO). */
        object Invalid : Parsed<Nothing>()

        data class Ok<T>(val items: List<T>) : Parsed<T>()
    }

    fun <T> parse(gson: Gson, raw: String?, dto: Class<T>): Parsed<T> {
        if (raw == null) return Parsed.Missing
        val array = parseArray(raw) ?: return Parsed.Invalid
        val items = ArrayList<T>(array.size())
        for (element in array) {
            if (element == null || element.isJsonNull) continue
            if (!element.isJsonObject) return Parsed.Invalid
            val item = try {
                gson.fromJson(element, dto)
            } catch (e: Exception) {
                return Parsed.Invalid
            } ?: return Parsed.Invalid
            items.add(item)
        }
        return Parsed.Ok(items)
    }

    /** The raw string as a JSON array, or null when it is not one. */
    fun parseArray(raw: String?): JsonArray? {
        if (raw == null) return null
        return try {
            val element: JsonElement = com.google.gson.JsonParser.parseString(raw)
            if (element.isJsonArray) element.asJsonArray else null
        } catch (e: Exception) {
            null
        }
    }

    /** A single (non-list) JSON object, e.g. the stored last wifi connection. Null when unusable. */
    fun <T> parseObject(gson: Gson, raw: String?, dto: Class<T>): T? {
        if (raw == null) return null
        return try {
            val element = com.google.gson.JsonParser.parseString(raw)
            if (!element.isJsonObject) null else gson.fromJson(element, dto)
        } catch (e: Exception) {
            null
        }
    }

    /** The names of the fields an entry of [cls] is stored with. */
    internal fun knownFields(cls: Class<*>): Set<String> {
        val names = HashSet<String>()
        var c: Class<*>? = cls
        while (c != null && c != Any::class.java) {
            for (f in c.declaredFields)
                if (!Modifier.isStatic(f.modifiers) && !Modifier.isTransient(f.modifiers)) names.add(f.name)
            c = c.superclass
        }
        return names
    }
}
