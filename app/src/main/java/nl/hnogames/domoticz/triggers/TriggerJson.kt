package nl.hnogames.domoticz.triggers

import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import java.lang.reflect.Modifier

/**
 * Tolerant JSON handling for the stored trigger lists. Nothing here throws on bad input and nothing
 * here writes anything: a list that cannot be read is reported as [Parsed.Invalid] so callers never
 * save an empty replacement over it.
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

    /**
     * Serialize [items]; fields present in the previously stored JSON that the DTO does not know
     * (written by a newer version) are copied over, matched by the kind's id field.
     * [carried] are raw entries that are no longer in [previousRaw] but whose unknown fields must survive anyway
     * (an entry that was deleted and is put back by undo); they are used after the entries of [previousRaw].
     */
    fun <T : Any> serialize(gson: Gson, items: List<T>, previousRaw: String?, kind: TriggerKind, carried: List<JsonObject> = emptyList()): String {
        val known = knownFields(kind.dtoClass)
        val leftovers = HashMap<String, ArrayDeque<JsonObject>>()
        val raws = ArrayList<JsonObject>()
        parseArray(previousRaw)?.forEach { e -> if (e != null && e.isJsonObject) raws.add(e.asJsonObject) }
        raws.addAll(carried)
        for (obj in raws) {
            val extra = JsonObject()
            for ((k, v) in obj.entrySet()) if (k !in known) extra.add(k, v)
            // queued even when empty: of entries with the same id, each keeps its own place
            val id = idOf(obj, kind)
            if (id != null) leftovers.getOrPut(id) { ArrayDeque() }.addLast(extra)
        }
        val out = JsonArray()
        for (item in items) {
            val tree = gson.toJsonTree(item)
            if (tree.isJsonObject) {
                val obj = tree.asJsonObject
                val id = idOf(obj, kind)
                val extra = if (id != null) leftovers[id]?.removeFirstOrNull() else null
                if (extra != null) for ((k, v) in extra.entrySet()) if (!obj.has(k)) obj.add(k, v)
            }
            out.add(tree)
        }
        return gson.toJson(out)
    }

    private fun idOf(obj: JsonObject, kind: TriggerKind): String? {
        val v = obj.get(kind.idField) ?: return null
        return if (v.isJsonNull) null else v.toString()
    }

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
