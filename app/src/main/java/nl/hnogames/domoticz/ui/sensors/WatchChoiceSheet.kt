package nl.hnogames.domoticz.ui.sensors

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.RadioGroup
import android.widget.TextView
import androidx.core.os.bundleOf
import androidx.core.view.ViewCompat
import androidx.core.view.isVisible
import androidx.fragment.app.FragmentManager
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ViewModelProvider
import com.google.android.material.radiobutton.MaterialRadioButton
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.sensors.SensorStore
import nl.hnogames.domoticz.sensors.source.WatchChoice
import nl.hnogames.domoticz.sensors.source.WatchSearch
import nl.hnogames.domoticz.ui.sheet.AppBottomSheet

/** Chooses which of several watches is used. The search is the one of the page, so it survives a rotation. */
class WatchChoiceSheet : AppBottomSheet() {
    override fun getTheme(): Int = R.style.AppTheme_BottomSheetDialog

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View =
        inflater.inflate(R.layout.sheet_watch_choice, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        ViewCompat.setAccessibilityHeading(view.findViewById(R.id.watch_title), true)
        val model = ViewModelProvider(requireActivity())[SensorsViewModel::class.java]
        model.watches.observe(viewLifecycleOwner) { show(view, it) }
        // also after the process was gone, when the page has not looked yet
        model.findWatches()
    }

    private fun show(view: View, search: WatchSearch) {
        val found = (search as? WatchSearch.Found)?.watches.orEmpty()
        val chosen = SensorStore.of(requireContext()).watchNode()
        view.findViewById<View>(R.id.watch_progress).isVisible = search == WatchSearch.Looking
        view.findViewById<TextView>(R.id.watch_message).setText(
            when {
                search == WatchSearch.Looking -> R.string.sensors_watch_looking
                search == WatchSearch.Failed -> R.string.sensors_watch_failed
                found.isEmpty() -> R.string.sensors_watch_none
                chosen != null && found.none { it.id == chosen } -> R.string.sensors_status_watch_away
                else -> R.string.sensors_watch_note
            },
        )
        val list = view.findViewById<RadioGroup>(R.id.watch_list)
        val selected = WatchChoice.selected(chosen, found)
        val names = WatchChoice.names(found, getString(R.string.sensors_watch))
        // building the same list again would move the focus of TalkBack
        val shown = names.map { (id, name) -> listOf(id, name, found.first { it.id == id }.hasApp, id == selected) }
        if (list.tag == shown) return
        list.tag = shown
        list.removeAllViews()
        for ((id, name) in names) {
            val button = layoutInflater.inflate(R.layout.row_watch_choice, list, false) as MaterialRadioButton
            button.id = View.generateViewId()
            button.text = if (found.first { it.id == id }.hasApp) name
            else name + "\n" + getString(R.string.sensors_watch_no_app)
            list.addView(button)
            if (id == selected) list.check(button.id)
            button.setOnClickListener {
                parentFragmentManager.setFragmentResult(REQUEST_KEY, bundleOf(RESULT_NODE to id))
                dismiss()
            }
        }
    }

    companion object {
        private const val TAG = "watch_choice_sheet"
        private const val REQUEST_KEY = "watch_choice"
        private const val RESULT_NODE = "node"

        fun show(fm: FragmentManager) {
            if (fm.isStateSaved || fm.findFragmentByTag(TAG) != null) return
            WatchChoiceSheet().show(fm, TAG)
        }

        fun listen(fm: FragmentManager, owner: LifecycleOwner, chosen: (String) -> Unit) {
            fm.setFragmentResultListener(REQUEST_KEY, owner) { _, result -> result.getString(RESULT_NODE)?.let(chosen) }
        }
    }
}
