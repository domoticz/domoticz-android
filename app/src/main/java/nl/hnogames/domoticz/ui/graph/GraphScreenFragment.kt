package nl.hnogames.domoticz.ui.graph

import nl.hnogames.domoticz.ui.message.MessageKind
import nl.hnogames.domoticz.ui.message.AppMessages
import android.content.Intent
import android.content.res.ColorStateList
import android.os.Bundle
import android.text.InputType
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import android.widget.TextView
import android.text.format.DateFormat
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.widget.TooltipCompat
import androidx.core.graphics.ColorUtils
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
import com.google.android.material.color.MaterialColors
import com.google.android.material.datepicker.CalendarConstraints
import com.google.android.material.datepicker.DateValidatorPointBackward
import com.google.android.material.datepicker.MaterialDatePicker
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.ui.device.detail.CustomRange
import nl.hnogames.domoticz.ui.device.detail.GraphMath
import nl.hnogames.domoticz.ui.dialog.DialogFactory
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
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
    private lateinit var statsSeries: TextView
    private lateinit var legend: ChipGroup
    private lateinit var legendScroll: View
    private lateinit var lastYearRow: View
    private lateinit var lastYearChip: Chip
    private lateinit var lastYearNote: View
    private var updatingRanges = false
    private var lastFrame: GraphFrame? = null
    private var thresholdDialog: AlertDialog? = null
    private var sharing = false
    private var chartShown = false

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
        statsSeries = view.findViewById(R.id.graph_stats_series)
        legend = view.findViewById(R.id.graph_legend)
        legendScroll = view.findViewById(R.id.graph_legend_scroll)
        lastYearRow = view.findViewById(R.id.graph_last_year_row)
        lastYearChip = view.findViewById(R.id.graph_last_year)
        lastYearNote = view.findViewById(R.id.graph_last_year_note)
        lastYearChip.setOnClickListener { vm.setLastYear(lastYearChip.isChecked) }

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
        CompareDevicePicker.listen(childFragmentManager, viewLifecycleOwner) { confirmed, idxs -> if (confirmed) startCompare(idxs) }
        activity.addMenuProvider(object : MenuProvider {
            override fun onCreateMenu(menu: Menu, menuInflater: MenuInflater) = menuInflater.inflate(R.menu.menu_graph_screen, menu)

            override fun onPrepareMenu(menu: Menu) {
                menu.findItem(R.id.action_graph_threshold_clear)?.isVisible = vm.threshold != null
                menu.findItem(R.id.action_graph_share)?.isEnabled = chartShown && !sharing
            }

            override fun onMenuItemSelected(menuItem: MenuItem): Boolean {
                when (menuItem.itemId) {
                    R.id.action_graph_share -> share()
                    R.id.action_graph_compare -> pickCompare()
                    R.id.action_graph_threshold -> askThreshold()
                    R.id.action_graph_threshold_clear -> setThreshold(null)
                    else -> return false
                }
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
        val ly = frame.lastYear
        lastYearRow.visibility = if (ly.offered) View.VISIBLE else View.GONE
        lastYearChip.isChecked = ly.on
        lastYearNote.visibility = if (ly.on && ly.status == LastYearStatus.UNAVAILABLE) View.VISIBLE else View.GONE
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
        val ready = content is GraphScreenState.Ready
        if (ready != chartShown) {
            chartShown = ready
            activity?.invalidateMenu() // Share needs a chart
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
        // a last year line has an entry of its own, after the series; none for a series that is hidden (so is its line)
        val overlays = state.lastYear.filter { state.overlaySide(it) != null }
        val tags = ids + overlays.map { it.id }
        legendScroll.visibility = if (ids.size > 1 || overlays.isNotEmpty()) View.VISIBLE else View.GONE
        if (legendScroll.visibility != View.VISIBLE) return
        val context = requireContext()
        if ((0 until legend.childCount).map { legend.getChildAt(it).tag } != tags) {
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
            for (o in overlays) {
                val chip = inflater.inflate(R.layout.item_graph_legend_chip, legend, false) as Chip
                chip.tag = o.id
                chip.isCheckable = false // a note on the line, not a switch: its series decides
                chip.isClickable = false
                legend.addView(chip)
            }
        }
        val palette = ChartPalette.from(context)
        val texts = AndroidSummaryTexts(context, GraphLabels.names(state.series, vm.title))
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
        for (j in overlays.indices) {
            val o = overlays[j]
            val chip = legend.getChildAt(ids.size + j) as Chip
            chip.text = getString(R.string.graph_series_last_year, texts.seriesName(o.id))
            chip.chipIconTint = ColorStateList.valueOf(ColorUtils.setAlphaComponent(palette.seriesColor(o.baseId, state.colorSlots[o.baseId]), ChartRenderer.ALPHA_OVERLAY))
        }
    }

    /** The chart as the user sees it (window and shown series) as an image: drawn and written off the main thread, then offered to the share sheet. */
    private fun share() {
        val frame = lastFrame ?: return
        val state = chart.state ?: return
        if (sharing || frame.content !is GraphScreenState.Ready || chart.width <= 0 || chart.height <= 0) return
        val context = requireContext()
        val palette = ChartPalette.from(context)
        val texts = AndroidSummaryTexts(context, GraphLabels.names(state.series, vm.title))
        val title = vm.title ?: getString(R.string.wizard_graph)
        val subtitle = rangeText(frame)
        val legend = state.drawn.map { s ->
            val name = texts.seriesName(s.id)
            ShareLegendItem(if (s.unit.isEmpty()) name else getString(R.string.graph_stats_series, name, s.unit), palette.seriesColor(s.id, state.colorSlots[s.id]))
        }
        val dimmed = state.lastYear.filter { state.overlaySide(it) != null }.map {
            ShareLegendItem(getString(R.string.graph_series_last_year, texts.seriesName(it.id)), palette.seriesColor(it.baseId, state.colorSlots[it.baseId]), dimmed = true)
        }
        val request = ShareRequest(
            resources.displayMetrics, palette,
            MaterialColors.getColor(context, com.google.android.material.R.attr.colorOnSurface, palette.label),
            state, title, subtitle, legend + dimmed, chart.width, chart.height,
            chart.layoutDirection == View.LAYOUT_DIRECTION_RTL,
            GraphShare.fileName(vm.deviceIdx, if (frame.selected == ScreenRange.CUSTOM) frame.custom else frame.selected.name)
        )
        sharing = true
        activity?.invalidateMenu()
        GraphShareImage.create(context, request) { uri ->
            sharing = false
            if (!isAdded) return@create
            activity?.invalidateMenu()
            if (uri == null) {
                AppMessages.show(requireContext(), R.string.graph_share_failed, MessageKind.ERROR)
                return@create
            }
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, "$title - $subtitle")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            try {
                startActivity(Intent.createChooser(send, getString(R.string.action_share)))
            } catch (_: Exception) {
                AppMessages.show(requireContext(), R.string.graph_share_failed, MessageKind.ERROR)
            }
        }
    }

    /** The picker of the devices of this one's kind; this device stays chosen and first. */
    private fun pickCompare() {
        vm.withCompareCandidates { list ->
            if (!isAdded) return@withCompareCandidates
            if (list != null && list.size >= 2) CompareDevicePicker.show(childFragmentManager, list, listOf(vm.deviceIdx), vm.deviceIdx)
            else AppMessages.show(requireContext(), R.string.compare_none)
        }
    }

    /** Opens the compare screen for the chosen devices (this one first); fewer than two is not a comparison. */
    private fun startCompare(idxs: IntArray) {
        val chosen = CompareSelection.normalize(idxs.toList(), vm.deviceIdx)
        if (chosen.size < 2) {
            AppMessages.show(requireContext(), R.string.compare_min)
            return
        }
        val screen = lastFrame?.selected?.takeIf { it != ScreenRange.CUSTOM } ?: ScreenRange.DAY
        startActivity(
            Intent(requireContext(), nl.hnogames.domoticz.GraphActivity::class.java)
                .putExtra(CompareArgs.EXTRA_MODE, CompareArgs.MODE_COMPARE)
                .putExtra(CompareArgs.EXTRA_IDXS, chosen.toIntArray())
                .putExtra("TYPE", vm.type)
                .putExtra("RANGE", screen.fetchRange.param)
        )
    }

    /** The name of the chosen range, or the custom period as short dates. */
    private fun rangeText(frame: GraphFrame): String = when (frame.selected) {
        ScreenRange.HOUR -> getString(R.string.graph_range_hour)
        ScreenRange.DAY -> getString(R.string.graph_range_day)
        ScreenRange.WEEK -> getString(R.string.graph_range_week)
        ScreenRange.MONTH -> getString(R.string.graph_range_month)
        ScreenRange.YEAR -> getString(R.string.graph_range_year)
        ScreenRange.CUSTOM -> GraphLabels.period(frame.custom, dateFormat(requireContext())) ?: getString(R.string.graph_range_custom)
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

    private fun setThreshold(value: Double?) {
        vm.setThreshold(value)
        activity?.invalidateMenu() // the Clear item follows whether a threshold is set
    }

    /** The threshold dialog: a signed decimal, the current value filled in; empty clears. Dismissed with the view, so no window leaks. */
    private fun askThreshold() {
        thresholdDialog?.dismiss()
        val context = requireContext()
        val locale = ConfigurationCompat.getLocales(context.resources.configuration)[0] ?: java.util.Locale.getDefault()
        thresholdDialog = DialogFactory.input(
            context,
            context.getString(R.string.set_threshold),
            null,
            context.getString(R.string.graph_threshold_hint_v2),
            vm.threshold?.let { ThresholdStore.format(it, locale) },
            context.getString(R.string.ok),
            context.getString(R.string.cancel),
            Consumer { text ->
                when (val p = ThresholdStore.parse(text, locale)) {
                    ThresholdStore.Parsed.Cleared -> setThreshold(null)
                    is ThresholdStore.Parsed.Value -> setThreshold(p.v)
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
            // clearChecked works with selectionRequired (checked in the Material 1.14 bytecode: it sets the checked ids directly)
            if (chosen != null) ranges.check(chosen) else ranges.clearChecked()
            custom.isChecked = frame.selected == ScreenRange.CUSTOM
            showCustom(frame)
        } finally {
            updatingRanges = false
        }
    }

    /** The custom button shows the chosen period as a short, locale aware date range; a tooltip and the description say it too. */
    private fun showCustom(frame: GraphFrame) {
        val context = requireContext()
        val period = if (frame.selected == ScreenRange.CUSTOM) GraphLabels.period(frame.custom, dateFormat(context)) else null
        custom.text = period.orEmpty()
        custom.iconPadding = if (period == null) 0 else (8 * resources.displayMetrics.density).toInt()
        custom.contentDescription = if (period == null) getString(R.string.graph_range_custom) else getString(R.string.graph_range_custom_value, period)
        TooltipCompat.setTooltipText(custom, custom.contentDescription)
    }

    private fun dateFormat(context: android.content.Context): (java.time.LocalDate) -> String {
        val locale = ConfigurationCompat.getLocales(context.resources.configuration)[0] ?: java.util.Locale.getDefault()
        val f = runCatching { DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, "yMMMd"), locale) }.getOrNull()
        return { d -> runCatching { f?.format(d) }.getOrNull() ?: d.toString() }
    }

    private fun renderStats(ui: GraphStatsUi) {
        val s = ui.stats
        if (s == null || lastFrame?.content !is GraphScreenState.Ready) {
            statsRow.visibility = View.GONE
            return
        }
        val ready = lastFrame?.content as GraphScreenState.Ready
        val name = AndroidSummaryTexts(requireContext(), GraphLabels.names(ready.state.series, vm.title)).seriesName(ui.seriesId)
        statsSeries.text = if (ui.unit.isEmpty()) name else getString(R.string.graph_stats_series, name, ui.unit)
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
        thresholdDialog?.dismiss()
        thresholdDialog = null
        super.onDestroyView()
    }
}
