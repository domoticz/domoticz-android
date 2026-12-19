package nl.hnogames.domoticz.ui.triggers

import com.google.gson.Gson

/** Pure remove and undo on a list of stored entries. */
object TriggerListEdit {
    private val gson = Gson()

    /** [list] without the removed entry; [dto] is the removed entry (null when [key] is not in the list) and [index] where it was (-1 then). */
    data class Removal<T>(val list: List<T>, val dto: T?, val index: Int)

    fun <T : Any> remove(list: List<T>, key: TriggerKey, access: TriggerAccess<T>): Removal<T> {
        val i = access.indexOf(list, key)
        if (i < 0) return Removal(list, null, -1)
        return Removal(list.filterIndexed { n, _ -> n != i }, list[i], i)
    }

    /**
     * Puts [dto] back at [index] (clamped to the list). Does nothing when the entry is already there, so a second undo
     * never duplicates it. Entries count as the same when they are the same object or serialize to the same JSON.
     */
    fun <T : Any> restore(list: List<T>, dto: T, index: Int, same: (T, T) -> Boolean = ::sameEntry): List<T> {
        if (list.any { it === dto || same(it, dto) }) return list
        val at = index.coerceIn(0, list.size)
        return list.toMutableList().also { it.add(at, dto) }
    }

    private fun <T : Any> sameEntry(a: T, b: T): Boolean = gson.toJson(a) == gson.toJson(b)
}
