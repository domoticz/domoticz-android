package nl.hnogames.domoticz.ui.sensors

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.Bundle
import android.view.MenuItem
import android.view.View
import android.widget.RadioGroup
import android.widget.TextView
import androidx.appcompat.widget.Toolbar
import androidx.lifecycle.ViewModelProvider
import com.google.android.material.materialswitch.MaterialSwitch
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.app.AppCompatAssistActivity
import nl.hnogames.domoticz.sensors.PhoneSensor
import nl.hnogames.domoticz.sensors.SensorScheduler
import nl.hnogames.domoticz.sensors.SensorWorker
import nl.hnogames.domoticz.sensors.SensorStore
import nl.hnogames.domoticz.ui.routines.RoutineConfirmDialog
import nl.hnogames.domoticz.utils.SharedPrefUtil
import nl.hnogames.domoticz.utils.UsefulBits
import nl.hnogames.domoticzapi.Utils.ServerUtil

/** One sensor: what it says now, its device and how it is sent. */
class SensorDetailActivity : AppCompatAssistActivity() {
    private lateinit var store: SensorStore
    private lateinit var sensor: PhoneSensor
    private lateinit var readings: SensorsViewModel
    private lateinit var removal: RemovalFlow

    // kept here: the preferences only hold it weakly
    private val stored = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> refresh() }

    override fun onCreate(savedInstanceState: Bundle?) {
        val prefs = SharedPrefUtil(this)
        if (!UsefulBits.isEmpty(prefs.displayLanguage)) UsefulBits.setDisplayLanguage(this, prefs.displayLanguage)
        super.onCreate(savedInstanceState)
        val id = intent.getStringExtra(EXTRA_SENSOR)
        store = SensorStore.of(this)
        val asked = PhoneSensor.values().firstOrNull { it.id == id }
        if (asked == null || store.state() == null) {
            finish()
            return
        }
        sensor = asked
        setContentView(R.layout.activity_sensor_detail)
        setSupportActionBar(findViewById<Toolbar>(R.id.toolbar))
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        val ui = SensorUi.of(sensor)
        setTitle(ui.name)
        text(R.id.sensor_name, getString(ui.name))
        text(R.id.sensor_premium, if (sensor.premium) getString(R.string.sensors_premium) else null)
        text(R.id.sensor_note, ui.note?.let(::getString))
        // only numbers have an amount they change by
        findViewById<View>(R.id.change_card).visibility = if (sensor.threshold != null) View.VISIBLE else View.GONE
        findViewById<View>(R.id.wifi_card).visibility = if (sensor.mayWaitForWifi) View.VISIBLE else View.GONE

        readings = ViewModelProvider(this)[SensorsViewModel::class.java]
        readings.read.observe(this) { refresh() }
        removal = RemovalFlow(this) { refresh() }
        RoutineConfirmDialog.listen(supportFragmentManager, this) { action, _ -> removal.confirmed(action) }
        removal.listen()
        findViewById<View>(R.id.remove).setOnClickListener { removal.start(sensor) }
        findViewById<RadioGroup>(R.id.change_group).setOnCheckedChangeListener { _, checked ->
            val factor = factors[checked] ?: return@setOnCheckedChangeListener
            val options = store.state()?.options(sensor) ?: return@setOnCheckedChangeListener
            if (options.factor != factor) store.setOptions(sensor, options.copy(factor = factor))
        }
        findViewById<MaterialSwitch>(R.id.wifi_only).setOnCheckedChangeListener { _, on ->
            val options = store.state()?.options(sensor) ?: return@setOnCheckedChangeListener
            if (options.wifiOnly == on) return@setOnCheckedChangeListener
            store.setOptions(sensor, options.copy(wifiOnly = on))
            // what was held back goes now
            if (!on && store.state()?.on == true) SensorScheduler.runNow(this)
        }
    }

    override fun onResume() {
        super.onResume()
        getSharedPreferences(SensorStore.FILE, MODE_PRIVATE).registerOnSharedPreferenceChangeListener(stored)
        readings.expire()
        refresh()
    }

    override fun onPause() {
        getSharedPreferences(SensorStore.FILE, MODE_PRIVATE).unregisterOnSharedPreferenceChangeListener(stored)
        super.onPause()
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == android.R.id.home) {
            finish()
            return true
        }
        return super.onOptionsItemSelected(item)
    }

    private fun refresh() {
        val state = store.state() ?: return
        val servers = ServerUtil(this).serverList.orEmpty()
        val device = SensorsModel.target(state.server, servers)
            ?.let { store.record(it, servers) }?.devices?.get(sensor)

        val seen = readings.seen(sensor)
        text(
            R.id.value_now,
            when {
                seen == null -> ""
                seen.value == null -> getString(R.string.sensors_no_reading)
                else -> SensorText.value(this, sensor, seen.value)
            },
        )
        text(
            R.id.value_sent,
            if (SensorsModel.waitsForWifi(
                    state, sensor, device, seen?.value, SensorWorker.onWifi(this), System.currentTimeMillis(),
                )
            ) {
                getString(R.string.sensors_waiting_wifi)
            } else {
                device?.sent?.let { SensorText.ago(it.at).toString() } ?: getString(R.string.sensors_not_yet)
            },
        )
        text(R.id.value_device, device?.takeIf { it.ref != null }?.name ?: getString(R.string.sensors_not_yet))
        findViewById<View>(R.id.remove).visibility = if (device?.ref != null) View.VISIBLE else View.GONE

        val options = state.options(sensor)
        factors.entries.firstOrNull { it.value == options.factor }?.let {
            findViewById<RadioGroup>(R.id.change_group).check(it.key)
        }
        findViewById<MaterialSwitch>(R.id.wifi_only).isChecked = options.wifiOnly
        readings.want(listOf(sensor))
    }

    private fun text(id: Int, value: String?) = findViewById<TextView>(id).run {
        text = value
        visibility = if (value == null) View.GONE else View.VISIBLE
    }

    companion object {
        private const val EXTRA_SENSOR = "sensor"
        private val factors =
            mapOf(R.id.change_default to 1, R.id.change_double to 2, R.id.change_fivefold to 5)

        fun intent(context: Context, sensor: PhoneSensor): Intent =
            Intent(context, SensorDetailActivity::class.java).putExtra(EXTRA_SENSOR, sensor.id)
    }
}
