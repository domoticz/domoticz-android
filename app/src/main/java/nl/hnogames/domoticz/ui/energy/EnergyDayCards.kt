package nl.hnogames.domoticz.ui.energy

/** Puts the day card (navigation and chart) into the cards of the screen. */
object EnergyDayCards {
    /**
     * [EnergyCard.DayChart] right after the balance card, or after the last of status, flow and grid when there is none.
     * Without a [day] (the server's today is not known yet) there is no day card. The balance title follows the day.
     */
    @JvmStatic
    fun insert(cards: List<EnergyCard>, day: EnergyDay?, stack: EnergyStack?): List<EnergyCard> {
        if (day == null) return cards
        val marked = cards.map { if (it is EnergyCard.Balance) it.copy(forToday = day.isToday) else it }
        val at = marked.indexOfFirst { it is EnergyCard.Balance }.takeIf { it >= 0 }
            ?: marked.indexOfLast { it is EnergyCard.Status || it is EnergyCard.Flow || it is EnergyCard.Grid }
        val out = ArrayList(marked)
        out.add(at + 1, EnergyCard.DayChart(day, stack))
        return out
    }
}
