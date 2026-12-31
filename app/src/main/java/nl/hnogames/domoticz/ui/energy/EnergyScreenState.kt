package nl.hnogames.domoticz.ui.energy

/** What the energy screen shows. */
sealed interface EnergyScreenState {
    data object Loading : EnergyScreenState

    /** No device is chosen in the server's energy dashboard settings (or none of them exists). */
    data object NotConfigured : EnergyScreenState

    /** The server has no energy dashboard API. */
    data object Unsupported : EnergyScreenState

    /** [message] is the raw exception text (for the log only); [serverMessage] is the text of a status ERR reply, if it was one. */
    data class Error(val message: String, val serverMessage: String? = null) : EnergyScreenState

    /**
     * [refreshing] is true while a full or day refresh is in flight, [transientError] when the last refresh failed
     * but the data shown is still the previous one. [day] is the day of the balance (null when the server's day is
     * unknown) and [stack] its 5 minute chart, null when the server has none. [unreached] says that a failed request
     * of the last refresh got no answer at all.
     */
    data class Ready(
        val cards: List<EnergyCard>,
        val refreshing: Boolean,
        val transientError: Boolean,
        val day: EnergyDay? = null,
        val stack: EnergyStack? = null,
        val unreached: Boolean = false,
    ) : EnergyScreenState
}

enum class BatteryState { CHARGING, DISCHARGING, IDLE }

enum class BalanceSourceKind { SOLAR, BATTERY, GRID }

enum class WeekKind { ELECTRICITY, SOLAR, GAS, WATER }

/** One part of the stacked "where the house energy came from" bar. */
data class BalancePart(val kind: BalanceSourceKind, val kwh: Double, val text: String)

data class FlowExtra(val slot: Int, val iconName: String, val watts: Double, val text: String)

/** A card of the energy screen; the numbers are already formatted for display. [key] identifies it for DiffUtil. */
sealed interface EnergyCard {
    val key: String

    data class Status(val outsideTemp: String?, val text: String?, val showTime: Boolean) : EnergyCard {
        override val key get() = "status"
    }

    data class Flow(
        val flows: PowerFlows,
        val hasGrid: Boolean,
        val hasSolar: Boolean,
        val hasBattery: Boolean,
        val socPercent: Double?,
        val gridText: String?,
        val solarText: String?,
        val batteryText: String?,
        val houseText: String,
        val extras: List<FlowExtra>,
        val withLines: Boolean,
    ) : EnergyCard {
        override val key get() = "flow"
    }

    data class Grid(
        val usageNow: String,
        val returnNow: String?,
        val todayImport: String?,
        val todayExport: String?,
        val meterImport: String?,
        val meterExport: String?,
    ) : EnergyCard {
        override val key get() = "grid"
    }

    data class Balance(
        val house: String?,
        val selfSufficiencyPercent: Int?,
        val parts: List<BalancePart>,
        val estimated: Boolean,
        /** False when another day than today is shown: the title is then not "House today". */
        val forToday: Boolean = true,
    ) : EnergyCard {
        override val key get() = "balance"
    }

    data class Solar(val now: String?, val today: String?) : EnergyCard {
        override val key get() = "solar"
    }

    data class Battery(
        val state: BatteryState,
        val power: String?,
        val socPercent: Int?,
        val todayIn: String?,
        val todayOut: String?,
    ) : EnergyCard {
        override val key get() = "battery"
    }

    data class Gas(val today: String?, val total: String?) : EnergyCard {
        override val key get() = "gas"
    }

    data class Water(val today: String?, val total: String?) : EnergyCard {
        override val key get() = "water"
    }

    data class Extra(val slot: Int, val iconName: String, val value: String, val subtitle: String?) : EnergyCard {
        override val key get() = "extra$slot"
    }

    /** The day navigation and the chart of the shown day; [stack] is null when the server sent no chart for it. */
    data class DayChart(val day: EnergyDay, val stack: EnergyStack?) : EnergyCard {
        override val key get() = "day"
    }

    /**
     * The last 7 days of the meter [idx] as bars, in [unit]; [data] is null while the graph is loading.
     * See [EnergyWeek.apply]: a meter without usable week data has no card.
     */
    data class Week(val kind: WeekKind, val idx: Int, val unit: WeekUnit, val data: WeekData? = null) : EnergyCard {
        override val key get() = "week${kind.name}"
    }
}
