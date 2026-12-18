package nl.hnogames.domoticz.ui.graph

import nl.hnogames.domoticz.ui.device.detail.GraphRange

/**
 * The text pieces of the screen reader description, from string resources on Android (so they are translated) and from
 * plain strings in tests. The pieces get values that [SummaryFormat] already formatted.
 */
interface SummaryTexts {
    /** The name of the series [id] (see [SeriesMapper]), "Temperature". */
    fun seriesName(id: String): String

    /** The name of [range], "day". */
    fun rangeName(range: GraphRange): String

    /** "Temperature, day" */
    fun header(name: String, range: String): String

    /** "Temperature, day: minimum ..." */
    fun sentence(header: String, body: String): String

    /** "minimum 18.2 °C at 04:10" */
    fun minimum(value: String, time: String): String

    /** "maximum 23.1 °C at 15:30" */
    fun maximum(value: String, time: String): String

    /** "average 20.4 °C" */
    fun average(value: String): String

    /** "latest 21.0 °C" */
    fun latest(value: String): String

    /** "total 12.5 mm" */
    fun total(value: String): String

    /** "Temperature, day: no data" */
    fun noData(header: String): String

    /** The parts of one sentence, ", " between them. */
    fun joinParts(parts: List<String>): String

    /** The sentences of several series, ". " between them. */
    fun joinSentences(parts: List<String>): String

    /** "Temperature, week, comparing 3 devices" */
    fun compareHeader(metric: String, range: String, devices: Int): String

    /** "Kitchen: minimum 18.0 °C, maximum 23.0 °C, latest 21.0 °C", the values formatted. */
    fun compareDevice(name: String, minimum: String, maximum: String, latest: String): String
}

/** How numbers and times are written in the description: with the user's locale, units and 12/24 hour setting. */
interface SummaryFormat {
    fun value(v: Double, unit: String): String

    /** The time of a point on the axis of [range]: a clock time for the day range, a date for the longer ones. Must format in UTC: the times are server time read as UTC. */
    fun time(t: Long, range: GraphRange): String
}

/** The text for TalkBack of a chart, from [ChartStats]. No Android types. */
object ChartSummary {
    /**
     * "Temperature, day: minimum 18.2 °C at 04:10, maximum 23.1 °C at 15:30, average 20.4 °C, latest 21.0 °C" for [s]; a
     * total comes last when the series has one in [range]. Only the points in [from]..[to] count (a zoomed chart).
     * [name] is the name of the series; the default is [SummaryTexts.seriesName] of its id.
     */
    @JvmStatic
    @JvmOverloads
    fun series(
        s: ChartSeries, range: GraphRange, texts: SummaryTexts, format: SummaryFormat,
        from: Long = Long.MIN_VALUE, to: Long = Long.MAX_VALUE, name: String = texts.seriesName(s.id)
    ): String {
        val header = texts.header(name, texts.rangeName(range))
        val st = ChartStats.of(s, range, from, to) ?: return texts.noData(header)
        val parts = ArrayList<String>(5)
        parts.add(texts.minimum(format.value(st.min, s.unit), format.time(st.minT, range)))
        parts.add(texts.maximum(format.value(st.max, s.unit), format.time(st.maxT, range)))
        parts.add(texts.average(format.value(st.avg, s.unit)))
        parts.add(texts.latest(format.value(st.last, s.unit)))
        st.total?.let { parts.add(texts.total(format.value(it, s.unit))) }
        return texts.sentence(header, texts.joinParts(parts))
    }

    /** The descriptions of all of [shown] (the series that are drawn), one sentence each. */
    @JvmStatic
    @JvmOverloads
    fun all(
        shown: List<ChartSeries>, range: GraphRange, texts: SummaryTexts, format: SummaryFormat,
        from: Long = Long.MIN_VALUE, to: Long = Long.MAX_VALUE
    ): String = texts.joinSentences(shown.map { series(it, range, texts, format, from, to) })

    /** The compare mode: "Temperature, week, comparing 2 devices: Kitchen: ... . Hall: ..."; a device without points in the window is left out. */
    @JvmStatic
    @JvmOverloads
    fun compare(
        set: CompareSet, range: GraphRange, texts: SummaryTexts, format: SummaryFormat,
        from: Long = Long.MIN_VALUE, to: Long = Long.MAX_VALUE
    ): String {
        val parts = ArrayList<String>(set.lines.size)
        for (l in set.lines) {
            val st = ChartStats.of(l.series, range, from, to) ?: continue
            parts.add(
                texts.compareDevice(
                    l.name, format.value(st.min, l.series.unit), format.value(st.max, l.series.unit), format.value(st.last, l.series.unit)
                )
            )
        }
        val header = texts.compareHeader(texts.seriesName(set.metric.seriesId), texts.rangeName(range), parts.size)
        return if (parts.isEmpty()) texts.noData(header) else texts.sentence(header, texts.joinSentences(parts))
    }
}
