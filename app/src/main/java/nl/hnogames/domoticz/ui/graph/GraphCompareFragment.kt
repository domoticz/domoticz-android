package nl.hnogames.domoticz.ui.graph

import nl.hnogames.domoticz.ui.message.MessageKind
import nl.hnogames.domoticz.ui.message.AppMessages
import android.content.Intent
import android.content.res.ColorStateList
import android.os.Bundle
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import android.widget.TextView
import android.text.format.DateFormat
import androidx.appcompat.widget.TooltipCompat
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
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/**
 * The compare screen of GraphActivity (MODE=compare): the layout and chart of the graph screen with one line per device. All
 * state lives in the activity scoped [GraphCompareViewModel]; this shows [GraphCompareViewModel.frame] and passes the user's
 * choices on. The last year row and the threshold of the single screen do not exist here.
 */
class GraphCompareFragment : Fragment(R.layout.fragment_graph_screen) {
    private lateinit var vm: GraphCompareViewModel
    private lateinit var chart: ChartView
    private lateinit var ranges: MaterialButtonToggleGroup
    private lateinit var custom: MaterialButton
    private lateinit var loading: View
    private lateinit var empty: View
    private lateinit var errorBox: View
    private lateinit var errorText: TextView
    private lateinit var retry: MaterialButton
    private lateinit var legend: ChipGroup
    private lateinit var legendScroll: View
    private lateinit var compareRow: View
    private lateinit var metricsScroll: View
    private lateinit var metrics: ChipGroup
    private lateinit var noteRow: View
    private lateinit var note: TextView
    private var updatingRanges = false
    private var lastFrame: CompareFrame? = null
    private var sharing = false
    private var chartShown = false
    private var namesShown: Map<String, String>? = null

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
        vm = ViewModelProvider(activity)[GraphCompareViewModel::class.java]
        chart = view.findViewById(R.id.graph_chart)
        ranges = view.findViewById(R.id.graph_ranges)
        custom = view.findViewById(R.id.graph_custom)
        loading = view.findViewById(R.id.graph_loading)
        empty = view.findViewById(R.id.graph_empty)
        errorBox = view.findViewById(R.id.graph_error_box)
        errorText = view.findViewById(R.id.graph_error)
        retry = view.findViewById(R.id.graph_retry)
        legend = view.findViewById(R.id.graph_legend)
        legendScroll = view.findViewById(R.id.graph_legend_scroll)
        compareRow = view.findViewById(R.id.graph_compare_row)
        metricsScroll = view.findViewById(R.id.graph_metrics_scroll)
        metrics = view.findViewById(R.id.graph_metrics)
        noteRow = view.findViewById(R.id.graph_compare_note_row)
        note = view.findViewById(R.id.graph_compare_note)
        // not part of compare: the overlay of last year, the threshold and the numbers of one series
        view.findViewById<View>(R.id.graph_last_year_row).visibility = View.GONE
        view.findViewById<View>(R.id.graph_stats).visibility = View.GONE

        chart.onViewportChangeListener = OnViewportChangeListener { vm.onViewport(it) }
        ranges.addOnButtonCheckedListener { _, id, checked ->
            if (!updatingRanges && checked) buttons.firstOrNull { it.second == id }?.let { vm.selectRange(it.first) }
        }
        retry.setOnClickListener { vm.retry() }
        view.findViewById<View>(R.id.graph_compare_retry).setOnClickListener { vm.retry() }
        custom.setOnClickListener {
            // the button is checkable only to look selected: its state follows the screen, not the click
            custom.isChecked = lastFrame?.selected == ScreenRange.CUSTOM
            showPicker()
        }
        // after a rotation the picker is still there: it needs its listener again
        (childFragmentManager.findFragmentByTag(PICKER_TAG) as? MaterialDatePicker<*>)?.let { attach(it) }
        activity.addMenuProvider(object : MenuProvider {
            override fun onCreateMenu(menu: Menu, menuInflater: MenuInflater) = menuInflater.inflate(R.menu.menu_graph_compare, menu)

            override fun onPrepareMenu(menu: Menu) {
                menu.findItem(R.id.action_graph_share)?.isEnabled = chartShown && !sharing
            }

            override fun onMenuItemSelected(menuItem: MenuItem): Boolean {
                when (menuItem.itemId) {
                    R.id.action_graph_share -> share()
                    R.id.action_graph_compare_devices -> vm.openPicker()
                    else -> return false
                }
                return true
            }
        }, viewLifecycleOwner, Lifecycle.State.RESUMED)

        vm.setEnvironment(requireContext())
        vm.init(CompareArgs.from(activity.intent?.extras))
        vm.frame.observe(viewLifecycleOwner) { render(it) }
        // a picker that came back after a rotation reports to the new fragment; nothing chosen and nothing to keep ends the screen
        CompareDevicePicker.listen(childFragmentManager, viewLifecycleOwner) { confirmed, idxs ->
            if (confirmed) vm.onPicked(idxs)
            if (vm.selectedIdxs.isEmpty()) requireActivity().finish()
        }
        vm.picker.observe(viewLifecycleOwner) { choices ->
            if (choices == null) return@observe
            // the manager keeps a picker over a rotation: it is not opened twice
            if (CompareDevicePicker.show(childFragmentManager, choices.candidates, choices.selected, 0)) vm.pickerShown()
        }
    }

    private fun render(frame: CompareFrame) {
        lastFrame = frame
        showRanges(frame)
        val result = frame.result
        val content = result.content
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
        if (namesShown != result.names) {
            namesShown = result.names
            chart.texts = AndroidSummaryTexts(requireContext(), result.names)
        }
        showMetrics(result)
        showNote(result)
        showLegend(result)
        if (content is GraphScreenState.Ready) {
            val vp = vm.viewport
            chart.setChart(if (vp != null) content.state.withViewport(vp) else content.state, content.range)
            chart.visibility = View.VISIBLE
        } else {
            chart.setChart(null, frame.selected.fetchRange)
            chart.visibility = View.INVISIBLE
        }
        compareRow.visibility = if (metricsScroll.visibility == View.VISIBLE || noteRow.visibility == View.VISIBLE) View.VISIBLE else View.GONE
    }

    /** One filter chip per metric, only when there is a choice. */
    private fun showMetrics(result: CompareResult) {
        val ids = result.metrics
        metricsScroll.visibility = if (ids.size > 1) View.VISIBLE else View.GONE
        if (ids.size <= 1) return
        val context = requireContext()
        if ((0 until metrics.childCount).map { metrics.getChildAt(it).tag } != ids) {
            metrics.removeAllViews()
            val inflater = LayoutInflater.from(context)
            val texts = AndroidSummaryTexts(context)
            for (id in ids) {
                val chip = inflater.inflate(R.layout.item_graph_metric_chip, metrics, false) as Chip
                chip.id = View.generateViewId()
                chip.tag = id
                chip.text = texts.seriesName(id)
                chip.setOnClickListener { vm.selectMetric(id) }
                metrics.addView(chip)
            }
        }
        for (i in 0 until metrics.childCount) {
            val chip = metrics.getChildAt(i) as Chip
            chip.isChecked = chip.tag == result.metric
        }
    }

    /** The note under the metrics: devices that failed and devices left out for their unit; only beside a chart (a failure of all is the error state). */
    private fun showNote(result: CompareResult) {
        val failed = result.devices.count { it.status == CompareStatus.ERROR || it.status == CompareStatus.PAUSED }
        val parts = ArrayList<String>(2)
        if (failed > 0) parts.add(resources.getQuantityString(R.plurals.compare_note_failed, failed, failed))
        if (result.skipped > 0) parts.add(resources.getQuantityString(R.plurals.compare_note_skipped, result.skipped, result.skipped))
        val show = parts.isNotEmpty() && result.content is GraphScreenState.Ready
        noteRow.visibility = if (show) View.VISIBLE else View.GONE
        if (!show) return
        note.text = if (parts.size == 2) getString(R.string.compare_note_join, parts[0], parts[1]) else parts[0]
        requireView().findViewById<View>(R.id.graph_compare_retry).visibility = if (failed > 0) View.VISIBLE else View.GONE
    }

    /** One filter chip per device (checked = shown), tinted with its colour in the chart; a device that is not drawn is dimmed and says why. */
    private fun showLegend(result: CompareResult) {
        val devices = result.devices
        legendScroll.visibility = if (devices.isNotEmpty()) View.VISIBLE else View.GONE
        if (devices.isEmpty()) return
        val context = requireContext()
        if ((0 until legend.childCount).map { legend.getChildAt(it).tag } != devices.map { it.id }) {
            legend.removeAllViews()
            val inflater = LayoutInflater.from(context)
            for (d in devices) {
                val chip = inflater.inflate(R.layout.item_graph_legend_chip, legend, false) as Chip
                chip.tag = d.id
                chip.setOnClickListener {
                    vm.toggleDevice(d.idx)
                    chip.isChecked = vm.isVisible(d.idx) // a refused toggle (the last device) puts the chip back
                }
                legend.addView(chip)
            }
        }
        val palette = ChartPalette.from(context)
        for ((i, d) in devices.withIndex()) {
            val chip = legend.getChildAt(i) as Chip
            val drawn = d.status == CompareStatus.READY
            chip.text = d.name
            chip.isChecked = d.visible
            chip.chipIconTint = ColorStateList.valueOf(palette.seriesColor(d.id, d.slot))
            chip.alpha = if (drawn) 1f else DISABLED_ALPHA
            chip.contentDescription = if (drawn) null else getString(statusText(d.status), d.name)
        }
    }

    private fun statusText(s: CompareStatus): Int = when (s) {
        CompareStatus.LOADING -> R.string.compare_device_loading
        CompareStatus.ERROR -> R.string.compare_device_error
        CompareStatus.PAUSED -> R.string.compare_device_paused
        CompareStatus.NO_METRIC -> R.string.compare_device_no_metric
        CompareStatus.UNIT_MISMATCH -> R.string.compare_device_mismatch
        else -> R.string.compare_device_empty
    }

    /** The chart as the user sees it (window and shown devices) as an image: drawn and written off the main thread, then offered to the share sheet. */
    private fun share() {
        val frame = lastFrame ?: return
        val state = chart.state ?: return
        if (sharing || frame.result.content !is GraphScreenState.Ready || chart.width <= 0 || chart.height <= 0) return
        val context = requireContext()
        val palette = ChartPalette.from(context)
        val texts = AndroidSummaryTexts(context, frame.result.names)
        val title = getString(R.string.compare_title)
        val unit = state.series.firstOrNull()?.unit.orEmpty()
        val metric = frame.result.metric?.let { texts.seriesName(it) }.orEmpty()
        val subtitle = getString(R.string.compare_share_subtitle, if (unit.isEmpty()) metric else getString(R.string.graph_stats_series, metric, unit), rangeText(frame))
        val legend = state.drawn.map { s -> ShareLegendItem(texts.seriesName(s.id), palette.seriesColor(s.id, state.colorSlots[s.id])) }
        val request = ShareRequest(
            resources.displayMetrics, palette,
            MaterialColors.getColor(context, com.google.android.material.R.attr.colorOnSurface, palette.label),
            state, title, subtitle, legend, chart.width, chart.height,
            chart.layoutDirection == View.LAYOUT_DIRECTION_RTL,
            GraphShare.compareFileName(if (frame.selected == ScreenRange.CUSTOM) frame.custom else frame.selected.name)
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

    /** The name of the chosen range, or the custom period as short dates. */
    private fun rangeText(frame: CompareFrame): String = when (frame.selected) {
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

    private fun showRanges(frame: CompareFrame) {
        updatingRanges = true
        try {
            for ((r, id) in buttons) ranges.findViewById<View>(id).visibility = if (r in frame.available) View.VISIBLE else View.GONE
            val chosen = buttons.firstOrNull { it.first == frame.selected }?.second
            if (chosen != null) ranges.check(chosen) else ranges.clearChecked()
            custom.isChecked = frame.selected == ScreenRange.CUSTOM
            showCustom(frame)
        } finally {
            updatingRanges = false
        }
    }

    /** The custom button shows the chosen period as a short, locale aware date range; a tooltip and the description say it too. */
    private fun showCustom(frame: CompareFrame) {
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

    private companion object {
        const val PICKER_TAG = "graph_compare_custom_range"
        const val DISABLED_ALPHA = 0.38f
    }

    override fun onDestroyView() {
        chart.onViewportChangeListener = null
        namesShown = null
        super.onDestroyView()
    }
}
