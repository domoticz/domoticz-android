package nl.hnogames.domoticz.permissions

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.content.Context
import android.content.Intent
import android.location.LocationManager
import android.net.Uri
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.view.LayoutInflater
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.appcompat.widget.Toolbar
import androidx.core.location.LocationManagerCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.color.MaterialColors
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.app.AppCompatAssistActivity
import nl.hnogames.domoticz.utils.SharedPrefUtil
import nl.hnogames.domoticz.utils.UsefulBits

/**
 * One screen with every permission the app can use: whether the feature is on, whether it may run, a
 * "Fix" button, plus the device settings that make features unreliable (location services, Bluetooth,
 * battery optimisation). Re-evaluated on every resume, so it follows changes made in the system settings.
 */
class PermissionsSettingsActivity : AppCompatAssistActivity() {
    private lateinit var manager: PermissionManager
    private lateinit var adapter: RowAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        val prefs = SharedPrefUtil(this)
        if (!UsefulBits.isEmpty(prefs.displayLanguage)) UsefulBits.setDisplayLanguage(this, prefs.displayLanguage)
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_permissions)
        setSupportActionBar(findViewById<Toolbar>(R.id.toolbar))
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        setTitle(R.string.perm_overview_title)

        manager = PermissionManager.forActivity(this) { _, _ -> refresh() }
        adapter = RowAdapter()
        findViewById<RecyclerView>(R.id.permission_list).apply {
            layoutManager = LinearLayoutManager(this@PermissionsSettingsActivity)
            adapter = this@PermissionsSettingsActivity.adapter
        }
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == android.R.id.home) {
            finish()
            return true
        }
        return super.onOptionsItemSelected(item)
    }

    private sealed class Row {
        data class Header(@StringRes val title: Int) : Row()
        data class Item(
            @DrawableRes val icon: Int,
            val title: String,
            val status: String,
            val warning: Boolean,
            @StringRes val actionLabel: Int?,
            val action: () -> Unit
        ) : Row()
    }

    private fun refresh() {
        val rows = ArrayList<Row>()
        rows += Row.Header(R.string.perm_section_features)
        for (feature in Feature.values()) {
            featureRow(feature)?.let { rows += it }
        }
        rows += Row.Header(R.string.perm_section_system)
        rows += systemRows()
        adapter.submit(rows)
    }

    private fun featureRow(feature: Feature): Row.Item? {
        val spec = PermissionGate.spec(feature)
        val status = PermissionGate.status(this, feature, this)
        if (status == FeatureStatus.NOT_APPLICABLE || !PermissionGate.isAvailable(this, feature)) return null
        val enabled = PermissionReconciler.isEnabled(this, feature)
        if (!hasRow(feature, enabled)) return null
        val name = getString(PermissionReconciler.nameOf(feature))

        val text: String
        var warning = false
        var action: Int? = null
        when {
            status.isUsable && PermissionGate.isBackgroundMissing(this, feature) -> {
                // Works, but only while the app is open (optional background location)
                text = getString(R.string.perm_status_foreground_only)
                action = R.string.perm_allow_always
            }
            status.isUsable -> text = getString(if (enabled) R.string.perm_status_active else R.string.perm_status_allowed)
            enabled -> {
                text = getString(R.string.perm_paused_needs, getString(PermissionReconciler.missingLabel(this, feature)))
                warning = true
                action = R.string.perm_fix
            }
            status == FeatureStatus.PARTIAL && PermissionGate.hasForeground(this, feature) -> {
                text = getString(R.string.perm_status_foreground_only)
                action = R.string.perm_allow_always
            }
            else -> {
                text = getString(R.string.perm_status_not_allowed)
                action = R.string.perm_fix
            }
        }
        // what the location is collected for is told here too, as Android 8 and 9 have no step of their own for it
        val told = if (feature == Feature.SENSOR_LOCATION) text + "\n\n" + getString(spec.disclosure) else text
        return Row.Item(spec.icon, name, told, warning, action) { manager.request(feature) }
    }

    @SuppressLint("BatteryLife")
    private fun systemRows(): List<Row> {
        val rows = ArrayList<Row>()

        val locationManager = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val locationOn = LocationManagerCompat.isLocationEnabled(locationManager)
        rows += Row.Item(
            R.drawable.my_location_24px, getString(R.string.perm_sys_location_title),
            getString(if (locationOn) R.string.perm_sys_location_on else R.string.perm_sys_location_off),
            !locationOn && listOf(Feature.GEOFENCE, Feature.WIFI_TRIGGER, Feature.BEACON, Feature.LOCAL_SSID, Feature.SENSOR_LOCATION)
                .any { PermissionReconciler.isEnabled(this, it) },
            if (locationOn) null else R.string.perm_sys_open_settings
        ) { startSafely(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) }

        @Suppress("DEPRECATION")
        val bluetoothOn = BluetoothAdapter.getDefaultAdapter()?.isEnabled == true
        rows += Row.Item(
            R.drawable.bluetooth_24px, getString(R.string.perm_sys_bluetooth_title),
            getString(if (bluetoothOn) R.string.perm_sys_bluetooth_on else R.string.perm_sys_bluetooth_off),
            !bluetoothOn && listOf(Feature.BLUETOOTH_TRIGGER, Feature.BEACON).any { PermissionReconciler.isEnabled(this, it) },
            if (bluetoothOn) null else R.string.perm_sys_open_settings
        ) { startSafely(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) }

        val power = getSystemService(Context.POWER_SERVICE) as PowerManager
        val unrestricted = power.isIgnoringBatteryOptimizations(packageName)
        rows += Row.Item(
            R.drawable.battery_charging_90_24px, getString(R.string.perm_sys_battery_title),
            getString(if (unrestricted) R.string.perm_sys_battery_unrestricted else R.string.perm_sys_battery_optimised),
            false, R.string.perm_sys_open_settings
        ) {
            // A link to the settings list only: the app does not ask for the exemption itself
            if (!startSafely(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)))
                PermissionManager.openAppSettings(this)
        }
        return rows
    }

    private fun startSafely(intent: Intent): Boolean = try {
        startActivity(intent)
        true
    } catch (e: Exception) {
        false
    }

    private inner class RowAdapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        private var rows: List<Row> = emptyList()

        @SuppressLint("NotifyDataSetChanged")
        fun submit(newRows: List<Row>) {
            rows = newRows
            notifyDataSetChanged()
        }

        override fun getItemViewType(position: Int) = if (rows[position] is Row.Header) 0 else 1

        override fun getItemCount() = rows.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val inflater = LayoutInflater.from(parent.context)
            return if (viewType == 0) object : RecyclerView.ViewHolder(inflater.inflate(R.layout.item_permission_header, parent, false)) {}
            else object : RecyclerView.ViewHolder(inflater.inflate(R.layout.item_permission_row, parent, false)) {}
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            val view = holder.itemView
            when (val row = rows[position]) {
                is Row.Header -> (view as TextView).setText(row.title)
                is Row.Item -> {
                    view.findViewById<ImageView>(R.id.row_icon).setImageResource(row.icon)
                    view.findViewById<TextView>(R.id.row_title).text = row.title
                    view.findViewById<TextView>(R.id.row_status).text = row.status
                    val card = view as MaterialCardView
                    card.setCardBackgroundColor(
                        MaterialColors.getColor(card, if (row.warning) com.google.android.material.R.attr.colorErrorContainer else R.attr.listviewRowBackground)
                    )
                    view.findViewById<MaterialButton>(R.id.row_action).apply {
                        if (row.actionLabel == null) {
                            visibility = View.GONE
                        } else {
                            visibility = View.VISIBLE
                            setText(row.actionLabel)
                            setOnClickListener { row.action() }
                        }
                    }
                }
            }
        }
    }
}

/** The location of the phone sensors is only listed while one of them is on. */
internal fun hasRow(feature: Feature, enabled: Boolean): Boolean = enabled || !isSensorFeature(feature)
