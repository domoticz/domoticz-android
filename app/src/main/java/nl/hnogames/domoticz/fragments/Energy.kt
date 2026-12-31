package nl.hnogames.domoticz.fragments

import nl.hnogames.domoticz.ui.connection.KeptList
import nl.hnogames.domoticz.ui.message.MessageKind
import nl.hnogames.domoticz.ui.message.AppMessages
import android.content.Context
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.lifecycle.ViewModelProvider
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.SimpleItemAnimator
import com.google.android.material.progressindicator.CircularProgressIndicator
import nl.hnogames.domoticz.MainActivity
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.app.DomoticzCardFragment
import nl.hnogames.domoticz.interfaces.ContentWidthListener
import nl.hnogames.domoticz.interfaces.DomoticzFragmentListener
import nl.hnogames.domoticz.ui.device.SparkKey
import nl.hnogames.domoticz.ui.device.detail.GraphRange
import nl.hnogames.domoticz.ui.device.detail.GraphSectionBinder
import nl.hnogames.domoticz.ui.energy.EnergyAdapter
import nl.hnogames.domoticz.ui.energy.EnergyCard
import nl.hnogames.domoticz.ui.energy.EnergyScreenState
import nl.hnogames.domoticz.ui.energy.EnergyViewModel
import nl.hnogames.domoticz.utils.InsetsUtil
import nl.hnogames.domoticz.utils.ServerErrors
import nl.hnogames.domoticzapi.R as ApiR

/**
 * The energy screen: the cards of [EnergyViewModel] in a grid, or one message for loading, not set up, unsupported
 * and failed. Extends [DomoticzCardFragment] for MainActivity's menu and auto-refresh, but inflates its own layout:
 * the base class's onCreateView and error handling must not be called (they use the camera layout).
 */
class Energy : DomoticzCardFragment(), DomoticzFragmentListener, ContentWidthListener {
    private lateinit var viewModel: EnergyViewModel
    private val adapter = EnergyAdapter(
        onSelectDay = { day -> viewModel.selectDay(day) },
        onOpenWeek = { card -> openWeekGraph(card) },
    )
    private var list: RecyclerView? = null
    private var stateView: View? = null
    private var progress: CircularProgressIndicator? = null
    private var icon: ImageView? = null
    private var title: TextView? = null
    private var text: TextView? = null
    private var retry: View? = null
    private var connectionFailed = false
    private var wasTransientError = false

    override fun onAttach(context: Context) {
        super.onAttach(context)
        attachListener(this)
        setActionbar(getString(R.string.title_energy))
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val view = inflater.inflate(R.layout.fragment_energy, container, false)
        viewModel = ViewModelProvider(this)[EnergyViewModel::class.java]

        val recycler = view.findViewById<RecyclerView>(R.id.energy_list)
        list = recycler
        InsetsUtil.padBottomForHostedList(recycler)
        val columns = columns()
        recycler.layoutManager = GridLayoutManager(requireContext(), columns).also {
            it.spanSizeLookup = adapter.spanSizeLookup(columns)
        }
        recycler.adapter = adapter
        (recycler.itemAnimator as? SimpleItemAnimator)?.supportsChangeAnimations = false

        mSwipeRefreshLayout = view.findViewById(R.id.swipe_refresh_layout)
        mSwipeRefreshLayout.setOnRefreshListener { viewModel.refresh() }

        stateView = view.findViewById(R.id.energy_state)
        progress = view.findViewById(R.id.energy_state_progress)
        icon = view.findViewById(R.id.energy_state_icon)
        title = view.findViewById(R.id.energy_state_title)
        text = view.findViewById(R.id.energy_state_text)
        retry = view.findViewById<View>(R.id.energy_state_retry).also {
            it.setOnClickListener { refresh() }
        }

        viewModel.state.observe(viewLifecycleOwner) { render(it) }
        setTheme() // the base class's onActivityCreated needs its preferences
        return view
    }

    private fun columns(): Int = EnergyAdapter.spanCount(
        (activity as? MainActivity)?.contentWidthDp ?: resources.configuration.screenWidthDp
    )

    override fun onContentWidthChanged() {
        val manager = list?.layoutManager as? GridLayoutManager ?: return
        val columns = columns()
        // the lookup belongs to the count, so both change together
        manager.spanSizeLookup = adapter.spanSizeLookup(columns)
        manager.spanCount = columns
    }

    override fun onActivityCreated(savedInstanceState: Bundle?) {
        attachListener(this)
        super.onActivityCreated(savedInstanceState)
    }

    override fun onDestroyView() {
        list?.adapter = null
        list = null
        stateView = null
        progress = null
        icon = null
        title = null
        text = null
        retry = null
        wasTransientError = false
        super.onDestroyView()
    }

    override fun onResume() {
        super.onResume()
        if (!connectionFailed) viewModel.tick()
    }

    /** Toolbar refresh, or MainActivity's auto-refresh timer (which sets [isAutoRefresh]). */
    override fun refreshFragment() {
        if (view == null) return
        // while disconnected only a manual refresh or Retry may clear the failure
        if (isAutoRefresh) {
            if (!connectionFailed) viewModel.tick()
        } else refresh()
    }

    /** The full graph screen of the meter of [card], on its week graph. */
    private fun openWeekGraph(card: EnergyCard.Week) {
        val ctx = context ?: return
        val request = GraphRange.request(SparkKey(card.idx, "counter"), GraphRange.WEEK) ?: return
        GraphSectionBinder.openFullGraph(ctx, request, getString(EnergyAdapter.weekTitle(card.kind)))
    }

    private fun refresh() {
        connectionFailed = false
        viewModel.refresh()
    }

    override fun onConnectionOk() {
        if (view == null) return
        connectionFailed = false
        viewModel.start()
    }

    override fun onConnectionFailed() {
        if (view == null) return
        connectionFailed = true
        showMessage(R.drawable.error_outline_24px, getString(R.string.error_notConnected), null, true)
    }

    /** The base class writes debug output into a layout this screen does not have. */
    override fun addDebugText(text: String?) {
        Logger(javaClass.simpleName, text)
    }

    private fun render(state: EnergyScreenState) {
        if (view == null) return
        mSwipeRefreshLayout.isRefreshing = (state as? EnergyScreenState.Ready)?.refreshing == true && !isAutoRefresh
        when (state) {
            is EnergyScreenState.Loading -> showLoading()
            is EnergyScreenState.NotConfigured -> showMessage(
                ApiR.drawable.dz_bolt_fill, getString(R.string.energy_not_configured),
                getString(R.string.energy_not_configured_hint), false
            )
            is EnergyScreenState.Unsupported -> showMessage(
                ApiR.drawable.dz_bolt_fill, getString(R.string.energy_unsupported),
                getString(R.string.energy_unsupported_hint), false
            )
            is EnergyScreenState.Error -> {
                if (state.message.isNotBlank()) Logger(javaClass.simpleName, "Energy failed: ${state.message}")
                showMessage(
                    R.drawable.error_outline_24px, getString(R.string.error_generic),
                    state.serverMessage?.let { ServerErrors.text(context, it) }, true
                )
            }
            is EnergyScreenState.Ready -> {
                stateView?.isVisible = false
                mSwipeRefreshLayout.isVisible = true
                adapter.submitList(state.cards)
                val model = viewModel
                // while a refresh runs the cards are still the old ones
                KeptList.show(this, state.cards.size, !state.transientError && !state.refreshing) { model.loadedAt }
                // a new view gets the old state again: that is no new failure of the server
                if (state.unreached) {
                    if (model.takeUnreached()) KeptList.unanswered(this) else KeptList.pages.kept(this)
                }
                if (state.transientError && !wasTransientError)
                    view?.let { AppMessages.show(it.context, R.string.energy_refresh_failed, MessageKind.ERROR) }
                wasTransientError = state.transientError
                return
            }
        }
        wasTransientError = false
        KeptList.pages.gone(this)
    }

    private fun showLoading() {
        mSwipeRefreshLayout.isVisible = false
        stateView?.isVisible = true
        progress?.isVisible = true
        icon?.isVisible = false
        title?.isVisible = false
        text?.isVisible = false
        retry?.isVisible = false
    }

    private fun showMessage(iconRes: Int, heading: String, body: String?, withRetry: Boolean) {
        mSwipeRefreshLayout.isRefreshing = false
        mSwipeRefreshLayout.isVisible = false
        stateView?.isVisible = true
        progress?.isVisible = false
        icon?.setImageResource(iconRes)
        icon?.isVisible = true
        title?.text = heading
        title?.isVisible = true
        text?.text = body
        text?.isVisible = body != null
        retry?.isVisible = withRetry
    }
}
