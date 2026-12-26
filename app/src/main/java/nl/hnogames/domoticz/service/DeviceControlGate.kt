package nl.hnogames.domoticz.service

import nl.hnogames.domoticz.billing.EntitlementRepository

/**
 * Whether a tapped device control is refused: only when premium has ended. A first start which the store has not
 * answered yet is not that.
 */
object DeviceControlGate {
    @JvmStatic
    fun refuses(): Boolean = EntitlementRepository.isPaused()
}
