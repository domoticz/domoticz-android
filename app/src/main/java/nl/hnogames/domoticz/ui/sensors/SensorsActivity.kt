package nl.hnogames.domoticz.ui.sensors

import nl.hnogames.domoticz.ui.message.AppMessage
import nl.hnogames.domoticz.ui.message.AppMessages
import nl.hnogames.domoticz.ui.message.MessageKind
import android.content.SharedPreferences
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.os.Build
import android.os.PowerManager
import android.os.Bundle
import android.os.SystemClock
import android.view.Menu
import android.view.MenuItem
import android.view.View
import androidx.appcompat.widget.SearchView
import androidx.appcompat.widget.Toolbar
import androidx.lifecycle.ViewModelProvider
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.work.WorkManager
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.app.AppCompatAssistActivity
import nl.hnogames.domoticz.billing.EntitlementRepository
import nl.hnogames.domoticz.billing.PremiumChange
import nl.hnogames.domoticz.permissions.Feature
import nl.hnogames.domoticz.permissions.LocalNetwork
import nl.hnogames.domoticz.permissions.PermissionGate
import nl.hnogames.domoticz.permissions.PermissionManager
import nl.hnogames.domoticz.sensors.source.WatchChoice
import nl.hnogames.domoticz.sensors.source.WatchLine
import nl.hnogames.domoticz.sensors.source.WatchSearch
import nl.hnogames.domoticz.sensors.AddressVerdict
import nl.hnogames.domoticz.sensors.GateFacts
import nl.hnogames.domoticz.sensors.HealthGroup
import nl.hnogames.domoticz.sensors.health
import nl.hnogames.domoticz.sensors.source.HealthAvailability
import nl.hnogames.domoticz.sensors.source.HealthConnect
import nl.hnogames.domoticz.sensors.PhoneSensor
import nl.hnogames.domoticz.sensors.SensorBlock
import nl.hnogames.domoticz.sensors.SensorGate
import nl.hnogames.domoticz.sensors.needs
import nl.hnogames.domoticz.sensors.SensorActions
import nl.hnogames.domoticz.sensors.SensorCategory
import nl.hnogames.domoticz.sensors.SensorPolicy
import nl.hnogames.domoticz.sensors.SensorScheduler
import nl.hnogames.domoticz.sensors.SensorState
import nl.hnogames.domoticz.sensors.SensorStore
import nl.hnogames.domoticz.sensors.SensorWorker
import nl.hnogames.domoticz.sensors.ServerRecord
import nl.hnogames.domoticz.ui.dialog.ChoiceDialogFragment
import nl.hnogames.domoticz.ui.dialog.TextInputDialogFragment
import nl.hnogames.domoticz.ui.routines.RoutineConfirmDialog
import nl.hnogames.domoticz.ui.servers.ServerEditorActivity
import nl.hnogames.domoticz.ui.signin.SignInDialogFragment
import nl.hnogames.domoticz.utils.SharedPrefUtil
import nl.hnogames.domoticz.utils.UsefulBits
import nl.hnogames.domoticz.utils.PlayServices
import nl.hnogames.domoticzapi.Containers.ServerInfo
import nl.hnogames.domoticzapi.Utils.ServerMatch
import nl.hnogames.domoticzapi.Utils.ServerUtil
import nl.hnogames.domoticzapi.Utils.SessionUtil

/**
 * The phone sensors page. It only stores the user's choices and asks for a run; the worker does the rest, so that
 * nothing is lost when the page goes away.
 */
class SensorsActivity : AppCompatAssistActivity(), SensorsClicks {
    private lateinit var store: SensorStore
    private lateinit var removal: RemovalFlow
    private lateinit var manager: PermissionManager
    private lateinit var access: SensorAccess
    private lateinit var adapter: SensorsAdapter
    private lateinit var readings: SensorsViewModel
    private var noMatch = false
    private val taps = TapGuard<PhoneSensor>(SystemClock::elapsedRealtime)
    private val openings = TapGuard<Unit>(SystemClock::elapsedRealtime)

    /** The open groups and the searched text. */
    private var openGroups = setOf(SensorsRow.GROUP_ON)
    private var query = ""
    private var busy = SensorsBusy.NO

    /** The server which was picked while sending, until the user agrees to devices being made on it. */
    private var pendingId: String? = null
    private var pendingName: String? = null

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
        pendingId = savedInstanceState?.getString(STATE_PENDING_ID)
        pendingName = savedInstanceState?.getString(STATE_PENDING_NAME)

        savedInstanceState?.getStringArray(STATE_GROUPS)?.let { openGroups = it.toSet() }
        query = savedInstanceState?.getString(STATE_QUERY).orEmpty()

        store = SensorStore.of(this)
        readings = ViewModelProvider(this)[SensorsViewModel::class.java]
        readings.read.observe(this) { refresh() }
        readings.watches.observe(this) { refresh() }
        readings.health.observe(this) { refresh() }
        WatchChoiceSheet.listen(supportFragmentManager, this) { node ->
            store.chooseWatch(node)
            if (store.state()?.on == true) SensorScheduler.runNow(this)
            readings.expire()
            refresh()
        }
        manager = PermissionManager.forActivity(this) { feature, granted ->
            if (feature != Feature.LOCAL_NETWORK) access.permission(granted)
            if (store.state()?.on == true) SensorScheduler.runNow(this)
            refresh()
        }
        access = SensorAccess(this, store, manager, savedInstanceState, readings, ::allowed)
        access.listen()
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
        TextInputDialogFragment.listen(supportFragmentManager, this, NAME_SWITCH) { name -> switchServer(name.trim()) }
        removal = RemovalFlow(this) { refresh() }
        RoutineConfirmDialog.listen(supportFragmentManager, this) { action, payload ->
            if (removal.confirmed(action)) return@listen
            when (action) {
                RESET -> reset()
                GROUP_ON, GROUP_OFF ->
                    setGroup(SensorCategory.values().firstOrNull { it.name == payload }, action == GROUP_ON)
            }
        }
        WorkManager.getInstance(applicationContext)
            .getWorkInfosForUniqueWorkLiveData(SensorScheduler.ONCE_NAME)
            .observe(this) { work ->
                busy = SensorsModel.busy(work.map { it.state }, online())
                refresh()
            }
        SensorScheduler.apply(this)
        removal.listen()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(STATE_PENDING_ID, pendingId)
        outState.putString(STATE_PENDING_NAME, pendingName)
        outState.putStringArray(STATE_GROUPS, openGroups.toTypedArray())
        outState.putString(STATE_QUERY, query)
        access.save(outState)
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.menu_sensors, menu)
        val item = menu.findItem(R.id.search)
        val view = item.actionView as SearchView
        view.queryHint = getString(R.string.sensors_search)
        val kept = query
        if (kept.isNotEmpty()) {
            item.expandActionView()
            view.setQuery(kept, false)
            view.clearFocus()
        }
        view.setOnQueryTextListener(object : SearchView.OnQueryTextListener {
            override fun onQueryTextSubmit(text: String?): Boolean {
                view.clearFocus()
                return true
            }

            override fun onQueryTextChange(text: String?): Boolean {
                search(text.orEmpty())
                return true
            }
        })
        item.setOnActionExpandListener(object : MenuItem.OnActionExpandListener {
            override fun onMenuItemActionExpand(item: MenuItem) = true
            override fun onMenuItemActionCollapse(item: MenuItem): Boolean {
                search("")
                return true
            }
        })
        return true
    }

    private fun search(text: String) {
        if (text == query) return
        query = text
        refresh()
    }

    override fun group(id: String) {
        openGroups = if (id in openGroups) openGroups - id else openGroups + id
        refresh()
    }

    override fun onResume() {
        super.onResume()
        PremiumChange.watch(premiumChanged)
        preferences().registerOnSharedPreferenceChangeListener(stored)
        // the phone may have changed while the page was away
        readings.expire()
        if (usesWatch(store.state())) readings.findWatches()
        // it may have been changed in the settings of Health Connect
        readings.loadHealth()
        refresh()
    }

    private fun usesWatch(state: SensorState?): Boolean =
        SensorsModel.looksForWatches(state, EntitlementRepository.isPremium(), ::supported)

    private fun watchLine(state: SensorState?): String? {
        if (!usesWatch(state)) return null
        // turned on just now
        if (readings.watches.value == null) readings.findWatches()
        val search = readings.watches.value
        return when (val line = WatchChoice.line(store.watchNode(), search)) {
            null -> null
            WatchLine.Looking -> getString(R.string.sensors_watch_looking)
            WatchLine.Failed -> getString(R.string.sensors_watch_failed)
            WatchLine.NoneFound -> getString(R.string.sensors_watch_none)
            WatchLine.Away -> getString(R.string.sensors_status_watch_away)
            WatchLine.Unchosen -> getString(R.string.sensors_not_chosen)
            is WatchLine.Uses -> (search as? WatchSearch.Found)
                ?.let { WatchChoice.names(it.watches, getString(R.string.sensors_watch))[line.id] }
        }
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

    /** Those on which sensors can be set up. */
    private fun configured(): List<ServerInfo> = servers().filter(SensorsModel::isConfigured)

    private fun online(): Boolean {
        val connectivity = getSystemService(ConnectivityManager::class.java) ?: return true
        val capabilities = connectivity.getNetworkCapabilities(connectivity.activeNetwork) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private fun target(state: SensorState?, servers: List<ServerInfo>): ServerInfo? =
        SensorsModel.target(state?.server, servers)

    private fun change(change: (ServerRecord) -> ServerRecord) {
        val servers = servers()
        val target = target(store.state(), servers) ?: return
        store.update(target, servers, change)
    }

    private fun refresh() {
        val state = store.state()
        val servers = servers()
        val target = target(state, servers)
        val moment = SensorStore.moment(this)
        val consented = consented(state, servers)
        readings.openHealth(SensorsModel.openHealth(state, warned(state, servers), servers))
        // before the rows: a search which starts now tells the page again
        val watch = watchLine(state)
        val rows =
            SensorsModel.rows(
                state = state,
                record = target?.let { store.record(it, servers) },
                server = target?.serverName ?: state?.server?.name.orEmpty(),
                serverGone = state?.server != null && target == null,
                serverCount = servers.count(SensorsModel::isConfigured),
                paused = EntitlementRepository.isPaused(),
                unrestricted = unrestricted(),
                busy = busy,
                defaultPhoneName = Build.MODEL.orEmpty(),
                read = readings::seen,
                codeAwaited = codeAwaited(target),
                open = openGroups,
                query = query,
                name = { getString(SensorUi.of(it).name) },
                supported = ::supported,
                available = ::available,
                up = moment.up,
                boot = moment.boot,
                onWifi = SensorWorker.onWifi(this),
                blocked = { block(it, target, consented) },
                consented = consented,
                watch = watch,
            )
        adapter.submit(rows)
        // once, when a search turns up empty
        val none = SensorsRow.NoMatch in rows
        if (none && !noMatch) announce(getString(R.string.sensors_no_match))
        noMatch = none
        readings.want(adapter.sensors())
    }

    /** The server which the warning is about: the chosen one, else the only one there is. */
    private fun warned(state: SensorState?, servers: List<ServerInfo>): ServerInfo? =
        SensorsModel.serverToUse(state?.server, servers)

    private fun consented(state: SensorState?, servers: List<ServerInfo>): Boolean =
        warned(state, servers)?.let { SensorGate.consented(state?.consent, it, servers) } == true

    private fun block(sensor: PhoneSensor, target: ServerInfo?, consented: Boolean): SensorBlock? {
        val needs = sensor.needs
        if (!needs.private && needs.feature == null) return null
        // nothing is looked up for a sensor which needs no safe address
        val address = if (needs.private) target?.let(readings::address) else null
        val health = needs.health?.let { healthAsk(it.group) ?: return null }
        return SensorGate.block(
            needs,
            GateFacts(
                health?.consented ?: consented, health?.access?.facts(needs.health!!) ?: SensorAccess.facts(this, needs),
                address ?: AddressVerdict.SAFE,
            ),
        )
    }

    /** Null until Health Connect answered. */
    private fun healthAsk(group: HealthGroup): HealthAsk? {
        val access = readings.health.value ?: return null
        val state = store.state()
        val servers = servers()
        val server = warned(state, servers)
        return HealthAsk(access, server != null && state?.healthConsented(group, server, servers) == true)
    }

    /** All is allowed: the sensor which waited for that goes on. */
    private fun allowed(sensor: PhoneSensor?) {
        val state = store.state() ?: return
        if (sensor != null && !state.chosen(sensor)) turn(sensor, true)
        if (state.on) SensorScheduler.runNow(this)
        refresh()
    }

    /** Not offered in an app or on a phone without Health Connect. */
    private val healthAvailability by lazy {
        HealthConnect.link(this)?.availability() ?: HealthAvailability.UNSUPPORTED
    }

    private fun supported(sensor: PhoneSensor): Boolean = Build.VERSION.SDK_INT >= sensor.minApi &&
        SensorHardware.feature(sensor)?.let { packageManager.hasSystemFeature(it) } != false &&
        (!SensorHardware.needsPlayServices(sensor) || PlayServices.isAvailable(this)) &&
        (sensor.health == null || healthAvailability != HealthAvailability.UNSUPPORTED)

    private fun available(sensor: PhoneSensor): Boolean =
        sensor.feature?.let { PermissionGate.isAvailable(this, it) } != false

    private fun codeAwaited(server: ServerInfo?): Boolean =
        server != null && SessionUtil(this).isSignInAwaited(server.serverName)

    private fun addServer() = startActivity(ServerEditorActivity.intent(this))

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
        val target = SensorsModel.serverToUse(state.server, servers)
        if (servers.none(SensorsModel::isConfigured)) {
            offerServer()
        } else if (target == null) {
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
        askSetup(NAME_SETUP, target, state)
    }

    /** Says where devices are about to be made. Only OK is reported. */
    private fun askSetup(key: String, target: ServerInfo, state: SensorState) {
        TextInputDialogFragment.show(
            supportFragmentManager, key, key, getString(R.string.sensors_send_data),
            getString(R.string.sensors_setup, target.serverName), getString(R.string.sensors_phone_name),
            state.phoneName ?: Build.MODEL, requireNonBlank = true,
        )
    }

    /** While sending, a server without our devices is only taken after the setup question. */
    private fun changeServer(server: ServerInfo) {
        val state = store.state() ?: return
        val servers = servers()
        if (SensorsModel.asksSetup(state, server, servers) { store.record(it, servers) }) {
            pendingId = server.serverUniqueId
            pendingName = server.serverName.orEmpty()
            askSetup(NAME_SWITCH, server, state)
            return
        }
        store.setServer(server.serverUniqueId, server.serverName.orEmpty())
        if (state.on) SensorScheduler.runNow(this)
    }

    private fun switchServer(phoneName: String) {
        val server = ServerMatch.find(servers(), pendingId, pendingName) ?: return
        pendingId = null
        pendingName = null
        store.setServer(server.serverUniqueId, server.serverName.orEmpty())
        store.setPhoneName(phoneName)
        turnOn()
    }

    private fun reset() {
        if (store.state() != null) return
        store.reset()
        SensorScheduler.apply(this)
        refresh()
    }

    override fun resetStorage() {
        RoutineConfirmDialog.show(
            supportFragmentManager, RESET, "", getString(R.string.sensors_reset),
            getString(R.string.sensors_reset_question), getString(R.string.sensors_reset),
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
        if (!unrestricted() && store.takeBatteryHint()) {
            AppMessages.show(
                this,
                AppMessage(
                    getString(R.string.sensors_battery_hint), MessageKind.INFO, true,
                    getString(R.string.sensors_battery_settings), ::appSettings,
                ),
                findViewById(R.id.sensor_list),
            )
        }
        refresh()
    }

    private fun unrestricted(): Boolean =
        getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(packageName) == true

    override fun batterySettings() = appSettings()

    override fun dismissStopped() {
        store.dismissSilence()
        refresh()
    }

    private fun chooseServer(tag: String) {
        val servers = configured()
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
                val server = configured().getOrNull(index) ?: return
                if (tag == SERVER_SETUP) {
                    store.setServer(server.serverUniqueId, server.serverName.orEmpty())
                    askName()
                } else {
                    changeServer(server)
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
            SensorsSetting.FASTER -> {
                store.setFaster(!state.faster)
                SensorScheduler.apply(this)
                refresh()
            }
            SensorsSetting.WATCH -> {
                readings.findWatches()
                WatchChoiceSheet.show(supportFragmentManager)
            }
            SensorsSetting.BATTERY -> appSettings()
            SensorsSetting.RUNS -> SensorRunsDialog.show(supportFragmentManager)
            SensorsSetting.REMOVE -> removal.start(null)
            SensorsSetting.SEND_NOW -> {
                change(SensorActions::tryAgain)
                SensorScheduler.runNow(this, force = true)
                readings.expire()
                refresh()
            }
        }
    }

    private fun offerServer() =
        offer(getString(R.string.sensors_banner_no_server), R.string.sensors_add_server) { addServer() }

    private fun offer(text: String, label: Int, run: () -> Unit) = AppMessages.offer(
        findViewById(R.id.coordinatorLayout),
        AppMessage(text, MessageKind.INFO, true, getString(label), Runnable { run() }),
    )

    override fun sensor(sensor: PhoneSensor) {
        if (!taps.accept(sensor)) return
        val state = store.state() ?: return
        val on = !state.chosen(sensor)
        if (!SensorPolicy.mayChange(sensor, EntitlementRepository.isPremium(), on)) {
            val text = getString(SensorUi.of(sensor).name) + " " + getString(R.string.premium_feature)
            offer(text, R.string.upgrade) { upgrade() }
            return
        }
        if (on && !mayAsk(sensor, state)) return
        turn(sensor, on)
    }

    /** False while the warning or a permission is being asked for [sensor], which then stays off. */
    private fun mayAsk(sensor: PhoneSensor, state: SensorState): Boolean {
        val needs = sensor.needs
        if (!needs.private && needs.feature == null) return true
        val servers = servers()
        val server = warned(state, servers)
        if (server == null) {
            if (configured().isEmpty()) {
                offerServer()
            } else {
                chooseServer(SERVER_CHANGE)
            }
            return false
        }
        return access.ask(sensor, needs, server, servers)
    }

    private fun turn(sensor: PhoneSensor, on: Boolean) {
        val state = store.state() ?: return
        store.setChoice(sensor, on)
        if (on) change { SensorActions.turnedOn(it, sensor) }
        if (on && state.on) SensorScheduler.runNow(this)
        refresh()
        val spoken = getString(if (on) R.string.sensors_value_on else R.string.sensors_value_off)
        announce(getString(SensorUi.of(sensor).name) + ": " + spoken)
    }

    override fun details(sensor: PhoneSensor) {
        // a double tap would open the page twice
        if (openings.accept(Unit)) startActivity(SensorDetailActivity.intent(this, sensor))
    }

    override fun turnGroup(group: SensorCategory?, on: Boolean) {
        val state = store.state() ?: return
        val (sensors, asking) = groupSensors(group, on, state)
        if (sensors.isEmpty()) {
            if (asking > 0) {
                val view = findViewById<View>(R.id.coordinatorLayout)
                AppMessages.show(this, AppMessage(needPermission(asking).toString(), MessageKind.INFO, true), view)
            }
            return
        }
        if (!mayTurn(sensors, on)) return
        val server = target(state, servers())?.serverName
        val count = sensors.size
        val question = when {
            !on -> resources.getQuantityString(R.plurals.sensors_turn_off_question, count, count)
            server == null -> resources.getQuantityString(R.plurals.sensors_turn_on_question, count, count)
            else -> resources.getQuantityString(R.plurals.sensors_turn_on_question_server, count, count, server)
        }
        val message = if (asking > 0) question + "\n\n" + needPermission(asking) else question
        val title = getString(if (on) R.string.sensors_turn_on_all else R.string.sensors_turn_off_all)
        RoutineConfirmDialog.show(
            supportFragmentManager, if (on) GROUP_ON else GROUP_OFF, group?.name.orEmpty(), title, message, title,
        )
    }

    private fun needPermission(count: Int) =
        resources.getQuantityString(R.plurals.sensors_need_permission, count, count)

    /** Which sensors turning a group changes, and how many are left out as something is to be asked first. */
    private fun groupSensors(group: SensorCategory?, on: Boolean, state: SensorState): Pair<List<PhoneSensor>, Int> {
        val changed = SensorsModel.groupChange(group, on, state::chosen, ::supported)
        if (!on) return changed to 0
        val sensors = changed.filter(::available)
        val consented = consented(state, servers())
        val (ready, asking) = SensorsModel.withoutQuestions(
            sensors, consented, health = { needs -> needs.health?.let { healthAsk(it.group) } },
        ) { PermissionGate.isUsable(this, it) }
        return ready to asking.size
    }

    /** Nothing of a group is turned on while it holds a sensor which needs premium. */
    private fun mayTurn(sensors: List<PhoneSensor>, on: Boolean): Boolean {
        if (SensorsModel.mayChangeAll(sensors, EntitlementRepository.isPremium(), on)) return true
        upgrade()
        return false
    }

    private fun setGroup(group: SensorCategory?, on: Boolean) {
        val state = store.state() ?: return
        val sensors = groupSensors(group, on, state).first
        if (sensors.isEmpty() || !mayTurn(sensors, on)) return
        store.setChoices(sensors, on)
        if (on) change { record -> sensors.fold(record, SensorActions::turnedOn) }
        if (on && state.on) SensorScheduler.runNow(this)
        refresh()
        val spoken = getString(if (on) R.string.sensors_value_on else R.string.sensors_value_off)
        announce(getString(adapter.groupName(group)) + ": " + spoken)
    }

    @Suppress("DEPRECATION")
    private fun announce(text: String) =
        findViewById<View>(R.id.coordinatorLayout).announceForAccessibility(text)

    private fun upgrade() {
        UsefulBits.openPremiumAppStore(this) { refresh() }
    }

    override fun bannerMain(banner: SensorsBanner) {
        when (banner) {
            SensorsBanner.NO_SERVER -> return addServer()
            SensorsBanner.SIGN_IN -> {
                val target = target(store.state(), servers())
                if (target != null && codeAwaited(target)) return signIn(target)
                change(SensorActions::tryAgain)
            }
            SensorsBanner.OVERDUE -> return appSettings()
            SensorsBanner.PAUSED -> return upgrade()
            SensorsBanner.SERVER_GONE -> return chooseServer(SERVER_CHANGE)
            SensorsBanner.LOCAL_NETWORK -> return manager.request(Feature.LOCAL_NETWORK)
            SensorsBanner.CONFIRM_LOCATION -> {
                val servers = servers()
                val server = warned(store.state(), servers) ?: return
                if (access.ask(null, SensorAccess.LOCATION, server, servers)) allowed(null)
                return
            }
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
        // forced, so that a run which is going cannot put a pause back in front of this one
        SensorScheduler.runNow(this, force = true)
        refresh()
    }

    /** The app's page in the system settings, which leads to its battery use. Needs no permission. */
    private fun appSettings() {
        try {
            startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)),
            )
        } catch (e: ActivityNotFoundException) {
            // a device without that page
        }
    }

    /** The code prompt of the main screen, for the sensors' server. */
    private fun signIn(server: ServerInfo) {
        val fragments = supportFragmentManager
        if (fragments.isStateSaved || fragments.findFragmentByTag(SignInDialogFragment.TAG) != null) return
        SignInDialogFragment.of(server.serverName).show(fragments, SignInDialogFragment.TAG)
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
        const val NAME_SWITCH = "sensors_name_switch"
        const val GROUP_ON = "sensors_group_on"
        const val GROUP_OFF = "sensors_group_off"
        const val RESET = "sensors_reset"
        const val STATE_PENDING_ID = "pending_server_id"
        const val STATE_PENDING_NAME = "pending_server_name"
        const val STATE_GROUPS = "open_groups"
        const val STATE_QUERY = "query"
    }
}
