package nl.hnogames.domoticz.ui.triggers

import com.google.gson.Gson

/** Pure remove and undo on a list of stored entries. */
object TriggerListEdit {
    private val gson = Gson()

    /** [list] without the removed entry; [dto] is the removed entry (null when [key] is not in the list) and [index] where it was (-1 then).
     * [copies] is how many entries equal to [dto] the list held before the removal, [dto] itself included.
     */
    data class Removal<T>(val list: List<T>, val dto: T?, val index: Int, val copies: Int = 1)

    fun <T : Any> remove(list: List<T>, key: TriggerKey, access: TriggerAccess<T>): Removal<T> {
        val i = access.indexOf(list, key)
        if (i < 0) return Removal(list, null, -1)
        val dto = list[i]
        return Removal(list.filterIndexed { n, _ -> n != i }, dto, i, list.count { it === dto || sameEntry(it, dto) })
    }

    /**
     * Puts [dto] back at [index] (clamped to the list). Does nothing when the entry is already there, so a second undo
     * never duplicates it. Entries count as the same when they are the same object or serialize to the same JSON.
     * [copies] is [Removal.copies]: with byte-identical entries the entry is only "already there" once the list holds
     * that many of them again, so undoing the removal of one of two identical entries does not lose it.
     */
    fun <T : Any> restore(list: List<T>, dto: T, index: Int, copies: Int = 1, same: (T, T) -> Boolean = ::sameEntry): List<T> {
        if (list.count { it === dto || same(it, dto) } >= copies.coerceAtLeast(1)) return list
        val at = index.coerceIn(0, list.size)
        return list.toMutableList().also { it.add(at, dto) }
    }

    private fun <T : Any> sameEntry(a: T, b: T): Boolean = gson.toJson(a) == gson.toJson(b)
}
