package nl.hnogames.domoticz.ui.graph

import android.os.Bundle
import android.view.View
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.ui.device.detail.GraphMath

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
    private var updatingRanges = false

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

        chart.onViewportChangeListener = OnViewportChangeListener { vm.onViewport(it) }
        ranges.addOnButtonCheckedListener { _, id, checked ->
            if (!updatingRanges && checked) buttons.firstOrNull { it.second == id }?.let { vm.selectRange(it.first) }
        }
        retry.setOnClickListener { vm.retry() }

        vm.setEnvironment(requireContext())
        vm.init(GraphArgs.from(activity.intent?.extras))
        vm.frame.observe(viewLifecycleOwner) { render(it) }
        vm.stats.observe(viewLifecycleOwner) { renderStats(it) }
    }

    private fun render(frame: GraphFrame) {
        showRanges(frame)
        val content = frame.content
        loading.visibility = if (content == GraphScreenState.Loading) View.VISIBLE else View.GONE
        empty.visibility = if (content == GraphScreenState.Empty) View.VISIBLE else View.GONE
        val error = content as? GraphScreenState.Error
        errorBox.visibility = if (error != null) View.VISIBLE else View.GONE
        if (error != null) {
            errorText.setText(if (error.paused) R.string.graph_paused else R.string.graph_error)
            // a paused server cannot be asked: the view model asks again by itself when the pause ends
            retry.isEnabled = !error.paused
        }
        if (content is GraphScreenState.Ready) {
            val vp = vm.viewport
            chart.setChart(if (vp != null) content.state.withViewport(vp) else content.state, content.range)
            chart.visibility = View.VISIBLE
        } else {
            chart.setChart(null, frame.selected.fetchRange)
            chart.visibility = View.INVISIBLE
            statsRow.visibility = View.GONE
        }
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
        if (s == null) {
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

    override fun onDestroyView() {
        chart.onViewportChangeListener = null
        super.onDestroyView()
    }
}
