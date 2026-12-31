package nl.hnogames.domoticz.utils

import nl.hnogames.domoticz.containers.NotificationInfo

object NotificationHistoryRules {
    /**
     * The cleared history put back beside what arrived since: oldest first, the newest [cap] kept. Nothing is in both,
     * and two which look alike are two pushes: stored dates only go to the second.
     */
    @JvmStatic
    fun merge(cleared: List<NotificationInfo>?, since: List<NotificationInfo>?, cap: Int): List<NotificationInfo> =
        (cleared.orEmpty() + since.orEmpty())
            .sortedBy { it.date }
            .takeLast(cap)
}
