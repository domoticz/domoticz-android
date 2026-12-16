package nl.hnogames.domoticz.ui.energy

import kotlin.math.abs
import kotlin.math.roundToInt

/** Decides which cards the energy screen shows and formats their numbers. A card whose device is missing is left out. */
object EnergyScreenBuilder {
    /** Below this many watts a battery is idle. */
    private const val IDLE_W = 5.0
    private const val FULL_SOC = 99.9

    fun build(
        setup: EnergySetup,
        readings: EnergyReadings,
        balance: TodayBalance?,
        format: EnergyFormat,
    ): List<EnergyCard> {
        if (setup.isEmpty) return emptyList()
        val cards = ArrayList<EnergyCard>()

        status(setup, readings, format)?.let(cards::add)
        flow(setup, readings, format)?.let(cards::add)
        grid(readings, format)?.let(cards::add)
        balance?.let { balanceCard(it, format) }?.let(cards::add)
        readings.solar?.let { s ->
            cards.add(EnergyCard.Solar(s.watts?.let(format::power), s.todayKwh?.let(format::kwh)))
        }
        readings.battery?.let { cards.add(battery(it, format)) }
        readings.gas?.let { g -> cards.add(EnergyCard.Gas(g.today?.let { gas(it, format) }, g.total?.let { gas(it, format) })) }
        readings.water?.let { w -> cards.add(EnergyCard.Water(w.today?.let(format::water), w.total?.let(format::water))) }
        readings.extras.sortedBy { it.slot }.forEach {
            cards.add(EnergyCard.Extra(it.slot, it.iconName, it.value, it.subtitle))
        }
        weeks(setup, readings, cards)
        return cards
    }

    /** One week card per configured meter whose device exists: electricity (P1), gas and water; Domoticz graphs counters in kWh or m3. */
    private fun weeks(setup: EnergySetup, r: EnergyReadings, cards: MutableList<EnergyCard>) {
        setup.p1?.takeIf { r.grid != null }?.let { cards.add(EnergyCard.Week(WeekKind.ELECTRICITY, it, WeekUnit.KWH)) }
        setup.gas?.takeIf { r.gas != null }?.let { id ->
            val kwh = r.gas?.today?.unit == EnergyUnit.KWH || r.gas?.total?.unit == EnergyUnit.KWH
            cards.add(EnergyCard.Week(WeekKind.GAS, id, if (kwh) WeekUnit.KWH else WeekUnit.M3))
        }
        setup.water?.takeIf { r.water != null }?.let { id ->
            cards.add(EnergyCard.Week(WeekKind.WATER, id, if (setup.convertWaterM3ToLiter) WeekUnit.LITER else WeekUnit.M3))
        }
    }

    private fun status(setup: EnergySetup, r: EnergyReadings, format: EnergyFormat): EnergyCard.Status? {
        val temp = if (setup.displayOutsideTemp) r.outsideTempC?.let(format::celsius) else null
        val text = r.text?.takeIf { it.isNotBlank() }
        if (temp == null && text == null && !setup.displayTime) return null
        return EnergyCard.Status(temp, text, setup.displayTime)
    }

    private fun flow(setup: EnergySetup, r: EnergyReadings, format: EnergyFormat): EnergyCard.Flow? {
        val grid = r.grid
        val solar = r.solar
        val battery = r.battery
        if (grid == null && solar == null && battery == null) return null
        val gridNet = grid?.let { (it.importW ?: 0.0) - (it.exportW ?: 0.0) }
        val extras = r.extras.filter { it.watts != null }
        val flows = PowerFlow.compute(gridNet, solar?.watts, battery?.watts, battery?.socPercent, extras.map { it.watts })
        return EnergyCard.Flow(
            flows = flows,
            hasGrid = grid != null,
            hasSolar = solar != null,
            hasBattery = battery != null,
            socPercent = battery?.socPercent,
            gridText = gridNet?.let { format.power(abs(it)) },
            solarText = solar?.let { format.power(flows.solarToHouse + flows.solarToGrid + flows.solarToBattery) },
            batteryText = battery?.watts?.let { format.power(abs(it)) },
            houseText = format.power(flows.houseW),
            extras = extras.mapIndexed { i, e -> FlowExtra(e.slot, e.iconName, flows.extraW[i], format.power(flows.extraW[i])) },
            withLines = setup.displayFlowWithLines,
        )
    }

    private fun grid(r: EnergyReadings, format: EnergyFormat): EnergyCard.Grid? {
        val g = r.grid ?: return null
        return EnergyCard.Grid(
            usageNow = g.importW?.let(format::power) ?: format.power(Double.NaN),
            returnNow = if (g.isP1) g.exportW?.let(format::power) else null,
            todayImport = g.todayImportKwh?.let(format::kwh),
            todayExport = g.todayExportKwh?.let(format::kwh),
            meterImport = g.meterImportKwh?.let(format::kwh),
            meterExport = g.meterExportKwh?.let(format::kwh),
        )
    }

    private fun balanceCard(b: TodayBalance, format: EnergyFormat): EnergyCard.Balance? {
        val house = b.houseKwh ?: return null
        val parts = listOf(
            BalanceSourceKind.SOLAR to b.fromSolarKwh,
            BalanceSourceKind.BATTERY to b.fromBatteryKwh,
            BalanceSourceKind.GRID to b.fromGridKwh,
        ).mapNotNull { (k, v) -> if (v != null && v > 0.0) BalancePart(k, v, format.kwh(v)) else null }
        return EnergyCard.Balance(
            house = format.kwh(house),
            selfSufficiencyPercent = b.selfSufficiency?.let { (it * 100.0).roundToInt().coerceIn(0, 100) },
            parts = parts,
            estimated = b.estimated,
        )
    }

    private fun battery(b: BatteryReading, format: EnergyFormat): EnergyCard.Battery {
        val w = b.watts
        val full = b.socPercent != null && b.socPercent >= FULL_SOC
        val state = when {
            w == null || abs(w) < IDLE_W -> BatteryState.IDLE
            w > 0 -> if (full) BatteryState.IDLE else BatteryState.CHARGING
            else -> BatteryState.DISCHARGING
        }
        return EnergyCard.Battery(
            state = state,
            power = w?.let { format.power(abs(it)) },
            socPercent = b.socPercent?.roundToInt()?.coerceIn(0, 100),
            todayIn = b.todayInKwh?.let(format::kwh),
            todayOut = b.todayOutKwh?.let(format::kwh),
        )
    }

    private fun gas(q: Quantity, format: EnergyFormat): String =
        if (q.unit == EnergyUnit.KWH) format.kwh(q.value) else format.gas(q.value)
}
