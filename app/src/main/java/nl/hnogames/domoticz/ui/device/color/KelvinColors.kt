package nl.hnogames.domoticz.ui.device.color

/** The colours of the kelvin track: 0 is cool (bluish), 50 white, 100 warm (amber). */
object KelvinColors {
    const val MAX = 100
    private const val COOL = 0xFFCFDBFF.toInt()
    private const val WHITE = 0xFFFFFFFF.toInt()
    private const val WARM = 0xFFFFC48A.toInt()

    /** The opaque ARGB colour of kelvin value [k] (clamped to 0..100). */
    fun at(k: Int): Int {
        val v = k.coerceIn(0, MAX)
        val half = MAX / 2
        return if (v <= half) mix(COOL, WHITE, v / half.toFloat()) else mix(WHITE, WARM, (v - half) / half.toFloat())
    }

    private fun mix(a: Int, b: Int, t: Float): Int {
        fun ch(shift: Int): Int {
            val x = (a shr shift) and 0xFF
            val y = (b shr shift) and 0xFF
            return Math.round(x + (y - x) * t)
        }
        return (0xFF shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }
}
