package nl.hnogames.domoticz.ui.sensors

import android.content.SharedPreferences
import android.os.Build
import android.os.Bundle
import android.view.MenuItem
import android.view.View
import androidx.appcompat.widget.Toolbar
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.google.android.material.snackbar.Snackbar
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.app.AppCompatAssistActivity
import nl.hnogames.domoticz.billing.EntitlementRepository
import nl.hnogames.domoticz.billing.PremiumChange
import nl.hnogames.domoticz.permissions.Feature
import nl.hnogames.domoticz.permissions.LocalNetwork
import nl.hnogames.domoticz.permissions.PermissionGate
import nl.hnogames.domoticz.permissions.PermissionManager
import nl.hnogames.domoticz.sensors.PhoneSensor
import nl.hnogames.domoticz.sensors.SensorActions
import nl.hnogames.domoticz.sensors.SensorEncoder
import nl.hnogames.domoticz.sensors.SensorPolicy
import nl.hnogames.domoticz.sensors.SensorScheduler
import nl.hnogames.domoticz.sensors.SensorState
import nl.hnogames.domoticz.sensors.SensorStore
import nl.hnogames.domoticz.sensors.ServerRecord
import nl.hnogames.domoticz.sensors.source.AndroidPhoneSource
import nl.hnogames.domoticz.sensors.source.SensorReader
import nl.hnogames.domoticz.ui.dialog.ChoiceDialogFragment
import nl.hnogames.domoticz.ui.dialog.TextInputDialogFragment
import nl.hnogames.domoticz.utils.SharedPrefUtil
import nl.hnogames.domoticz.utils.UsefulBits
import nl.hnogames.domoticzapi.Containers.ServerInfo
import nl.hnogames.domoticzapi.Utils.ServerMatch
import nl.hnogames.domoticzapi.Utils.ServerUtil

/**
 * The phone sensors page. It only stores the user's choices and asks for a run; the worker does the rest, so that
 * nothing is lost when the page goes away.
 */
class SensorsActivity : AppCompatAssistActivity(), SensorsClicks {
    private lateinit var store: SensorStore
    private lateinit var manager: PermissionManager
    private lateinit var adapter: SensorsAdapter
    private lateinit var reader: SensorReader
    private var busy = SensorsBusy.NO

    private val premiumChanged = Runnable { refresh() }

    // kept here: the preferences only hold it weakly
    private val stored = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> refresh() }

    override fun onCreate(savedInstanceState: Bundle?) {
        val prefs = SharedPrefUtil(this)
        if (!UsefulBits.isEmpty(prefs.displayLanguage)) UsefulBits.setDisplayLanguage(this, prefs.displayLanguage)
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_sensors)
        setSupportActionBar(findViewById<Toolbar>(R.id.toolbar))
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        setTitle(R.string.sensors_title)

        store = SensorStore.of(this)
        reader = SensorReader(AndroidPhoneSource(applicationContext))
        manager = PermissionManager.forActivity(this) { _, _ ->
            if (store.state()?.on == true) SensorScheduler.runNow(this)
            refresh()
        }
        adapter = SensorsAdapter(this)
        findViewById<RecyclerView>(R.id.sensor_list).apply {
            layoutManager = LinearLayoutManager(this@SensorsActivity)
            adapter = this@SensorsActivity.adapter
            itemAnimator = null
        }

        ChoiceDialogFragment.listen(supportFragmentManager, this, ::chosen)
        TextInputDialogFragment.listen(supportFragmentManager, this, NAME_SETUP) { name ->
            store.setPhoneName(name.trim())
            turnOn()
        }
        TextInputDialogFragment.listen(supportFragmentManager, this, NAME_CHANGE) { name ->
            store.setPhoneName(name.trim())
            refresh()
        }
        WorkManager.getInstance(applicationContext)
            .getWorkInfosForUniqueWorkLiveData(SensorScheduler.ONCE_NAME)
            .observe(this) { work ->
                busy = when {
                    work.any { it.state == WorkInfo.State.RUNNING } -> SensorsBusy.RUNNING
                    work.any { !it.state.isFinished } -> SensorsBusy.WAITING
                    else -> SensorsBusy.NO
                }
                refresh()
            }
        SensorScheduler.apply(this)
    }

    override fun onResume() {
        super.onResume()
        PremiumChange.watch(premiumChanged)
        preferences().registerOnSharedPreferenceChangeListener(stored)
        refresh()
    }

    override fun onPause() {
        PremiumChange.unwatch(premiumChanged)
        preferences().unregisterOnSharedPreferenceChangeListener(stored)
        super.onPause()
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == android.R.id.home) {
            finish()
            return true
        }
        return super.onOptionsItemSelected(item)
    }

    private fun preferences() = getSharedPreferences(SensorStore.FILE, MODE_PRIVATE)

    private fun servers(): List<ServerInfo> = ServerUtil(this).serverList.orEmpty()

    private fun target(state: SensorState?, servers: List<ServerInfo>): ServerInfo? =
        state?.server?.let { ServerMatch.find(servers, it.id, it.name) }

    private fun change(change: (ServerRecord) -> ServerRecord) {
        val servers = servers()
        val target = target(store.state(), servers) ?: return
        store.update(target, servers, change)
    }

    private fun refresh() {
        val state = store.state()
        val servers = servers()
        val target = target(state, servers)
        adapter.submit(
            SensorsModel.rows(
                state = state,
                record = target?.let { store.record(it, servers) },
                server = target?.serverName ?: state?.server?.name.orEmpty(),
                serverGone = state?.server != null && target == null,
                serverCount = servers.size,
                paused = EntitlementRepository.isPaused(),
                busy = busy,
                defaultPhoneName = Build.MODEL.orEmpty(),
                read = { sensor -> reader.read(sensor)?.let { SensorEncoder.encode(sensor, it) } },
            ),
        )
    }

    /** Turning on: the server first, then the name its devices get. */
    override fun master() {
        val state = store.state() ?: return
        if (state.on) {
            store.setOn(false)
            SensorScheduler.apply(this)
            refresh()
            return
        }
        val servers = servers()
        val target = target(state, servers) ?: servers.singleOrNull()
        if (target == null) {
            chooseServer(SERVER_SETUP)
        } else {
            store.setServer(target.serverUniqueId, target.serverName.orEmpty())
            askName()
        }
    }

    private fun askName() {
        val servers = servers()
        val state = store.state() ?: return
        val target = target(state, servers) ?: return
        // fixed once the hardware was made
        if (store.record(target, servers)?.hardwareName != null) {
            turnOn()
            return
        }
        TextInputDialogFragment.show(
            supportFragmentManager, NAME_SETUP, NAME_SETUP, getString(R.string.sensors_send_data),
            getString(R.string.sensors_setup, target.serverName), getString(R.string.sensors_phone_name),
            state.phoneName ?: Build.MODEL, requireNonBlank = true,
        )
    }

    private fun turnOn() {
        store.setOn(true)
        change(SensorActions::tryAgain)
        SensorScheduler.apply(this)
        SensorScheduler.runNow(this)
        val target = target(store.state(), servers())
        if (target != null && !PermissionGate.isUsable(this, Feature.LOCAL_NETWORK) &&
            LocalNetwork.usesLocalNetwork(target)
        ) {
            manager.request(Feature.LOCAL_NETWORK)
        }
        refresh()
    }

    private fun chooseServer(tag: String) {
        val servers = servers()
        if (servers.isEmpty()) return
        val current = target(store.state(), servers)
        ChoiceDialogFragment.show(
            supportFragmentManager, tag, getString(R.string.sensors_server), servers.map { it.serverName.orEmpty() },
            intArrayOf(servers.indexOf(current)), false,
        )
    }

    private fun chosen(tag: String, indices: IntArray) {
        val index = indices.firstOrNull() ?: return
        when (tag) {
            SERVER_SETUP, SERVER_CHANGE -> {
                val server = servers().getOrNull(index) ?: return
                store.setServer(server.serverUniqueId, server.serverName.orEmpty())
                if (tag == SERVER_SETUP) {
                    askName()
                } else if (store.state()?.on == true) {
                    SensorScheduler.runNow(this)
                }
            }
            INTERVAL -> {
                store.setInterval(SensorStore.INTERVALS.getOrNull(index) ?: return)
                SensorScheduler.apply(this)
            }
            FOUND -> {
                change { record ->
                    record.found.getOrNull(index)?.let { SensorActions.continueWith(record, it) } ?: record
                }
                SensorScheduler.runNow(this)
            }
        }
        refresh()
    }

    override fun setting(setting: SensorsSetting) {
        val state = store.state() ?: return
        when (setting) {
            SensorsSetting.SERVER -> chooseServer(SERVER_CHANGE)
            SensorsSetting.PHONE_NAME -> TextInputDialogFragment.show(
                supportFragmentManager, NAME_CHANGE, NAME_CHANGE, getString(R.string.sensors_phone_name),
                getString(R.string.sensors_phone_name_note), getString(R.string.sensors_phone_name),
                state.phoneName ?: Build.MODEL, requireNonBlank = true,
            )
            SensorsSetting.INTERVAL -> ChoiceDialogFragment.show(
                supportFragmentManager, INTERVAL, getString(R.string.sensors_interval),
                SensorStore.INTERVALS.map { getString(SensorsAdapter.intervalName(it)) },
                intArrayOf(SensorStore.INTERVALS.indexOf(state.intervalMinutes)), false,
            )
            SensorsSetting.SEND_NOW -> {
                change(SensorActions::tryAgain)
                SensorScheduler.runNow(this, force = true)
            }
        }
    }

    override fun sensor(sensor: PhoneSensor) {
        val state = store.state() ?: return
        val on = !state.chosen(sensor)
        if (!SensorPolicy.mayChange(sensor, EntitlementRepository.isPremium(), on)) {
            val text = getString(SensorsAdapter.name(sensor)) + " " + getString(R.string.premium_feature)
            Snackbar.make(findViewById<View>(R.id.coordinatorLayout), text, Snackbar.LENGTH_LONG)
                .setAction(R.string.upgrade) { upgrade() }
                .show()
            return
        }
        store.setChoice(sensor, on)
        if (on && state.on) SensorScheduler.runNow(this)
        refresh()
    }

    private fun upgrade() {
        UsefulBits.openPremiumAppStore(this) { refresh() }
    }

    override fun bannerMain(banner: SensorsBanner) {
        when (banner) {
            SensorsBanner.PAUSED -> return upgrade()
            SensorsBanner.SERVER_GONE -> return chooseServer(SERVER_CHANGE)
            SensorsBanner.LOCAL_NETWORK -> return manager.request(Feature.LOCAL_NETWORK)
            SensorsBanner.EXISTING_PHONE -> {
                val servers = servers()
                val target = target(store.state(), servers) ?: return
                val found = store.record(target, servers)?.found.orEmpty()
                if (found.size > 1) {
                    ChoiceDialogFragment.show(
                        supportFragmentManager, FOUND, getString(R.string.sensors_continue), found.map { it.name },
                        intArrayOf(), false,
                    )
                    return
                }
                change { record ->
                    record.found.singleOrNull()?.let { SensorActions.continueWith(record, it) } ?: record
                }
            }
            SensorsBanner.HARDWARE_UNKNOWN -> change { SensorActions.startOver() }
            else -> change(SensorActions::tryAgain)
        }
        SensorScheduler.runNow(this)
        refresh()
    }

    override fun bannerOther(banner: SensorsBanner) {
        if (banner == SensorsBanner.PAUSED) {
            UsefulBits.RestoreSubscriptions(this) { refresh() }
            return
        }
        change(SensorActions::addAsNewPhone)
        SensorScheduler.runNow(this)
        refresh()
    }

    override fun createAgain(sensor: PhoneSensor) {
        change { SensorActions.createAgain(it, sensor) }
        SensorScheduler.runNow(this)
        refresh()
    }

    private companion object {
        const val SERVER_SETUP = "sensors_server_setup"
        const val SERVER_CHANGE = "sensors_server"
        const val INTERVAL = "sensors_interval"
        const val FOUND = "sensors_found"
        const val NAME_SETUP = "sensors_name_setup"
        const val NAME_CHANGE = "sensors_name"
    }
}
