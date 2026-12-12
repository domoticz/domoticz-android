package nl.hnogames.domoticz.ui.dialog

import android.content.Context
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.ui.PasswordDialog
import nl.hnogames.domoticzapi.Containers.DevicesInfo
import nl.hnogames.domoticzapi.Domoticz

/** Device picker for the settings screens: searchable two-line list (name, then "idx | type"). */
object DevicePickerDialog {

    /** Same signature as the old SwitchDialog.DismissListener. */
    fun interface Listener {
        fun onDismiss(selectedSwitchIDX: Int, selectedSwitchPassword: String?, selectedSwitchName: String?, isSceneOrGroup: Boolean)
    }

    @JvmStatic
    fun show(context: Context, devices: List<DevicesInfo>, domoticz: Domoticz?, listener: Listener): AlertDialog {
        val builder = MaterialAlertDialogBuilder(context)
            .setTitle(R.string.device_picker_title)
            .setNegativeButton(android.R.string.cancel, null)
        val ctx = builder.context
        val density = ctx.resources.displayMetrics.density
        val pad = (24 * density).toInt()
        val subtle = MaterialColors.getColor(ctx, com.google.android.material.R.attr.colorOnSurfaceVariant, 0)
        val primary = MaterialColors.getColor(ctx, com.google.android.material.R.attr.colorOnSurface, 0)

        val all = devices.mapIndexed { position, it -> DevicePickerRow(it.idx, it.name ?: "", it.type ?: "", position) }
        var shown: List<DevicePickerRow> = all
        var dialog: AlertDialog? = null

        val inputLayout = TextInputLayout(ctx).apply {
            hint = ctx.getString(R.string.search_items)
            setPadding(pad, 0, pad, 0)
        }
        val input = TextInputEditText(inputLayout.context).apply {
            setSingleLine()
            imeOptions = EditorInfo.IME_ACTION_SEARCH
        }
        inputLayout.addView(input)
        inputLayout.visibility = if (all.isEmpty()) View.GONE else View.VISIBLE
        input.setOnEditorActionListener { v, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                WindowInsetsControllerCompat(dialog?.window ?: return@setOnEditorActionListener true, v)
                    .hide(WindowInsetsCompat.Type.ime())
                true
            } else false
        }

        val maxListHeight = (300 * density).toInt()
        val list = ListView(ctx).apply {
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }
        val empty = TextView(ctx).apply {
            gravity = Gravity.CENTER
            setTextColor(subtle)
            layoutParams = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }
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
        }
        list.emptyView = empty

        val adapter = object : BaseAdapter() {
            override fun getCount() = shown.size
            override fun getItem(position: Int) = shown[position]
            override fun getItemId(position: Int) = shown[position].pos.toLong()
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val row = convertView as? LinearLayout ?: LinearLayout(ctx).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(pad, (10 * density).toInt(), pad, (10 * density).toInt())
                    addView(TextView(ctx).apply {
                        setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodyLarge)
                        setTextColor(primary)
                    })
                    addView(TextView(ctx).apply {
                        setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodyMedium)
                        setTextColor(subtle)
                    })
                }
                val item = shown[position]
                (row.getChildAt(0) as TextView).text = item.name
                (row.getChildAt(1) as TextView).text = if (item.type.isEmpty()) "${item.idx}" else "${item.idx} | ${item.type}"
                return row
            }
        }
        list.adapter = adapter

        fun refresh() {
            val query = input.text?.toString().orEmpty()
            shown = DevicePickerFilter.filter(all, query)
            empty.setText(if (all.isEmpty()) R.string.dialog_list_empty else R.string.device_picker_no_results)
            adapter.notifyDataSetChanged()
        }
        refresh()
        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) = refresh()
        })

        list.setOnItemClickListener { _, _, position, _ ->
            val picked = shown.getOrNull(position) ?: return@setOnItemClickListener
            val device = devices.getOrNull(picked.pos) ?: return@setOnItemClickListener
            if (!device.isProtected) {
                listener.onDismiss(device.idx, null, device.name, device.isSceneOrGroup)
            } else {
                val passwordDialog = PasswordDialog(context, domoticz)
                passwordDialog.show()
                passwordDialog.onDismissListener(object : PasswordDialog.DismissListener {
                    override fun onDismiss(password: String?) {
                        listener.onDismiss(device.idx, password, device.name, device.isSceneOrGroup)
                    }

                    override fun onCancel() {}
                })
            }
            dialog?.dismiss()
        }

        val content = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            addView(inputLayout)
            addView(frame)
        }
        builder.setView(content)
        val created = builder.create()
        created.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        return DialogFactory.safeShow(created, context).also { dialog = it }
    }
}
