package nl.hnogames.domoticz.ui.device.color

import android.content.Context
import nl.hnogames.domoticz.helpers.StaticHelper
import kotlin.math.abs

/**
 * The colours a user set recently, newest first, as pure functions on a list. Two RGB colours within [TOLERANCE] per
 * channel (compared opaque; [ColorCommands.WHITE] is RGB white) are one colour, and the newer replaces the older; two
 * kelvin values are one when within [KELVIN_TOLERANCE]. Stored as text such as `r:FF8800,k:40`.
 */
object RecentColors {
    const val MAX = 6
    private const val TOLERANCE = 8
    private const val KELVIN_TOLERANCE = 3
    private const val OPAQUE = 0xFF000000.toInt()

    fun add(list: List<ColorValue>, v: ColorValue): List<ColorValue> {
        val value = normalize(v)
        return (listOf(value) + list.filterNot { same(normalize(it), value) }).take(MAX)
    }

    fun encode(list: List<ColorValue>): String = list.joinToString(",") {
        when (it) {
            is ColorValue.Rgb -> "r:" + "%06X".format(it.argb and 0xFFFFFF)
            is ColorValue.Kelvin -> "k:" + it.value
        }
    }

    /** Reads what [encode] wrote; an entry that does not parse is skipped, null or garbage gives an empty list. */
    fun decode(s: String?): List<ColorValue> {
        if (s.isNullOrBlank()) return emptyList()
        return s.split(',').mapNotNull { part ->
            val kind = part.substringBefore(':', "")
            val body = part.substringAfter(':', "")
            when (kind) {
                "r" -> if (body.length == 6 && body.all(::isHex)) body.toInt(16).let { ColorValue.Rgb(OPAQUE or it) } else null
                "k" -> body.toIntOrNull()?.takeIf { it in 0..KelvinColors.MAX && body.all(Char::isDigit) }?.let { ColorValue.Kelvin(it) }
                else -> null
            }
        }.take(MAX)
    }

    /** The values a light of [mode] can take: colours for a palette, temperatures for a kelvin slider. */
    fun forMode(list: List<ColorValue>, mode: ColorLightMode): List<ColorValue> = list.filter {
        when (it) {
            is ColorValue.Rgb -> mode.hasPalette
            is ColorValue.Kelvin -> mode.hasKelvin
        }
    }

    /** True when [a] and [b] are one colour for the recents (the same rules as [add]); used to mark the chip of the current colour. */
    fun matches(a: ColorValue, b: ColorValue): Boolean = same(normalize(a), normalize(b))

    private fun isHex(c: Char) = c in '0'..'9' || c in 'a'..'f' || c in 'A'..'F'

    private fun normalize(v: ColorValue): ColorValue = if (v is ColorValue.Rgb) ColorValue.Rgb(v.argb or OPAQUE) else v

    private fun same(a: ColorValue, b: ColorValue): Boolean = when {
        a is ColorValue.Rgb && b is ColorValue.Rgb ->
            abs(ColorCommands.red(a.argb) - ColorCommands.red(b.argb)) <= TOLERANCE &&
                abs(ColorCommands.green(a.argb) - ColorCommands.green(b.argb)) <= TOLERANCE &&
                abs(ColorCommands.blue(a.argb) - ColorCommands.blue(b.argb)) <= TOLERANCE
        a is ColorValue.Kelvin && b is ColorValue.Kelvin -> abs(a.value - b.value) <= KELVIN_TOLERANCE
        else -> false
    }
}

/** Where [RecentColorStore] keeps its text: a tiny key/value seam so the store is tested without Android. */
interface KeyValue {
    fun get(key: String): String?
    fun put(key: String, value: String)
}

/**
 * The recent colours of the active server, shared by all its lamps (the caller filters by lamp type with
 * [RecentColors.forMode]). Without a server key (no active server) nothing is read or stored.
 */
class RecentColorStore(internal val kv: KeyValue, private val serverKey: () -> String?) {
    private fun key(): String? = serverKey()?.takeIf { it.isNotEmpty() }?.let { "recent_$it" }

    fun list(): List<ColorValue> = key()?.let { RecentColors.decode(kv.get(it)) } ?: emptyList()

    fun add(v: ColorValue) {
        val key = key() ?: return
        kv.put(key, RecentColors.encode(RecentColors.add(RecentColors.decode(kv.get(key)), v)))
    }

    companion object {
        private const val PREFS = "color_recents"

        /** The store of a server fixed now (the one a command was sent to), whatever is active when the answer comes. */
        fun of(context: Context, server: String): RecentColorStore = RecentColorStore(of(context).kv) { server }

        fun of(context: Context): RecentColorStore {
            val app = context.applicationContext
            val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val kv = object : KeyValue {
                override fun get(key: String): String? = prefs.getString(key, null)

                override fun put(key: String, value: String) {
                    prefs.edit().putString(key, value).apply()
                }
            }
            return RecentColorStore(kv) {
                runCatching { StaticHelper.getServerUtil(app).activeServer.serverUniqueId }.getOrNull()
            }
        }
    }
}
