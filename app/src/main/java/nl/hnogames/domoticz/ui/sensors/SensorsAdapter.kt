package nl.hnogames.domoticz.ui.sensors

import android.content.Context
import android.text.format.DateUtils
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.core.view.AccessibilityDelegateCompat
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton
import com.google.android.material.materialswitch.MaterialSwitch
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.sensors.PhoneSensor
import nl.hnogames.domoticz.sensors.DeviceShape
import nl.hnogames.domoticz.sensors.SensorValue

/** What the page does when something is tapped. */
interface SensorsClicks {
    fun master()
    fun setting(setting: SensorsSetting)
    fun sensor(sensor: PhoneSensor)
    fun bannerMain(banner: SensorsBanner)
    fun bannerOther(banner: SensorsBanner)
    fun createAgain(sensor: PhoneSensor)
    fun resetStorage()
}

class SensorsAdapter(private val clicks: SensorsClicks) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
    private var rows: List<SensorsRow> = emptyList()

    fun submit(newRows: List<SensorsRow>) {
        val old = rows
        val changes = DiffUtil.calculateDiff(object : DiffUtil.Callback() {
            override fun getOldListSize() = old.size
            override fun getNewListSize() = newRows.size
            override fun areItemsTheSame(oldItemPosition: Int, newItemPosition: Int) =
                old[oldItemPosition].key == newRows[newItemPosition].key

            // every row is bound again, as "sent 5 min ago" moves on by itself; the payload keeps its view
            override fun areContentsTheSame(oldItemPosition: Int, newItemPosition: Int) = false
            override fun getChangePayload(oldItemPosition: Int, newItemPosition: Int): Any = Unit
        }, false)
        rows = newRows
        changes.dispatchUpdatesTo(this)
    }

    override fun getItemViewType(position: Int) = if (rows[position] is SensorsRow.Header) 0 else 1

    override fun getItemCount() = rows.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        val layout = if (viewType == 0) R.layout.item_permission_header else R.layout.item_sensor_row
        return object : RecyclerView.ViewHolder(inflater.inflate(layout, parent, false)) {}
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        val view = holder.itemView
        val context = view.context
        when (val row = rows[position]) {
            is SensorsRow.Header -> (view as TextView).setText(
                when (row.group) {
                    SensorGroup.BASIC -> R.string.sensors_group_basic
                    SensorGroup.BATTERY -> R.string.sensors_group_battery
                    SensorGroup.PHONE -> R.string.sensors_group_phone
                },
            )
            is SensorsRow.Master -> bind(
                view, R.drawable.wifi_tethering_24px, context.getString(R.string.sensors_send_data),
                status = masterStatus(context, row),
                note = if (row.devicesStay) context.getString(R.string.sensors_devices_stay) else null,
                checked = row.on, click = clicks::master,
            )
            is SensorsRow.Banner -> banner(view, row)
            is SensorsRow.Setting -> setting(view, row)
            is SensorsRow.Sensor -> sensor(view, row)
            SensorsRow.Unreadable -> bind(
                view, R.drawable.error_outline_24px, context.getString(R.string.sensors_title),
                status = context.getString(R.string.sensors_unreadable),
                first = R.string.sensors_reset to clicks::resetStorage,
            )
        }
    }

    private fun masterStatus(context: Context, row: SensorsRow.Master) = when (row.status) {
        MasterStatus.OFF -> context.getString(R.string.sensors_off)
        MasterStatus.SENDING -> context.getString(R.string.sensors_sending)
        MasterStatus.WAITING -> context.getString(R.string.sensors_waiting)
        MasterStatus.SENT -> context.getString(R.string.sensors_last_sent, ago(row.sentAt))
        MasterStatus.ON -> context.getString(R.string.sensors_on)
    }

    private fun banner(view: View, row: SensorsRow.Banner) {
        val context = view.context
        val text = when (row.banner) {
            SensorsBanner.NO_SERVER -> context.getString(R.string.sensors_banner_no_server)
            SensorsBanner.SIGN_IN -> context.getString(R.string.sensors_banner_sign_in, row.server)
            SensorsBanner.NO_RIGHTS -> context.getString(R.string.sensors_banner_no_rights)
            SensorsBanner.NO_SWITCH_RIGHTS ->
                context.getString(R.string.sensors_banner_no_switch_rights, row.server)
            SensorsBanner.EXISTING_PHONE ->
                context.getString(R.string.sensors_banner_existing, row.server, row.found.joinToString())
            SensorsBanner.HARDWARE_UNKNOWN -> context.getString(R.string.sensors_banner_hardware, row.server)
            SensorsBanner.SERVER_GONE -> context.getString(R.string.sensors_banner_server_gone)
            SensorsBanner.LOCAL_NETWORK -> context.getString(R.string.sensors_banner_local_network)
            SensorsBanner.NO_CONNECTION -> context.getString(R.string.sensors_banner_no_connection, row.server)
            SensorsBanner.REFUSED -> context.getString(R.string.sensors_banner_refused)
            SensorsBanner.FAILED -> context.getString(R.string.sensors_banner_failed, row.server)
            SensorsBanner.PAUSED -> context.getString(R.string.sensors_banner_paused)
        }
        @StringRes val main = when (row.banner) {
            SensorsBanner.NO_SERVER -> R.string.sensors_add_server
            SensorsBanner.SIGN_IN -> if (row.signIn) R.string.sensors_sign_in else R.string.sensors_try_again
            SensorsBanner.EXISTING_PHONE -> R.string.sensors_continue
            SensorsBanner.HARDWARE_UNKNOWN -> R.string.sensors_add_again
            SensorsBanner.SERVER_GONE -> R.string.sensors_choose_server
            SensorsBanner.LOCAL_NETWORK -> R.string.sensors_allow
            SensorsBanner.PAUSED -> R.string.upgrade
            else -> R.string.sensors_try_again
        }
        val other = when (row.banner) {
            SensorsBanner.EXISTING_PHONE -> R.string.sensors_add_as_new
            SensorsBanner.PAUSED -> R.string.restore_title
            else -> null
        }
        bind(
            view, R.drawable.error_outline_24px, text,
            note = if (row.banner == SensorsBanner.EXISTING_PHONE) {
                context.getString(R.string.sensors_continue_note)
            } else {
                null
            },
            first = main to { clicks.bannerMain(row.banner) },
            second = other?.let { it to { clicks.bannerOther(row.banner) } },
        )
    }

    private fun setting(view: View, row: SensorsRow.Setting) {
        val context = view.context
        val click = if (row.enabled) ({ clicks.setting(row.setting) }) else null
        when (row.setting) {
            SensorsSetting.SERVER -> bind(
                view, R.drawable.settings_24px, context.getString(R.string.sensors_server),
                status = row.value.ifEmpty { context.getString(R.string.sensors_not_chosen) }, click = click,
            )
            SensorsSetting.PHONE_NAME -> bind(
                view, R.drawable.edit_24px, context.getString(R.string.sensors_phone_name),
                status = row.value, note = context.getString(R.string.sensors_phone_name_note), click = click,
            )
            SensorsSetting.INTERVAL -> bind(
                view, R.drawable.sync_24px, context.getString(R.string.sensors_interval),
                status = context.getString(intervalName(row.interval)),
                note = context.getString(R.string.sensors_interval_note), click = click,
            )
            SensorsSetting.SEND_NOW -> bind(
                view, R.drawable.send_24px, context.getString(R.string.sensors_send_now), click = click,
            )
        }
        view.isEnabled = row.enabled
        // the server and the name stay readable when they cannot be changed
        view.alpha = if (!row.enabled && row.setting == SensorsSetting.SEND_NOW) 0.5f else 1f
    }

    private fun sensor(view: View, row: SensorsRow.Sensor) {
        val context = view.context
        val value = row.value?.let { shown(context, row.sensor, it) }
        val status = when (row.status) {
            SensorStatus.NONE -> null
            SensorStatus.SENT -> context.getString(R.string.sensors_sent, ago(row.sentAt))
            SensorStatus.MISSING -> context.getString(R.string.sensors_missing)
            SensorStatus.DIFFERENT -> context.getString(R.string.sensors_different)
            SensorStatus.FORBIDDEN -> context.getString(R.string.sensors_forbidden)
            SensorStatus.PAUSED -> context.getString(R.string.sensors_paused)
            SensorStatus.UNREADABLE -> context.getString(R.string.sensors_no_reading)
        }
        val lost = row.status == SensorStatus.MISSING || row.status == SensorStatus.DIFFERENT
        bind(
            view, icon(row.sensor), context.getString(name(row.sensor)),
            label = if (row.sensor.premium) context.getString(R.string.sensors_premium) else null,
            status = value, note = status, checked = row.on, click = { clicks.sensor(row.sensor) },
            first = if (lost) R.string.sensors_create_again to { clicks.createAgain(row.sensor) } else null,
            second = if (lost) R.string.sensors_turn_off to { clicks.sensor(row.sensor) } else null,
        )
    }

    private fun shown(context: Context, sensor: PhoneSensor, value: SensorValue): String = when (sensor.type.shape) {
        DeviceShape.SWITCH ->
            context.getString(if (value.nvalue == 1) R.string.sensors_value_on else R.string.sensors_value_off)
        DeviceShape.PERCENT -> context.getString(R.string.sensors_value_percent, value.svalue)
        DeviceShape.TEMPERATURE -> context.getString(R.string.sensors_value_celsius, value.svalue)
        DeviceShape.CUSTOM -> context.getString(R.string.sensors_value_unit, value.svalue, sensor.type.unit)
        DeviceShape.LUX -> context.getString(R.string.sensors_value_unit, value.svalue, "lux")
        DeviceShape.BAROMETER ->
            context.getString(R.string.sensors_value_unit, value.svalue.substringBefore(';'), "hPa")
        DeviceShape.TEXT -> value.svalue
    }

    private fun ago(at: Long): CharSequence =
        DateUtils.getRelativeTimeSpanString(at, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS)

    private fun bind(
        view: View,
        @DrawableRes icon: Int,
        title: String,
        label: String? = null,
        status: String? = null,
        note: String? = null,
        checked: Boolean? = null,
        click: (() -> Unit)? = null,
        first: Pair<Int, () -> Unit>? = null,
        second: Pair<Int, () -> Unit>? = null,
    ) {
        view.findViewById<ImageView>(R.id.row_icon).setImageResource(icon)
        view.findViewById<TextView>(R.id.row_title).text = title
        text(view, R.id.row_label, label)
        text(view, R.id.row_status, status)
        text(view, R.id.row_note, note)
        view.findViewById<MaterialSwitch>(R.id.row_switch).apply {
            visibility = if (checked == null) View.GONE else View.VISIBLE
            isChecked = checked == true
            jumpDrawablesToCurrentState()
        }
        button(view, R.id.row_first, first)
        button(view, R.id.row_second, second)
        view.alpha = 1f
        view.isEnabled = true
        view.setOnClickListener(click?.let { action -> View.OnClickListener { action() } })
        view.isClickable = click != null
        view.isFocusable = click != null
        // the whole row is the switch for TalkBack
        ViewCompat.setAccessibilityDelegate(view, object : AccessibilityDelegateCompat() {
            override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfoCompat) {
                super.onInitializeAccessibilityNodeInfo(host, info)
                if (checked == null) return
                info.className = "android.widget.Switch"
                info.isCheckable = true
                info.isChecked = checked
            }
        })
    }

    private fun text(view: View, id: Int, value: String?) = view.findViewById<TextView>(id).run {
        text = value
        visibility = if (value == null) View.GONE else View.VISIBLE
    }

    private fun button(view: View, id: Int, action: Pair<Int, () -> Unit>?) = view.findViewById<MaterialButton>(id).run {
        if (action == null) {
            visibility = View.GONE
        } else {
            visibility = View.VISIBLE
            setText(action.first)
            setOnClickListener { action.second() }
        }
    }

    companion object {
        @StringRes
        fun intervalName(minutes: Int): Int = when (minutes) {
            15 -> R.string.sensors_every_15
            30 -> R.string.sensors_every_30
            else -> R.string.sensors_every_60
        }

        @StringRes
        fun name(sensor: PhoneSensor): Int = when (sensor) {
            PhoneSensor.BATTERY_LEVEL -> R.string.sensors_name_battery_level
            PhoneSensor.CHARGING -> R.string.sensors_name_charging
            PhoneSensor.CONNECTION -> R.string.sensors_name_connection
            PhoneSensor.CHARGER -> R.string.sensors_name_charger
            PhoneSensor.BATTERY_TEMPERATURE -> R.string.sensors_name_battery_temperature
            PhoneSensor.BATTERY_HEALTH -> R.string.sensors_name_battery_health
            PhoneSensor.FREE_STORAGE -> R.string.sensors_name_free_storage
            PhoneSensor.RINGER -> R.string.sensors_name_ringer
            PhoneSensor.DO_NOT_DISTURB -> R.string.sensors_name_do_not_disturb
            PhoneSensor.POWER_SAVING -> R.string.sensors_name_power_saving
            PhoneSensor.NEXT_ALARM -> R.string.sensors_name_next_alarm
        }

        @DrawableRes
        private fun icon(sensor: PhoneSensor): Int = when (sensor) {
            PhoneSensor.BATTERY_LEVEL, PhoneSensor.CHARGING -> R.drawable.battery_charging_90_24px
            PhoneSensor.CONNECTION -> R.drawable.network_wifi_24px
            PhoneSensor.CHARGER -> R.drawable.solar_power_24px
            PhoneSensor.BATTERY_TEMPERATURE -> R.drawable.mode_heat_24px
            PhoneSensor.BATTERY_HEALTH -> R.drawable.info_24px
            PhoneSensor.FREE_STORAGE -> R.drawable.dashboard_24px
            PhoneSensor.RINGER -> R.drawable.notification_important_24px
            PhoneSensor.DO_NOT_DISTURB -> R.drawable.remove_24px
            PhoneSensor.POWER_SAVING -> R.drawable.wb_sunny_24px
            PhoneSensor.NEXT_ALARM -> R.drawable.date_range_24px
        }
    }
}
