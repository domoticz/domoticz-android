package nl.hnogames.domoticz.ui.graph

import android.content.res.ColorStateList
import android.os.Bundle
import android.text.InputType
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import android.widget.TextView
import androidx.core.os.ConfigurationCompat
import androidx.core.util.Pair
import androidx.core.view.MenuProvider
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.datepicker.CalendarConstraints
import com.google.android.material.datepicker.DateValidatorPointBackward
import com.google.android.material.datepicker.MaterialDatePicker
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.ui.device.detail.CustomRange
import nl.hnogames.domoticz.ui.device.detail.GraphMath
import nl.hnogames.domoticz.ui.dialog.DialogFactory
import java.time.ZoneOffset
import java.util.function.Consumer
import java.util.function.Predicate

/**
 * The graph screen of GraphActivity: range toggle, chart and its states, and the stats of the window. All state lives in the
 * activity scoped [GraphScreenViewModel]; this only shows [GraphScreenViewModel.frame] and [GraphScreenViewModel.stats] and
 * passes the user's choices on.
 */
class GraphScreenFragment : Fragment(R.layout.fragment_graph_screen) {
    private lateinit var vm: GraphScreenViewModel
    private lateinit var chart: ChartView
    private lateinit var ranges: MaterialButtonToggleGroup
    private lateinit var custom: MaterialButton
    private lateinit var loading: View
    private lateinit var empty: View
    private lateinit var errorBox: View
    private lateinit var errorText: TextView
    private lateinit var retry: MaterialButton
    private lateinit var statsRow: View
    private lateinit var legend: ChipGroup
    private lateinit var legendScroll: View
    private var updatingRanges = false
    private var lastFrame: GraphFrame? = null

    private val buttons = listOf(
        ScreenRange.HOUR to R.id.graph_range_hour,
        ScreenRange.DAY to R.id.graph_range_day,
        ScreenRange.WEEK to R.id.graph_range_week,
        ScreenRange.MONTH to R.id.graph_range_month,
        ScreenRange.YEAR to R.id.graph_range_year
    )

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val activity = requireActivity()
        vm = ViewModelProvider(activity)[GraphScreenViewModel::class.java]
        chart = view.findViewById(R.id.graph_chart)
        ranges = view.findViewById(R.id.graph_ranges)
        custom = view.findViewById(R.id.graph_custom)
        loading = view.findViewById(R.id.graph_loading)
        empty = view.findViewById(R.id.graph_empty)
        errorBox = view.findViewById(R.id.graph_error_box)
        errorText = view.findViewById(R.id.graph_error)
        retry = view.findViewById(R.id.graph_retry)
        statsRow = view.findViewById(R.id.graph_stats)
        legend = view.findViewById(R.id.graph_legend)
        legendScroll = view.findViewById(R.id.graph_legend_scroll)

        chart.onViewportChangeListener = OnViewportChangeListener { vm.onViewport(it) }
        ranges.addOnButtonCheckedListener { _, id, checked ->
            if (!updatingRanges && checked) buttons.firstOrNull { it.second == id }?.let { vm.selectRange(it.first) }
        }
        retry.setOnClickListener { vm.retry() }
        custom.setOnClickListener {
            // the button is checkable only to look selected: its state follows the screen, not the click
            custom.isChecked = lastFrame?.selected == ScreenRange.CUSTOM
            showPicker()
        }
        // after a rotation the picker is still there: it needs its listener again
        (childFragmentManager.findFragmentByTag(PICKER_TAG) as? MaterialDatePicker<*>)?.let { attach(it) }
        activity.addMenuProvider(object : MenuProvider {
            override fun onCreateMenu(menu: Menu, menuInflater: MenuInflater) = menuInflater.inflate(R.menu.menu_graph_screen, menu)

            override fun onMenuItemSelected(menuItem: MenuItem): Boolean {
                if (menuItem.itemId != R.id.action_graph_threshold) return false
                askThreshold()
                return true
            }
        }, viewLifecycleOwner, Lifecycle.State.RESUMED)

        vm.setEnvironment(requireContext())
        vm.init(GraphArgs.from(activity.intent?.extras))
        vm.frame.observe(viewLifecycleOwner) { render(it) }
        vm.stats.observe(viewLifecycleOwner) { renderStats(it) }
    }

    private fun render(frame: GraphFrame) {
        lastFrame = frame
        showRanges(frame)
        val content = frame.content
        loading.visibility = if (content == GraphScreenState.Loading) View.VISIBLE else View.GONE
        empty.visibility = if (content == GraphScreenState.Empty) View.VISIBLE else View.GONE
        val error = content as? GraphScreenState.Error
        errorBox.visibility = if (error != null) View.VISIBLE else View.GONE
        if (error != null) {
            errorText.setText(if (error.paused) R.string.detail_graph_paused else R.string.detail_graph_error)
            // a paused server cannot be asked: the view model asks again by itself when the pause ends
            retry.isEnabled = !error.paused
        }
        if (content is GraphScreenState.Ready) {
            val vp = vm.viewport
            chart.setChart(if (vp != null) content.state.withViewport(vp) else content.state, content.range)
            chart.visibility = View.VISIBLE
            showLegend(content.state)
        } else {
            chart.setChart(null, frame.selected.fetchRange)
            chart.visibility = View.INVISIBLE
            statsRow.visibility = View.GONE
            legendScroll.visibility = View.GONE
        }
    }

    /** One filter chip per series (checked = shown, tinted with its colour in the chart); a series without a free axis is checked but dimmed. */
    private fun showLegend(state: ChartState) {
        val ids = state.series.map { it.id }
        legendScroll.visibility = if (ids.size > 1) View.VISIBLE else View.GONE
        if (ids.size <= 1) return
        val context = requireContext()
        if ((0 until legend.childCount).map { legend.getChildAt(it).tag } != ids) {
            legend.removeAllViews()
            val inflater = LayoutInflater.from(context)
            for (id in ids) {
                val chip = inflater.inflate(R.layout.item_graph_legend_chip, legend, false) as Chip
                chip.tag = id
                chip.setOnClickListener {
                    vm.toggle(id)
                    chip.isChecked = id in vm.visibleIds // a refused toggle (the last series) puts the chip back
                }
                legend.addView(chip)
            }
        }
        val palette = ChartPalette.from(context)
        val texts = AndroidSummaryTexts(context)
        for (i in ids.indices) {
            val chip = legend.getChildAt(i) as Chip
            val s = state.series[i]
            val name = texts.seriesName(s.id)
            val checked = s.id in state.visible
            val noAxis = checked && state.assignment.sides[s.id] == AxisSide.DISABLED
            chip.text = name
            chip.isChecked = checked
            chip.chipIconTint = ColorStateList.valueOf(palette.seriesColor(s.id, state.colorSlots[s.id]))
            chip.alpha = if (noAxis) DISABLED_ALPHA else 1f
            chip.contentDescription = if (noAxis) getString(R.string.graph_series_no_axis, name) else null
        }
    }

    private fun showPicker() {
        val builder = MaterialDatePicker.Builder.dateRangePicker()
            .setTitleText(R.string.graph_custom_range_title)
            .setCalendarConstraints(CalendarConstraints.Builder().setValidator(DateValidatorPointBackward.now()).build())
        CustomRange.parse(lastFrame?.custom)?.let { (from, to) ->
            builder.setSelection(Pair(from.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(), to.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()))
        }
        val picker = builder.build()
        attach(picker)
        picker.show(childFragmentManager, PICKER_TAG)
    }

    private fun attach(picker: MaterialDatePicker<*>) {
        picker.addOnPositiveButtonClickListener { selection ->
            @Suppress("UNCHECKED_CAST")
            val range = selection as? Pair<Long, Long> ?: return@addOnPositiveButtonClickListener
            val from = range.first
            val to = range.second
            if (from != null && to != null) vm.setCustom(from, to)
        }
    }

    /** The threshold dialog: a signed decimal, the current value filled in; empty clears. */
    private fun askThreshold() {
        val context = requireContext()
        val locale = ConfigurationCompat.getLocales(context.resources.configuration)[0] ?: java.util.Locale.getDefault()
        DialogFactory.input(
            context,
            context.getString(R.string.set_threshold),
            null,
            context.getString(R.string.graph_threshold_hint_v2),
            vm.threshold?.let { ThresholdStore.format(it, locale) },
            context.getString(R.string.ok),
            context.getString(R.string.cancel),
            Consumer { text ->
                when (val p = ThresholdStore.parse(text, locale)) {
                    ThresholdStore.Parsed.Cleared -> vm.setThreshold(null)
                    is ThresholdStore.Parsed.Value -> vm.setThreshold(p.v)
                    ThresholdStore.Parsed.Invalid -> {}
                }
            },
            Predicate { ThresholdStore.parse(it.toString(), locale) != ThresholdStore.Parsed.Invalid },
            InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL or InputType.TYPE_NUMBER_FLAG_SIGNED
        )
    }

    private fun showRanges(frame: GraphFrame) {
        updatingRanges = true
        try {
            for ((r, id) in buttons) ranges.findViewById<View>(id).visibility = if (r in frame.available) View.VISIBLE else View.GONE
            val chosen = buttons.firstOrNull { it.first == frame.selected }?.second
            if (chosen != null) ranges.check(chosen) else ranges.clearChecked()
            custom.isChecked = frame.selected == ScreenRange.CUSTOM
        } finally {
            updatingRanges = false
        }
    }

    private fun renderStats(ui: GraphStatsUi) {
        val s = ui.stats
        if (s == null || lastFrame?.content !is GraphScreenState.Ready) {
            statsRow.visibility = View.GONE
            return
        }
        fun label(v: Double) = GraphMath.valueLabel(v.toFloat(), ui.unit)
        requireView().findViewById<TextView>(R.id.graph_stat_min).text = label(s.min)
        requireView().findViewById<TextView>(R.id.graph_stat_max).text = label(s.max)
        requireView().findViewById<TextView>(R.id.graph_stat_avg).text = label(s.avg)
        requireView().findViewById<TextView>(R.id.graph_stat_last).text = label(s.last)
        statsRow.visibility = View.VISIBLE
    }

    private companion object {
        const val PICKER_TAG = "graph_custom_range"
        const val DISABLED_ALPHA = 0.38f
    }

    override fun onDestroyView() {
        chart.onViewportChangeListener = null
        super.onDestroyView()
    }
}
