package nl.hnogames.domoticz.ui.dialog

import android.app.Dialog
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import androidx.appcompat.app.AppCompatDialogFragment
import androidx.core.os.bundleOf
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.fragment.app.FragmentManager
import androidx.fragment.app.viewModels
import androidx.lifecycle.LifecycleOwner
import com.google.android.material.button.MaterialButton
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.progressindicator.CircularProgressIndicator
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import nl.hnogames.domoticz.R

/**
 * Single-select device picker for one starter entry: searchable list of the devices of the entry's server (see
 * [DevicePickerSingleViewModel]). While the list loads there is a progress indicator, when it fails an offline message with Retry, and when
 * the server is no longer configured a "server not found" message. A tap on a device reports it under the request key given to [show] (see
 * [listen]) and closes the dialog; Cancel and Back report nothing. It never asks for a password: [DevicePickerResult.isProtected] tells
 * the caller to. Rotation brings back the dialog with the same list and search text.
 */
class DevicePickerSingleFragment : AppCompatDialogFragment() {
    private val model: DevicePickerSingleViewModel by viewModels()
    private var query: String = ""

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val args = requireArguments()
        val requestKey = args.getString(ARG_REQUEST_KEY).orEmpty()
        model.start(
            args.getString(ARG_SERVER_ID), args.getString(ARG_SERVER_NAME), args.getBoolean(ARG_VOICE),
            args.getBoolean(ARG_SENSORS),
        )
        query = savedInstanceState?.getString(STATE_QUERY) ?: query

        val builder = MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.device_picker_title)
            .setNegativeButton(R.string.cancel, null)
        val ctx = builder.context
        val density = ctx.resources.displayMetrics.density
        val pad = (24 * density).toInt()
        val subtle = MaterialColors.getColor(ctx, com.google.android.material.R.attr.colorOnSurfaceVariant, 0)
        val match = ViewGroup.LayoutParams.MATCH_PARENT
        val wrap = ViewGroup.LayoutParams.WRAP_CONTENT

        val inputLayout = TextInputLayout(ctx).apply {
            hint = ctx.getString(R.string.search_items)
            setPadding(pad, 0, pad, 0)
        }
        val input = TextInputEditText(inputLayout.context).apply {
            setSingleLine()
            imeOptions = EditorInfo.IME_ACTION_SEARCH
            setText(query)
        }
        inputLayout.addView(input)

        val adapter = DevicePickerRowAdapter(ctx, checkable = false)
        val list = ListView(ctx).apply {
            layoutParams = FrameLayout.LayoutParams(match, match)
            this.adapter = adapter
        }
        fun centered(text: Int?) = TextView(ctx).apply {
            gravity = Gravity.CENTER
            setTextColor(subtle)
            setPadding(pad, 0, pad, 0)
            layoutParams = FrameLayout.LayoutParams(match, match)
            if (text != null) setText(text)
        }
        val empty = centered(null)
        val missing = centered(R.string.widget_server_missing)
        val progress = CircularProgressIndicator(ctx).apply {
            isIndeterminate = true
            layoutParams = FrameLayout.LayoutParams(wrap, wrap, Gravity.CENTER)
        }
        val offlineText = TextView(ctx).apply {
            gravity = Gravity.CENTER
            setTextColor(subtle)
            setText(R.string.device_picker_offline)
        }
        val retry = MaterialButton(ctx, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            setText(R.string.retry)
            setOnClickListener { model.retry() }
        }
        val offline = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(pad, 0, pad, 0)
            layoutParams = FrameLayout.LayoutParams(match, match)
            addView(offlineText)
            addView(retry, LinearLayout.LayoutParams(wrap, wrap).apply { topMargin = (12 * density).toInt() })
        }
        val maxListHeight = (300 * density).toInt()
        // 300dp tall, but shrinks to whatever room is left (small/landscape screens, keyboard open)
        val frame = object : FrameLayout(ctx) {
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                val avail = MeasureSpec.getSize(heightMeasureSpec)
                val h = if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.UNSPECIFIED) maxListHeight else minOf(maxListHeight, avail)
                super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY))
            }
        }.apply {
            addView(list)
            addView(empty)
            addView(progress)
            addView(offline)
            addView(missing)
        }
        // voice only: some devices were left out (locks, security, protected); says so, so nobody looks for them
        val voiceHint = TextView(ctx).apply {
            setTextColor(subtle)
            setPadding(pad, (8 * density).toInt(), pad, 0)
            setText(R.string.device_picker_voice_hint)
            visibility = View.GONE
        }
        builder.setView(LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            addView(inputLayout)
            addView(frame)
            addView(voiceHint)
        })
        val dialog = builder.create()
        dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)

        fun render() {
            val state = model.state.value ?: return
            val loaded = state as? DevicePickerSingleState.Loaded
            val shown = state.shown(query)
            inputLayout.visibility = if (loaded != null && loaded.devices.isNotEmpty()) View.VISIBLE else View.GONE
            progress.visibility = if (state is DevicePickerSingleState.Loading) View.VISIBLE else View.GONE
            offline.visibility = if (state is DevicePickerSingleState.Offline) View.VISIBLE else View.GONE
            missing.visibility = if (state is DevicePickerSingleState.ServerMissing) View.VISIBLE else View.GONE
            list.visibility = if (loaded != null) View.VISIBLE else View.GONE
            empty.visibility = if (loaded != null && shown.isEmpty()) View.VISIBLE else View.GONE
            empty.setText(if (loaded?.devices.isNullOrEmpty()) R.string.dialog_list_empty else R.string.device_picker_no_results)
            voiceHint.visibility = if (loaded != null && loaded.skipped > 0) View.VISIBLE else View.GONE
            adapter.shown = shown
        }
        var delivered = false
        list.setOnItemClickListener { _, _, position, _ ->
            if (delivered) return@setOnItemClickListener
            val picked = model.state.value?.pick(adapter.shown, position) ?: return@setOnItemClickListener
            delivered = true
            parentFragmentManager.setFragmentResult(requestKey, picked.toBundle())
            dismiss()
        }
        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                query = s?.toString().orEmpty()
                render()
            }
        })
        input.setOnEditorActionListener { v, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                dialog.window?.let { WindowInsetsControllerCompat(it, v).hide(WindowInsetsCompat.Type.ime()) }
                true
            } else false
        }
        dialog.setOnShowListener { render() }
        model.state.observe(this) { render() }
        return dialog
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(STATE_QUERY, query)
    }

    companion object {
        const val RESULT_IDX = "idx"
        const val RESULT_NAME = "name"
        const val RESULT_SCENE = "scene"
        const val RESULT_PROTECTED = "protected"
        const val RESULT_SELECTOR = "selector"
        const val RESULT_LEVEL_NAMES = "level_names"
        private const val ARG_REQUEST_KEY = "request_key"
        private const val ARG_SERVER_ID = "server_id"
        private const val ARG_SERVER_NAME = "server_name"
        private const val ARG_VOICE = "voice"
        private const val ARG_SENSORS = "sensors"
        private const val STATE_QUERY = "query"

        private fun DevicePickerResult.toBundle() = bundleOf(
            RESULT_IDX to idx, RESULT_NAME to name, RESULT_SCENE to isSceneOrGroup, RESULT_PROTECTED to isProtected,
            RESULT_SELECTOR to isSelector, RESULT_LEVEL_NAMES to levelNames.toTypedArray(),
        )

        private fun Bundle.toPickerResult() = DevicePickerResult(
            getInt(RESULT_IDX), getString(RESULT_NAME).orEmpty(), getBoolean(RESULT_SCENE), getBoolean(RESULT_PROTECTED),
            getBoolean(RESULT_SELECTOR), getStringArray(RESULT_LEVEL_NAMES)?.toList().orEmpty(),
        )

        /**
         * Shows the picker in [fm] under [tag] for the devices of the server [serverId] / [serverName] (both null: the active server);
         * the picked device goes to the listener of [requestKey]. Returns false when it could not be shown now (the state is saved);
         * true when it is shown or one with this tag is open already. [voice]: the picker is for a voice starter, so locks, security
         * devices and protected devices are not offered (see [DevicePickerPickable]) and a hint line says some were left out.
         * [sensors]: the devices with a number to read are offered instead of the ones that can be switched.
         */
        @JvmStatic
        fun show(
            fm: FragmentManager, tag: String, requestKey: String, serverId: String?, serverName: String?, voice: Boolean = false,
            sensors: Boolean = false,
        ): Boolean {
            if (fm.findFragmentByTag(tag) != null) return true
            if (fm.isStateSaved) return false
            DevicePickerSingleFragment().apply {
                arguments = bundleOf(
                    ARG_REQUEST_KEY to requestKey, ARG_SERVER_ID to serverId, ARG_SERVER_NAME to serverName, ARG_VOICE to voice,
                    ARG_SENSORS to sensors,
                )
            }.show(fm, tag)
            return true
        }

        /** [onResult] for every device picked under [requestKey]; also one given while [owner] was away, after a rotation. */
        @JvmStatic
        fun listen(fm: FragmentManager, owner: LifecycleOwner, requestKey: String, onResult: (DevicePickerResult) -> Unit) {
            fm.setFragmentResultListener(requestKey, owner) { _, b -> onResult(b.toPickerResult()) }
        }
    }
}
