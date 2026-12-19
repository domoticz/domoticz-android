package nl.hnogames.domoticz.service

/** When [WifiReceiverManager] queues its next run. */
object WifiRescheduleRule {
    /** Only while the work is not being stopped and the Wi-Fi triggers are still on. */
    @JvmStatic
    fun shouldReschedule(stopped: Boolean, wifiEnabled: Boolean): Boolean = !stopped && wifiEnabled
}
