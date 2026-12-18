package nl.hnogames.domoticz.ui.graph

import nl.hnogames.domoticz.ui.device.spark.RawPoint
import org.json.JSONObject
import java.time.LocalDateTime
import java.time.ZoneOffset

/** Test helpers: the graph responses in src/test/resources/graph as the rows [nl.hnogames.domoticz.ui.device.detail.DomoticzGraphFetcher] makes. */
object GraphFixtures {
    fun rows(name: String): List<RawPoint> {
        val text = GraphFixtures::class.java.getResourceAsStream("/graph/$name")!!.bufferedReader().readText()
        val arr = JSONObject(text).getJSONArray("result")
        return (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            val fields = HashMap<String, String?>()
            for (k in o.keys()) fields[k] = if (o.isNull(k)) null else o.optString(k)
            RawPoint(fields["d"], fields)
        }
    }

    fun row(date: String?, vararg f: Pair<String, String>) = RawPoint(date, mapOf("d" to date) + f.toMap())

    /** Epoch millis of a UTC wall time, computed with java.time (not with the code under test). */
    fun utc(y: Int, mo: Int, d: Int, h: Int = 0, mi: Int = 0): Long =
        LocalDateTime.of(y, mo, d, h, mi).toInstant(ZoneOffset.UTC).toEpochMilli()
}
