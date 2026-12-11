package nl.hnogames.domoticz.ui.device.spark

/** The numbers of the sparkline as a tile background (see [SparklineView.setBackgroundMode]); no Android types. */
object SparkBackground {
    /** The line is 1.5dp. */
    const val STROKE_DP = 1.5f

    /** Line at about 40% alpha (of 255). */
    const val ALPHA_LINE = 102

    /** Area at about 10% alpha (of 255). */
    const val ALPHA_AREA = 26

    /** The chart takes the bottom 55% of the tile. */
    const val HEIGHT_FRACTION = 0.55f

    const val FADE_MS = 150L

    /** Top of the chart band in a view of [height]. */
    @JvmStatic
    fun bandTop(height: Float): Float = height * (1f - HEIGHT_FRACTION)

    /** A series that arrives where there was none fades in, unless the user switched animations off. */
    @JvmStatic
    fun shouldFade(hadSeries: Boolean, hasSeries: Boolean, animatorsEnabled: Boolean): Boolean =
        !hadSeries && hasSeries && animatorsEnabled

    /** [color] with the alpha 0..255 [alpha] instead of its own. */
    @JvmStatic
    fun withAlpha(color: Int, alpha: Int): Int = (color and 0x00FFFFFF) or (alpha.coerceIn(0, 255) shl 24)

    /** The card description with the trend text of the sparkline appended, when there is one. */
    @JvmStatic
    fun describe(base: CharSequence?, trend: CharSequence?): CharSequence? =
        if (base == null || trend.isNullOrEmpty()) base else "$base, $trend"
}
