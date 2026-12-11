package nl.hnogames.domoticz.ui.sun

import android.graphics.Color
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.StringRes
import androidx.core.view.ViewCompat
import androidx.core.view.isVisible
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.android.material.color.MaterialColors
import nl.hnogames.domoticz.R

/** Bottom sheet with the 24h sun band and the sun and twilight times as a legend. Times come through the arguments, so it survives rotation. */
class SunTimesSheet : BottomSheetDialogFragment() {
    override fun getTheme(): Int = R.style.AppTheme_BottomSheetDialog

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View =
        inflater.inflate(R.layout.sheet_sun_times, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val args = requireArguments()
        val e = args.getIntArray(ARG_EVENTS) ?: IntArray(EVENT_COUNT) { NONE }
        fun ev(i: Int): Int? = e.getOrNull(i)?.takeIf { it != NONE }
        val times = SunTimes(
            astroStart = ev(0), nauticalStart = ev(1), civilStart = ev(2), sunrise = ev(3),
            sunset = ev(4), civilEnd = ev(5), nauticalEnd = ev(6), astroEnd = ev(7),
            dayLengthMin = args.getInt(ARG_DAY_LENGTH, NONE).takeIf { it != NONE },
        )
        val now = args.getInt(ARG_NOW, NONE)
        view.findViewById<SunBandView>(R.id.sun_band).setData(times, now)

        val format = SunTimeFormat.localized(requireContext())
        val dayColor = MaterialColors.getColor(view, com.google.android.material.R.attr.colorSecondaryContainer, Color.LTGRAY)
        val nightColor = MaterialColors.layer(
            MaterialColors.getColor(view, com.google.android.material.R.attr.colorSurface, Color.WHITE),
            MaterialColors.getColor(view, com.google.android.material.R.attr.colorOnSurface, Color.BLACK),
            0.6f
        )
        val rows = view.findViewById<LinearLayout>(R.id.sun_rows)
        val inflater = LayoutInflater.from(rows.context)
        fun add(@StringRes label: Int, text: String?, phase: Phase) {
            if (text == null) return
            val row = inflater.inflate(R.layout.item_sun_time_row, rows, false)
            val swatch = row.findViewById<View>(R.id.sun_row_swatch)
            ViewCompat.setBackgroundTintList(swatch, android.content.res.ColorStateList.valueOf(SunBandColors.forPhase(phase, dayColor, nightColor)))
            row.findViewById<TextView>(R.id.sun_row_label).setText(label)
            row.findViewById<TextView>(R.id.sun_row_time).text = text
            rows.addView(row)
        }
        fun at(min: Int?) = min?.let(format)
        add(R.string.astrTwilightStart, at(times.astroStart), Phase.ASTRO)
        add(R.string.nautTwilightStart, at(times.nauticalStart), Phase.NAUTICAL)
        add(R.string.civTwilightStart, at(times.civilStart), Phase.CIVIL)
        add(R.string.sunrise, at(times.keptSunrise()), Phase.DAY)
        add(R.string.sunset, at(times.keptSunset()), Phase.DAY)
        add(R.string.civTwilightEnd, at(times.civilEnd), Phase.CIVIL)
        add(R.string.nautTwilightEnd, at(times.nauticalEnd), Phase.NAUTICAL)
        add(R.string.astrTwilightEnd, at(times.astroEnd), Phase.ASTRO)
        val len = times.dayLengthMin ?: dayLength(times.keptSunrise(), times.keptSunset())
        add(R.string.sun_day_length, len?.let { getString(R.string.sun_hours_minutes, it / 60, it % 60) }, Phase.DAY)
        rows.isVisible = rows.childCount > 0
    }

    companion object {
        const val TAG = "SunTimesSheet"
        private const val ARG_EVENTS = "events"
        private const val ARG_DAY_LENGTH = "dayLength"
        private const val ARG_NOW = "now"
        private const val NONE = -1
        private const val EVENT_COUNT = 8

        private fun dayLength(rise: Int?, set: Int?): Int? {
            if (rise == null || set == null || rise == set) return null
            return Math.floorMod(set - rise, SunTimes.MINUTES_PER_DAY)
        }

        fun newInstance(times: SunTimes, nowMin: Int): SunTimesSheet = SunTimesSheet().apply {
            arguments = Bundle().apply {
                putIntArray(
                    ARG_EVENTS,
                    intArrayOf(
                        times.astroStart ?: NONE, times.nauticalStart ?: NONE, times.civilStart ?: NONE, times.sunrise ?: NONE,
                        times.sunset ?: NONE, times.civilEnd ?: NONE, times.nauticalEnd ?: NONE, times.astroEnd ?: NONE
                    )
                )
                putInt(ARG_DAY_LENGTH, times.dayLengthMin ?: NONE)
                putInt(ARG_NOW, nowMin)
            }
        }
    }
}
