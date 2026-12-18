package nl.hnogames.domoticz.preference

/** Pure helpers that map the stored value set of a multi-select preference to the checked entries of a dialog and back. */
object PrefChoice {
    /** Indices of [entryValues] that are in [values], ascending. */
    @JvmStatic
    fun checkedIndices(values: Set<String>?, entryValues: List<String>): IntArray =
        entryValues.indices.filter { values?.contains(entryValues[it]) == true }.toIntArray()

    /**
     * The new stored set for the checked [indices] of [entryValues]. Stored values that are not entries (a notification that is no longer in
     * the list) stay, as with the stock dialog, so nothing is dropped behind the user's back. A HashSet: a listener casts to it.
     */
    @JvmStatic
    fun merge(current: Set<String>?, entryValues: List<String>, indices: IntArray): HashSet<String> {
        val result = HashSet<String>()
        current?.filterTo(result) { it !in entryValues }
        indices.forEach { if (it in entryValues.indices) result.add(entryValues[it]) }
        return result
    }
}
