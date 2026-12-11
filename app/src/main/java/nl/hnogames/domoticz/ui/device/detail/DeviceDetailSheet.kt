package nl.hnogames.domoticz.ui.device.detail

import android.app.Dialog
import android.os.Bundle
import android.view.Gravity
import android.view.View
import androidx.appcompat.app.AppCompatDialogFragment
import androidx.core.view.doOnLayout
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.sidesheet.SideSheetDialog
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.ui.device.DeviceKey
import nl.hnogames.domoticz.ui.device.KeySource

/**
 * The detail sheet of one device: a bottom sheet (half expanded, then draggable up) below 600dp window width, a side
 * sheet at the end edge from there. It is a child fragment of the page it was opened on, which must be a
 * [DeviceDetailHost]; the page is where the model comes from and where every action goes. Only the key of the device is
 * kept in the arguments, so the sheet is rebuilt after a rotation: it asks the host for the model again, shows a
 * progress indicator until the page has data, and closes when the device is gone.
 */
class DeviceDetailSheet : AppCompatDialogFragment() {
    private var content: DeviceDetailContent? = null
    private var subscription: DetailObservers.Subscription? = null

    private fun key(): DeviceKey? {
        val args = arguments ?: return null
        val source = runCatching { KeySource.valueOf(args.getString(ARG_SOURCE).orEmpty()) }.getOrNull() ?: return null
        return DeviceKey(source, args.getInt(ARG_IDX))
    }

    private fun host(): DeviceDetailHost? = parentFragment as? DeviceDetailHost

    override fun getTheme(): Int = R.style.AppTheme_BottomSheetDialog

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val context = requireContext()
        val content = DeviceDetailContent(context) { intent -> key()?.let { k -> host()?.onDetailIntent(k, intent) } }
        this.content = content
        // the graphs fetched so far live as long as the sheet does, also over a rotation
        content.setGraphStore(ViewModelProvider(this)[DetailGraphViewModel::class.java].store)
        val density = context.resources.displayMetrics.density
        return if (useSideSheet(context.resources.configuration.screenWidthDp)) {
            content.setDragHandleVisible(false)
            // a side sheet has no drag handle and a scrim tap is not discoverable: it gets a close button
            content.setCloseHandler { dismissAllowingStateLoss() }
            content.setMinimumWidth((SIDE_SHEET_WIDTH_DP * density).toInt())
            SideSheetDialog(context, R.style.AppTheme_SideSheetDialog).apply {
                setSheetEdge(Gravity.END)
                setContentView(content.view)
            }
        } else {
            BottomSheetDialog(context, theme).apply {
                setContentView(content.view)
                behavior.apply {
                    isFitToContents = false
                    halfExpandedRatio = HALF_EXPANDED_RATIO
                    skipCollapsed = true
                    state = BottomSheetBehavior.STATE_HALF_EXPANDED
                }
                // a sheet shorter than the half-expanded position would float above the bottom edge
                setOnShowListener {
                    val sheet: View? = findViewById(com.google.android.material.R.id.design_bottom_sheet)
                    (sheet?.parent as? View)?.doOnLayout { parent ->
                        content.setMinimumHeight((parent.height * HALF_EXPANDED_RATIO).toInt())
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        val key = key()
        val host = host()
        if (key == null || host == null) {
            dismissAllowingStateLoss()
            return
        }
        subscription = host.detailObservers().observe(key) { lookup -> apply(lookup) }
        apply(host.detailLookup(key))
    }

    override fun onStop() {
        // a level or setpoint still waiting for its pause goes out while the host is reachable
        content?.flush()
        subscription?.cancel()
        subscription = null
        super.onStop()
    }

    override fun onDestroyView() {
        content?.flush()
        content?.release()
        content = null
        super.onDestroyView()
        // the page's view is gone (the page was replaced): the sheet would come back with the view, so it closes instead.
        // A rotation recreates everything and keeps its sheet, as it always did.
        if (activity?.isChangingConfigurations != true) dismissAllowingStateLoss()
    }

    private fun apply(lookup: DetailLookup) {
        val host = host()
        if (host == null) {
            dismissAllowingStateLoss()
            return
        }
        when (val state = DetailStates.of(lookup, host.detailClosesWhenUnfavorited())) {
            DetailState.Close -> dismissAllowingStateLoss()
            else -> content?.render(state)
        }
    }

    companion object {
        const val TAG = "DeviceDetailSheet"
        private const val ARG_SOURCE = "source"
        private const val ARG_IDX = "idx"

        /** Window width from which the sheet is a side sheet. */
        const val SIDE_SHEET_MIN_WIDTH_DP = 600
        private const val SIDE_SHEET_WIDTH_DP = 360
        const val HALF_EXPANDED_RATIO = 0.55f

        /** Whether a window [widthDp] wide gets the side sheet; narrower windows get the bottom sheet. */
        @JvmStatic
        fun useSideSheet(widthDp: Int): Boolean = widthDp >= SIDE_SHEET_MIN_WIDTH_DP

        /**
         * Opens the sheet of [key] on [page], which must be a [DeviceDetailHost]. Does nothing while a sheet is open, or
         * when the page is gone or its state is saved. The sheet is added at once ([showNow]), so the open check of a
         * second tap sees the first sheet.
         */
        @JvmStatic
        fun show(page: Fragment, key: DeviceKey) {
            if (page !is DeviceDetailHost || !page.isAdded) return
            val fm = page.childFragmentManager
            if (fm.isStateSaved || fm.isDestroyed || fm.findFragmentByTag(TAG) != null) return
            DeviceDetailSheet().apply {
                arguments = Bundle().apply {
                    putString(ARG_SOURCE, key.source.name)
                    putInt(ARG_IDX, key.idx)
                }
            }.let { sheet ->
                try {
                    sheet.showNow(fm, TAG)
                } catch (e: IllegalStateException) {
                    // called from inside a running fragment transaction: queue it instead
                    sheet.show(fm, TAG)
                }
            }
        }
    }
}
