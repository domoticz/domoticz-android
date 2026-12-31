package nl.hnogames.domoticz.utils

import nl.hnogames.domoticz.containers.NotificationInfo

object NotificationHistoryRules {
    /** The cleared history put back beside what arrived since: each once, oldest first, the newest [cap] kept. */
    @JvmStatic
    fun merge(cleared: List<NotificationInfo>?, since: List<NotificationInfo>?, cap: Int): List<NotificationInfo> =
        (since.orEmpty() + cleared.orEmpty())
            .distinctBy { listOf(it.date, it.title, it.text) }
            .sortedBy { it.date }
            .takeLast(cap)
}
