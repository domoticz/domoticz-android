package nl.hnogames.domoticz.ui.device.history

import android.app.Dialog
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.doOnLayout
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.snackbar.Snackbar
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.android.material.tabs.TabLayout
import nl.hnogames.domoticz.MainActivity
import nl.hnogames.domoticz.PlanActivity
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.helpers.StaticHelper
import nl.hnogames.domoticz.ui.device.KeySource
import nl.hnogames.domoticz.ui.device.detail.DeviceDetailSheet
import nl.hnogames.domoticz.ui.device.detail.SheetShow
import nl.hnogames.domoticz.utils.ServerErrors
import nl.hnogames.domoticz.utils.UsefulBits
import nl.hnogames.domoticzapi.Domoticz

/**
 * Bottom sheet with the log, timers and notifications of one device or scene: a tab for each, one list. A tab loads when it
 * is selected. The subject is kept in the arguments only (it survives a rotation and process death); the loader and the
 * selected tab live in [DeviceHistoryViewModel].
 */
class DeviceHistorySheet : BottomSheetDialogFragment() {
    private lateinit var model: DeviceHistoryViewModel
    private var subject: HistorySubject? = null
    private var shownTab: HistoryTab? = null

    override fun getTheme(): Int = R.style.AppTheme_BottomSheetDialog

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val dialog = super.onCreateDialog(savedInstanceState)
        if (dialog is BottomSheetDialog) {
            val behavior = dialog.behavior
            behavior.isFitToContents = false
            behavior.halfExpandedRatio = DeviceDetailSheet.HALF_EXPANDED_RATIO
            behavior.skipCollapsed = true
            behavior.state = BottomSheetBehavior.STATE_HALF_EXPANDED
            // as the detail sheet: at least half-expanded high, and pulled up it stops where its content ends
            dialog.setOnShowListener {
                val sheet: View? = dialog.findViewById(com.google.android.material.R.id.design_bottom_sheet)
                val parent = sheet?.parent as? View
                parent?.doOnLayout { p ->
                    view?.findViewById<View>(R.id.history_root)?.minimumHeight = (p.height * DeviceDetailSheet.HALF_EXPANDED_RATIO).toInt()
                }
                if (sheet != null && parent != null) {
                    sheet.addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
                        val offset = DeviceDetailSheet.expandedOffset(parent.height, v.height)
                        if (behavior.expandedOffset != offset) v.post { behavior.expandedOffset = offset }
                    }
                }
            }
        }
        return dialog
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View =
        inflater.inflate(R.layout.sheet_device_history, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val s = subjectOf(requireArguments())
        if (s == null || s.tabs.isEmpty()) {
            dismissAllowingStateLoss()
            return
        }
        subject = s
        val requested = requireArguments().getString(ARG_TAB)?.let { n -> HistoryTab.values().firstOrNull { it.name == n } } ?: s.tabs.first()
        model = ViewModelProvider(this)[DeviceHistoryViewModel::class.java]
        model.start(s, requested, currentRights())

        val title = view.findViewById<TextView>(R.id.history_title)
        title.text = s.name
        ViewCompat.setAccessibilityHeading(title, true)
        ViewCompat.setAccessibilityPaneTitle(view, s.name)

        val list = view.findViewById<RecyclerView>(R.id.history_list)
        val adapter = HistoryAdapter(UsefulBits.getDisplayLocale(requireContext()), model.canToggle) { idx, on -> model.toggleTimer(idx, on) }
        list.layoutManager = LinearLayoutManager(requireContext())
        list.adapter = adapter
        list.itemAnimator = null

        val tabs = view.findViewById<TabLayout>(R.id.history_tabs)
        for (tab in s.tabs) tabs.addTab(tabs.newTab().setText(labelOf(tab)).setTag(tab), false)
        tabs.visibility = if (s.tabs.size > 1) View.VISIBLE else View.GONE
        val current = model.selected ?: s.tabs.first()
        tabs.getTabAt(s.tabs.indexOf(current))?.select()
        tabs.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: TabLayout.Tab) {
                (tab.tag as? HistoryTab)?.let { model.select(it) }
            }

            override fun onTabUnselected(tab: TabLayout.Tab) {}
            override fun onTabReselected(tab: TabLayout.Tab) {}
        })

        view.findViewById<View>(R.id.history_retry).setOnClickListener {
            model.retry()
            view.announceForAccessibility(getString(R.string.history_loading))
        }
        model.view.observe(viewLifecycleOwner) { render(view, adapter, it) }
        model.failures.observe(viewLifecycleOwner) { event -> event.take()?.let { showFailure(view, it) } }
    }

    /** The rights of the current user as the dashboard pages find them (the config of the page's activity); null when unknown. */
    private fun currentRights(): Int? = runCatching {
        val config = when (val a = activity) {
            is MainActivity -> a.config
            is PlanActivity -> a.config
            else -> null
        }
        val user = StaticHelper.getDomoticz(requireContext()).getUserCredentials(Domoticz.Authentication.USERNAME)
        TimerTogglePolicy.rightsOf(config, user)
    }.getOrNull()

    private fun showFailure(root: View, f: TimerFailure) {
        val ctx = requireContext()
        val text = when {
            f.forbidden -> getString(R.string.timer_toggle_forbidden)
            f.refusal != null -> ServerErrors.text(ctx, f.refusal)
            else -> ServerErrors.message(ctx, f.error, getString(R.string.timer_toggle_failed))
        }
        Snackbar.make(root.findViewById(R.id.history_root), text.orEmpty(), Snackbar.LENGTH_LONG).show()
    }

    private fun render(root: View, adapter: HistoryAdapter, v: HistoryView) {
        val list = root.findViewById<RecyclerView>(R.id.history_list)
        val loading = root.findViewById<View>(R.id.history_loading)
        val box = root.findViewById<View>(R.id.history_status)
        val message = root.findViewById<TextView>(R.id.history_message)
        val retry = root.findViewById<View>(R.id.history_retry)
        val items = (v.state as? TabState.Ready)?.items.orEmpty()
        // the content never gets lower than it was, so a tab switch or the loading -> list swap does not jump the sheet
        val content = root.findViewById<View>(R.id.history_content)
        if (content.height > content.minimumHeight) content.minimumHeight = content.height
        val tabChanged = shownTab != null && shownTab != v.tab
        shownTab = v.tab
        adapter.canToggle = model.canToggle
        adapter.submitList(items) { if (tabChanged) list.scrollToPosition(0) }
        list.visibility = if (v.state is TabState.Ready) View.VISIBLE else View.GONE
        loading.visibility = if (v.state == TabState.Loading || v.state == TabState.Idle) View.VISIBLE else View.GONE
        val state = v.state
        val text: String? = when (state) {
            TabState.Empty -> getString(emptyOf(v.tab))
            is TabState.Error -> state.server?.let { ServerErrors.text(requireContext(), it) } ?: getString(errorOf(v.tab))
            else -> null
        }
        box.visibility = if (text != null) View.VISIBLE else View.GONE
        retry.visibility = if (state is TabState.Error) View.VISIBLE else View.GONE
        // the box is visible before its text changes, so the live region announces it
        if (text != null) message.text = text
    }

    override fun onDestroyView() {
        super.onDestroyView()
        // the page view can go while the page fragment lives on; a sheet without its page must not stay (a rotation keeps it)
        if (activity?.isChangingConfigurations != true) dismissAllowingStateLoss()
    }

    companion object {
        const val TAG = "DeviceHistorySheet"
        private const val ARG_SOURCE = "source"
        private const val ARG_IDX = "idx"
        private const val ARG_NAME = "name"
        private const val ARG_LOG = "log"
        private const val ARG_TIMERS = "timers"
        private const val ARG_NOTIFICATIONS = "notifications"
        private const val ARG_LEVELS = "levels"
        private const val ARG_DIMMER = "dimmer"
        private const val ARG_TAB = "tab"

        private fun labelOf(tab: HistoryTab): Int = when (tab) {
            HistoryTab.LOG -> R.string.button_status_log
            HistoryTab.TIMERS -> R.string.timers
            HistoryTab.NOTIFICATIONS -> R.string.button_status_notifications
        }

        private fun emptyOf(tab: HistoryTab): Int = when (tab) {
            HistoryTab.LOG -> R.string.history_empty_log
            HistoryTab.TIMERS -> R.string.history_empty_timers
            HistoryTab.NOTIFICATIONS -> R.string.history_empty_notifications
        }

        private fun errorOf(tab: HistoryTab): Int = when (tab) {
            HistoryTab.LOG -> R.string.history_error_log
            HistoryTab.TIMERS -> R.string.error_timer
            HistoryTab.NOTIFICATIONS -> R.string.error_notifications
        }

        internal fun argumentsOf(subject: HistorySubject, tab: HistoryTab) = Bundle().apply {
            putString(ARG_SOURCE, subject.source.name)
            putInt(ARG_IDX, subject.idx)
            putString(ARG_NAME, subject.name)
            subject.log?.let { putString(ARG_LOG, it.name) }
            putBoolean(ARG_TIMERS, subject.timers)
            putBoolean(ARG_NOTIFICATIONS, subject.notifications)
            subject.levelNames?.let { putStringArrayList(ARG_LEVELS, ArrayList(it)) }
            putBoolean(ARG_DIMMER, subject.dimmer)
            putString(ARG_TAB, tab.name)
        }

        internal fun subjectOf(args: Bundle): HistorySubject? {
            val source = args.getString(ARG_SOURCE)?.let { n -> KeySource.values().firstOrNull { it.name == n } } ?: return null
            return HistorySubject(
                source = source,
                idx = args.getInt(ARG_IDX),
                name = args.getString(ARG_NAME).orEmpty(),
                log = args.getString(ARG_LOG)?.let { n -> LogSource.values().firstOrNull { it.name == n } },
                timers = args.getBoolean(ARG_TIMERS),
                notifications = args.getBoolean(ARG_NOTIFICATIONS),
                levelNames = args.getStringArrayList(ARG_LEVELS),
                dimmer = args.getBoolean(ARG_DIMMER)
            )
        }

        /** Opens the history of [subject] on [page], at [tab] when the subject has it. Does nothing while one is open or without tabs. */
        @JvmStatic
        fun show(page: Fragment, subject: HistorySubject, tab: HistoryTab) {
            if (subject.tabs.isEmpty() || !page.isAdded || page.isStateSaved) return
            if (page.activity?.isDestroyed != false) return
            val fm = page.childFragmentManager
            if (fm.isStateSaved || fm.isDestroyed) return
            val sheet = DeviceHistorySheet().apply { arguments = argumentsOf(subject, tab) }
            SheetShow.show(fm, sheet, TAG)
        }
    }
}
