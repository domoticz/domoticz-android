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

    /** "06:00–08:00" */
    fun span(from: String, to: String): String = "$from–$to"

    /** "06:00–08:00, 19.1 to 19.8 °C" */
    fun segment(span: String, body: String): String = "$span, $body"

    /** "19.1 to 19.8 °C" */
    fun lowHigh(low: String, high: String): String = "$low to $high"

    /** "Temperature: 19.1 °C", one series in a segment or at a scrub position. */
    fun seriesValue(name: String, value: String): String = "$name: $value"

    /** A segment in which no series has a point. */
    fun noValues(): String = "no data"
}

/** One time segment of a chart for a screen reader: [from]..[to] and its [text]. */
class ChartSegment(val from: Long, val to: Long, val text: String)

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

    /**
     * [count] equal time segments of [from]..[to] for a screen reader, each with the range of the values of every series of
     * [shown] in it: "06:00–08:00, 19.1 to 19.8 °C" for one series, "..., Temperature: 19.1 to 19.8 °C, Humidity: 40 to 45 %" for
     * several. Empty for no series. Cheap enough for a lazy call: a binary search per series and segment edge.
     */
    @JvmStatic
    @JvmOverloads
    fun segments(
        shown: List<ChartSeries>, range: GraphRange, texts: SummaryTexts, format: SummaryFormat,
        from: Long, to: Long, count: Int = ScrubMath.SEGMENTS
    ): List<ChartSegment> {
        if (shown.isEmpty()) return emptyList()
        val b = ScrubMath.segmentBounds(from, to, count)
        val out = ArrayList<ChartSegment>(b.size - 1)
        for (i in 0 until b.size - 1) {
            val last = i == b.size - 2
            val parts = ArrayList<String>(shown.size)
            for (s in shown) {
                val a = ChartHit.lowerBound(s.t, b[i])
                val e = if (last) ChartHit.upperBound(s.t, b[i + 1]) else ChartHit.lowerBound(s.t, b[i + 1])
                var mn = Double.POSITIVE_INFINITY
                var mx = Double.NEGATIVE_INFINITY
                for (k in a until e) {
                    val v = s.v[k]
                    if (!v.isFinite()) continue
                    if (v < mn) mn = v
                    if (v > mx) mx = v
                }
                if (mn > mx) continue
                val low = format.value(mn, "")
                val high = format.value(mx, s.unit)
                val body = if (mn == mx) format.value(mx, s.unit) else texts.lowHigh(low, high)
                parts.add(if (shown.size == 1) body else texts.seriesValue(texts.seriesName(s.id), body))
            }
            val span = texts.span(format.time(b[i], range), format.time(b[i + 1], range))
            out.add(ChartSegment(b[i], b[i + 1], texts.segment(span, if (parts.isEmpty()) texts.noValues() else texts.joinParts(parts))))
        }
        return out
    }

    /** "06:00, Temperature: 19.1 °C, Humidity: 40 %" for a scrub at [t] with the matched [items] of [shown]: what a screen reader announces. */
    @JvmStatic
    fun scrub(
        t: Long, items: List<HitItem>, shown: List<ChartSeries>, range: GraphRange, texts: SummaryTexts, format: SummaryFormat
    ): String {
        val parts = ArrayList<String>(items.size + 1)
        parts.add(format.time(t, range))
        for (it in items) {
            val unit = shown.firstOrNull { s -> s.id == it.id }?.unit ?: ""
            parts.add(texts.seriesValue(texts.seriesName(it.id), format.value(it.v, unit)))
        }
        return texts.joinParts(parts)
    }
}
