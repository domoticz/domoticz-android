package nl.hnogames.domoticz.ui.sensors

import android.content.Context
import android.os.Bundle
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
import nl.hnogames.domoticz.sensors.SensorCategory
import nl.hnogames.domoticz.sensors.health

/** What the page does when something is tapped. */
interface SensorsClicks {
    fun master()
    fun setting(setting: SensorsSetting)
    fun sensor(sensor: PhoneSensor)
    fun details(sensor: PhoneSensor)
    fun turnGroup(group: SensorCategory?, on: Boolean)
    fun bannerMain(banner: SensorsBanner)
    fun bannerOther(banner: SensorsBanner)
    fun createAgain(sensor: PhoneSensor)
    fun resetStorage()
    fun batterySettings()
    fun dismissStopped()
    fun group(id: String)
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

    /** The sensors which have a row now. */
    fun sensors(): List<PhoneSensor> = rows.filterIsInstance<SensorsRow.Sensor>().map { it.sensor }

    override fun getItemCount() = rows.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        val layout = if (viewType == 0) R.layout.item_sensor_group else R.layout.item_sensor_row
        return object : RecyclerView.ViewHolder(inflater.inflate(layout, parent, false)) {}
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        val view = holder.itemView
        val context = view.context
        when (val row = rows[position]) {
            is SensorsRow.Header -> header(view, row)
            is SensorsRow.Master -> bind(
                view, R.drawable.wifi_tethering_24px, context.getString(R.string.sensors_send_data),
                status = masterStatus(context, row),
                note = when {
                    row.devicesStay -> context.getString(R.string.sensors_devices_stay)
                    row.freeOnly -> context.getString(R.string.sensors_free_only)
                    row.premiumOnly -> context.getString(R.string.sensors_premium_only)
                    else -> null
                },
                checked = row.on, click = clicks::master,
            )
            is SensorsRow.Banner -> banner(view, row)
            is SensorsRow.Stopped -> bind(
                view, R.drawable.error_outline_24px,
                context.resources.getQuantityString(R.plurals.sensors_stopped, row.hours, row.hours),
                first = R.string.sensors_battery_settings to clicks::batterySettings,
                second = R.string.routine_item_dismiss to clicks::dismissStopped,
            )
            is SensorsRow.Setting -> setting(view, row)
            is SensorsRow.Sensor -> sensor(view, row)
            SensorsRow.NoMatch ->
                bind(view, R.drawable.search_24px, context.getString(R.string.sensors_no_match))
            SensorsRow.Unreadable -> bind(
                view, R.drawable.error_outline_24px, context.getString(R.string.sensors_title),
                status = context.getString(R.string.sensors_unreadable),
                first = R.string.sensors_reset to clicks::resetStorage,
            )
        }
    }

    private fun header(view: View, row: SensorsRow.Header) {
        val context = view.context
        view.findViewById<TextView>(R.id.group_title).setText(groupName(row.group))
        text(
            view, R.id.group_count,
            row.group?.let { context.getString(R.string.sensors_group_count, row.on, row.of) },
        )
        view.findViewById<ImageView>(R.id.group_arrow).apply {
            visibility = if (row.collapsible) View.VISIBLE else View.GONE
            rotation = if (row.open) 180f else 0f
        }
        groupButton(view, R.id.group_turn_on, row, true, row.turnOn)
        groupButton(view, R.id.group_turn_off, row, false, row.turnOff)
        val toggle = { clicks.group(row.id) }
        view.setOnClickListener(if (row.collapsible) View.OnClickListener { toggle() } else null)
        view.isClickable = row.collapsible
        view.isFocusable = true
        ViewCompat.setStateDescription(
            view,
            if (row.collapsible) {
                context.getString(if (row.open) R.string.sensors_expanded else R.string.sensors_collapsed)
            } else {
                null
            },
        )
        ViewCompat.setAccessibilityDelegate(view, object : AccessibilityDelegateCompat() {
            override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfoCompat) {
                super.onInitializeAccessibilityNodeInfo(host, info)
                info.isHeading = true
                if (!row.collapsible) return
                info.addAction(
                    if (row.open) {
                        AccessibilityNodeInfoCompat.AccessibilityActionCompat.ACTION_COLLAPSE
                    } else {
                        AccessibilityNodeInfoCompat.AccessibilityActionCompat.ACTION_EXPAND
                    },
                )
            }

            override fun performAccessibilityAction(host: View, action: Int, args: Bundle?): Boolean {
                if (row.collapsible && (action == AccessibilityNodeInfoCompat.ACTION_EXPAND ||
                        action == AccessibilityNodeInfoCompat.ACTION_COLLAPSE)
                ) {
                    toggle()
                    return true
                }
                return super.performAccessibilityAction(host, action, args)
            }
        })
    }

    private fun groupButton(view: View, id: Int, row: SensorsRow.Header, on: Boolean, shown: Boolean) {
        val button = view.findViewById<MaterialButton>(id)
        button.visibility = if (shown) View.VISIBLE else View.GONE
        button.contentDescription = button.text.toString() + ", " + view.context.getString(groupName(row.group))
        button.setOnClickListener { clicks.turnGroup(row.group, on) }
    }

    @StringRes
    internal fun groupName(group: SensorCategory?): Int = when (group) {
        null -> R.string.sensors_group_on
        SensorCategory.BATTERY -> R.string.sensors_group_battery
        SensorCategory.SYSTEM -> R.string.sensors_group_system
        SensorCategory.SCREEN -> R.string.sensors_group_screen
        SensorCategory.SOUND -> R.string.sensors_group_sound
        SensorCategory.NETWORK -> R.string.sensors_group_network
        SensorCategory.SURROUNDINGS -> R.string.sensors_group_surroundings
        SensorCategory.CAR -> R.string.sensors_group_car
        SensorCategory.WATCH -> R.string.sensors_group_watch
        SensorCategory.MOVEMENT -> R.string.sensors_group_movement
        SensorCategory.HEALTH -> R.string.sensors_group_health
        SensorCategory.HEALTH_SLEEP -> R.string.sensors_group_health_sleep
        SensorCategory.HEALTH_BODY -> R.string.sensors_group_health_body
        SensorCategory.HEALTH_MEDICAL -> R.string.sensors_group_health_medical
        SensorCategory.LOCATION -> R.string.sensors_group_location
    }

    private fun masterStatus(context: Context, row: SensorsRow.Master) = when (row.status) {
        MasterStatus.OFF -> context.getString(R.string.sensors_off)
        MasterStatus.SENDING -> context.getString(R.string.sensors_sending)
        MasterStatus.WAITING -> context.getString(R.string.sensors_waiting)
        MasterStatus.SENT -> context.getString(R.string.sensors_last_sent, SensorText.ago(row.sentAt))
        MasterStatus.ON -> context.getString(R.string.sensors_on)
    }

    private fun banner(view: View, row: SensorsRow.Banner) {
        val context = view.context
        val why = when (row.banner) {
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
            SensorsBanner.REDIRECTED -> context.getString(R.string.sensors_banner_redirected, row.server)
            SensorsBanner.CONFIRM_LOCATION -> context.getString(R.string.sensors_banner_confirm, row.server)
            SensorsBanner.OVERDUE -> context.getString(R.string.sensors_banner_overdue)
            SensorsBanner.HELD -> null
            SensorsBanner.PAUSED -> context.getString(R.string.sensors_banner_paused)
        }
        val held = if (row.pausedUntil > 0) {
            context.getString(R.string.sensors_banner_held, SensorText.moment(context, row.pausedUntil))
        } else {
            null
        }
        val text = listOfNotNull(why, held).joinToString("\n")
        @StringRes val main = when (row.banner) {
            SensorsBanner.NO_SERVER -> R.string.sensors_add_server
            SensorsBanner.SIGN_IN -> if (row.signIn) R.string.sensors_sign_in else R.string.sensors_try_again
            SensorsBanner.EXISTING_PHONE -> R.string.sensors_continue
            SensorsBanner.HARDWARE_UNKNOWN -> R.string.sensors_add_again
            SensorsBanner.SERVER_GONE -> R.string.sensors_choose_server
            SensorsBanner.LOCAL_NETWORK -> R.string.sensors_allow
            SensorsBanner.OVERDUE -> R.string.sensors_battery_settings
            SensorsBanner.CONFIRM_LOCATION -> R.string.sensors_review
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
            SensorsSetting.WATCH -> bind(
                view, R.drawable.watch_24px, context.getString(R.string.sensors_watch), status = row.value, click = click,
            )
            SensorsSetting.INTERVAL -> bind(
                view, R.drawable.sync_24px, context.getString(R.string.sensors_interval),
                status = context.getString(intervalName(row.interval)),
                note = context.getString(R.string.sensors_interval_note), click = click,
            )
            SensorsSetting.FASTER -> bind(
                view, R.drawable.sync_24px, context.getString(R.string.sensors_faster),
                note = context.getString(R.string.sensors_faster_note), checked = row.checked, click = click,
            )
            SensorsSetting.REMOVE -> bind(
                view, R.drawable.error_outline_24px, context.getString(R.string.sensors_remove),
                note = context.getString(R.string.sensors_remove_note), click = click,
            )
            SensorsSetting.BATTERY -> bind(
                view, R.drawable.settings_24px, context.getString(R.string.sensors_battery_use),
                status = context.getString(
                    if (row.checked) R.string.sensors_battery_unrestricted else R.string.sensors_battery_optimised,
                ),
                click = click,
            )
            SensorsSetting.RUNS -> bind(
                view, R.drawable.sync_24px, context.getString(R.string.sensors_runs),
                note = context.getString(R.string.sensors_runs_note), click = click,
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
        val value = row.value?.let { SensorText.value(context, row.sensor, it) }
        val status = when (row.status) {
            SensorStatus.NONE -> null
            SensorStatus.SENT -> context.getString(R.string.sensors_sent, SensorText.ago(row.sentAt))
            SensorStatus.MISSING -> context.getString(R.string.sensors_missing)
            SensorStatus.DIFFERENT -> context.getString(R.string.sensors_different)
            SensorStatus.FORBIDDEN -> context.getString(R.string.sensors_forbidden)
            SensorStatus.PAUSED -> context.getString(R.string.sensors_paused)
            SensorStatus.UNAVAILABLE -> context.getString(R.string.sensors_status_unavailable)
            SensorStatus.UNREADABLE -> context.getString(R.string.sensors_no_reading)
            SensorStatus.UNSEEN -> context.getString(R.string.sensors_unseen)
            SensorStatus.WAITING_WIFI -> context.getString(R.string.sensors_waiting_wifi)
            SensorStatus.NO_POSITION -> context.getString(R.string.sensors_status_no_position)
            SensorStatus.NO_ADDRESS -> context.getString(R.string.sensors_status_no_address)
            SensorStatus.NO_HOME -> context.getString(R.string.sensors_status_no_home_location)
            SensorStatus.CONFIRM -> context.getString(R.string.sensors_status_confirm)
            SensorStatus.NEEDS_PERMISSION -> context.getString(R.string.sensors_status_permission)
            SensorStatus.NEEDS_PRECISE -> context.getString(R.string.sensors_status_precise)
            SensorStatus.NEEDS_BACKGROUND -> context.getString(R.string.sensors_status_background)
            SensorStatus.LOCATION_OFF -> context.getString(R.string.sensors_status_location_off)
            SensorStatus.NOT_SECURE -> context.getString(R.string.sensors_status_not_secure)
            SensorStatus.NOT_HOME -> context.getString(R.string.sensors_status_not_home)
            SensorStatus.NO_HOME_WIFI -> context.getString(R.string.sensors_status_no_home_wifi)
            SensorStatus.VPN -> context.getString(R.string.sensors_status_vpn)
            SensorStatus.NOT_LISTENING -> context.getString(R.string.sensors_status_not_listening)
            SensorStatus.NO_WATCH -> context.getString(R.string.sensors_status_no_watch)
            SensorStatus.WATCH_APP -> context.getString(R.string.sensors_status_watch_app)
            SensorStatus.WATCH_UNREACHABLE -> context.getString(R.string.sensors_status_watch_unreachable)
            SensorStatus.PHONE_APP -> context.getString(R.string.sensors_status_phone_app)
            SensorStatus.NO_WRIST -> context.getString(R.string.sensors_status_no_wrist)
            SensorStatus.WATCH_AWAY -> context.getString(R.string.sensors_status_watch_away)
            SensorStatus.HEALTH_CONFIRM -> context.getString(R.string.sensors_health_confirm)
            SensorStatus.HEALTH_APP -> context.getString(R.string.sensors_health_app)
            SensorStatus.HEALTH_PERMISSION -> context.getString(R.string.sensors_health_permission)
            SensorStatus.HEALTH_BACKGROUND -> context.getString(R.string.sensors_health_background)
            SensorStatus.HEALTH_FAILED -> context.getString(R.string.sensors_health_failed)
            SensorStatus.HEALTH_NO_DATA -> context.getString(
                if (row.sensor.health?.lastReading == true) {
                    R.string.sensors_health_no_reading
                } else {
                    R.string.sensors_health_no_data
                },
            )
            SensorStatus.HEALTH_REFUSED -> context.getString(R.string.sensors_health_refused)
            SensorStatus.HEALTH_SETTLING -> context.getString(R.string.sensors_health_settling)
        }
        val lost = row.status == SensorStatus.MISSING || row.status == SensorStatus.DIFFERENT
        val ui = SensorUi.of(row.sensor)
        val notes = listOfNotNull(ui.note?.let(context::getString), status).joinToString("\n")
        bind(
            view, ui.icon, context.getString(ui.name),
            label = if (row.sensor.premium) context.getString(R.string.sensors_premium) else null,
            status = value, note = notes.ifEmpty { null }, checked = row.on, click = { clicks.details(row.sensor) },
            toggle = { clicks.sensor(row.sensor) },
            first = if (lost) R.string.sensors_create_again to { clicks.createAgain(row.sensor) } else null,
            second = if (lost) R.string.sensors_turn_off to { clicks.sensor(row.sensor) } else null,
        )
        // no jump when the first answer comes
        if (!row.asked) view.findViewById<TextView>(R.id.row_status).visibility = View.INVISIBLE
    }

    private fun bind(
        view: View,
        @DrawableRes icon: Int,
        title: String,
        label: String? = null,
        status: String? = null,
        note: String? = null,
        checked: Boolean? = null,
        click: (() -> Unit)? = null,
        /** The switch is its own target; without this the whole row is the switch. */
        toggle: (() -> Unit)? = null,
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
            setOnCheckedChangeListener(null)
            isChecked = checked == true
            jumpDrawablesToCurrentState()
            isClickable = toggle != null
            isFocusable = toggle != null
            importantForAccessibility =
                if (toggle != null) View.IMPORTANT_FOR_ACCESSIBILITY_YES else View.IMPORTANT_FOR_ACCESSIBILITY_NO
            contentDescription = if (toggle != null) title else null
            if (toggle != null) {
                // a tap or a drag only asks: the row shows what was stored
                setOnCheckedChangeListener { button, now ->
                    if (now != (checked == true)) {
                        button.isChecked = checked == true
                        toggle()
                    }
                }
            }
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
                if (checked == null || toggle != null) return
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
    }
}
