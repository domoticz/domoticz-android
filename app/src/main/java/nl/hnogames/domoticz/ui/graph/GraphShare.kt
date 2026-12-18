package nl.hnogames.domoticz.ui.graph

import kotlin.math.ceil

/** The pure parts of sharing a graph as an image: the file name, the sizes and the legend rows. No Android types. */
object GraphShare {
    /** The folder of the shared images in the cache dir (see res/xml/file_paths.xml). */
    const val DIR = "graph_images"

    /** The longest side of the image, in pixels. */
    const val MAX_SIDE = 2048

    /** The chart is at least this high compared to its width, so a chart in a wide, low view still shares as a normal picture. */
    private const val MIN_ASPECT = 9f / 16f
    private const val MAX_NAME = 32

    /**
     * The file name of the image of device [idx] in the range [rangeKey] (a range name or a custom period text): `graph_<idx>_<range>.png`,
     * the range reduced to lower case letters, digits and dashes, so it is a safe file name; `graph_<idx>.png` without a usable range.
     */
    @JvmStatic
    fun fileName(idx: Int, rangeKey: String?): String {
        val safe = safe(rangeKey)
        return if (safe.isEmpty()) "graph_$idx.png" else "graph_${idx}_$safe.png"
    }

    /** The file name of the image of a compare view in [rangeKey]: `graph_compare_<range>.png`, `graph_compare.png` without a usable range. */
    @JvmStatic
    fun compareFileName(rangeKey: String?): String {
        val safe = safe(rangeKey)
        return if (safe.isEmpty()) "graph_compare.png" else "graph_compare_$safe.png"
    }

    private fun safe(rangeKey: String?): String =
        rangeKey.orEmpty().lowercase().map { if (it in 'a'..'z' || it in '0'..'9') it else '-' }.joinToString("")
            .replace(Regex("-+"), "-").trim('-').take(MAX_NAME).trim('-')

    /** The names in [names] that are older shared images to delete: `graph_*.png` other than [keep]. Other files (e.g. of the old graph screen) stay. */
    @JvmStatic
    fun staleImages(names: List<String>, keep: String): List<String> =
        names.filter { it.startsWith("graph_") && it.endsWith(".png") && it != keep }

    /** The size to render the chart at, from the size of the chart view: its width, at least [MIN_ASPECT] as high. */
    @JvmStatic
    fun chartSize(viewWidth: Int, viewHeight: Int): Pair<Int, Int> {
        val w = viewWidth.coerceAtLeast(1)
        val h = viewHeight.coerceAtLeast(ceil(w * MIN_ASPECT).toInt()).coerceAtLeast(1)
        return w to h
    }

    /** The bitmap size of a picture of [width] x [height] units: [scale] (1 or less) brings the longer side to [maxSide]. */
    class Fit(val width: Int, val height: Int, val scale: Float)

    @JvmStatic
    @JvmOverloads
    fun fit(width: Float, height: Float, maxSide: Int = MAX_SIDE): Fit {
        val w = width.coerceAtLeast(1f)
        val h = height.coerceAtLeast(1f)
        val scale = if (maxOf(w, h) > maxSide) maxSide / maxOf(w, h) else 1f
        return Fit(
            (w * scale).toInt().coerceIn(1, maxSide),
            (h * scale).toInt().coerceIn(1, maxSide),
            scale
        )
    }

    /**
     * The legend entries of widths [widths] in rows of at most [maxWidth], [gap] between entries: the entry indexes of each row. An
     * entry wider than the row stands alone; the order is kept. Empty for no entries.
     */
    @JvmStatic
    fun legendRows(widths: List<Float>, maxWidth: Float, gap: Float): List<List<Int>> {
        val rows = ArrayList<MutableList<Int>>()
        var used = 0f
        for (i in widths.indices) {
            val w = widths[i]
            val row = rows.lastOrNull()
            if (row != null && used + gap + w <= maxWidth) {
                row.add(i)
                used += gap + w
            } else {
                rows.add(mutableListOf(i))
                used = w
            }
        }
        return rows
    }
}
