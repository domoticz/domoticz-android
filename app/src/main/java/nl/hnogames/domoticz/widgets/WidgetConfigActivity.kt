package nl.hnogames.domoticz.widgets

import nl.hnogames.domoticz.ui.message.AppMessages
import nl.hnogames.domoticz.ui.message.MessageKind
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.button.MaterialButton
import com.google.android.material.progressindicator.LinearProgressIndicator
import com.google.android.material.textfield.MaterialAutoCompleteTextView
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.routines.engine.OldPin
import nl.hnogames.domoticz.utils.DeviceIconBinder
import nl.hnogames.domoticz.helpers.StaticHelper
import nl.hnogames.domoticz.theme.ThemeManager
import nl.hnogames.domoticz.ui.PasswordDialog
import nl.hnogames.domoticz.ui.dialog.DevicePickerFilter
import nl.hnogames.domoticz.ui.dialog.DialogFactory
import nl.hnogames.domoticz.ui.device.detail.GraphRange
import nl.hnogames.domoticz.ui.dialog.DevicePickerRow
import nl.hnogames.domoticz.utils.InsetsUtil
import nl.hnogames.domoticz.utils.SharedPrefUtil
import nl.hnogames.domoticz.utils.UsefulBits
import nl.hnogames.domoticz.widgets.data.WidgetEntity
import nl.hnogames.domoticz.widgets.data.WidgetStore
import nl.hnogames.domoticzapi.Containers.DevicesInfo
import nl.hnogames.domoticzapi.Containers.SceneInfo
import nl.hnogames.domoticzapi.Containers.ServerInfo
import nl.hnogames.domoticzapi.Interfaces.DevicesReceiver
import nl.hnogames.domoticzapi.Interfaces.ScenesReceiver

/**
 * Widget setup: pick a server (multi-server only), then a device, scene or group. Also the reconfigure screen of an
 * existing widget, which then starts on its current server and entity. RESULT_CANCELED until the pick is saved.
 */
class WidgetConfigActivity : AppCompatActivity() {
    private var widgetId = AppWidgetManager.INVALID_APPWIDGET_ID
    private var existing: WidgetEntity? = null

    /** Set up for the graph widget provider: sensors with a graph and a range, no passcode. */
    private var graphMode = false
    private var range = GraphRange.DAY
    private lateinit var rangeButton: MaterialButton

    private lateinit var progress: LinearProgressIndicator
    private lateinit var upsell: View
    private lateinit var serverLayout: TextInputLayout
    private lateinit var serverInput: MaterialAutoCompleteTextView
    private lateinit var searchLayout: TextInputLayout
    private lateinit var searchInput: TextInputEditText
    private lateinit var list: RecyclerView
    private lateinit var stateGroup: View
    private lateinit var stateText: TextView
    private lateinit var retry: View
    private lateinit var save: MaterialButton

    private var servers: List<ServerInfo> = emptyList()
    private var server: ServerInfo? = null
    private var initialServer: ServerInfo? = null
    private var storedPickApplies = false
    private var preselectPending = true

    private var items: List<ConfigItem> = emptyList()
    private var rows: List<DevicePickerRow> = emptyList()
    private var shown: List<DevicePickerRow> = emptyList()

    /** Position in [items] of the pick, -1 for none. */
    private var selected = -1
    private var password: String? = null
    private var loadGeneration = 0
    private val adapter = ItemAdapter()

    override fun onCreate(savedInstanceState: Bundle?) {
        // Selected theme (Scoop themes, Dynamic when chosen) before the window is created, as the other activities do
        ThemeManager.apply(this)
        enableEdgeToEdge()
        ThemeManager.updateStatusBarContrast(this)
        super.onCreate(savedInstanceState)

        setResult(RESULT_CANCELED)
        setContentView(R.layout.widget_config)
        InsetsUtil.padFullScreenForm((findViewById<ViewGroup>(android.R.id.content)).getChildAt(0))

        widgetId = intent.extras?.getInt(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
            ?: AppWidgetManager.INVALID_APPWIDGET_ID
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }

        graphMode = WidgetConfigModel.isGraphProvider(
            AppWidgetManager.getInstance(this).getAppWidgetInfo(widgetId)?.provider?.className
        )
        findViewById<MaterialToolbar>(R.id.toolbar).setNavigationOnClickListener { finish() }
        progress = findViewById(R.id.progress_bar)
        upsell = findViewById(R.id.upsell_group)
        serverLayout = findViewById(R.id.server_layout)
        serverInput = findViewById(R.id.server_input)
        searchLayout = findViewById(R.id.search_layout)
        searchInput = findViewById(R.id.item_search)
        list = findViewById(R.id.item_list)
        stateGroup = findViewById(R.id.state_group)
        stateText = findViewById(R.id.state_text)
        retry = findViewById(R.id.btn_retry)
        save = findViewById(R.id.btn_save)
        rangeButton = findViewById(R.id.btn_range)
        if (graphMode) {
            findViewById<TextView>(R.id.subtitle).setText(R.string.widget_config_graph_subtitle)
            rangeButton.visibility = View.VISIBLE
            rangeButton.setOnClickListener { chooseRange() }
            updateRangeButton()
        }

        list.layoutManager = LinearLayoutManager(this)
        list.adapter = adapter
        InsetsUtil.padBottomForScrollingContent(list)
        save.setOnClickListener { saveConfiguration() }
        retry.setOnClickListener { server?.let { load(it) } }
        searchInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) = applyFilter()
        })
        findViewById<View>(R.id.btn_upgrade).setOnClickListener {
            UsefulBits.openPremiumAppStore(this) { premium ->
                if (premium) {
                    WidgetUpdateHelper.requestImmediateReload(applicationContext)
                    if (isFinishing || isDestroyed) return@openPremiumAppStore
                    upsell.visibility = View.GONE
                    start()
                }
            }
        }

        // The current row, if this widget is being reconfigured (or the screen relaunched), then the premium gate
        progress.visibility = View.VISIBLE
        val app = applicationContext
        val id = widgetId
        WidgetStore.execute {
            val row = try {
                WidgetStore.dao(app).getWidget(id)
            } catch (e: Exception) {
                Log.e(TAG, "Reading the current widget row failed", e)
                null
            }
            WidgetStore.postMain {
                if (isFinishing || isDestroyed) return@postMain
                // a row of the other kind is a leftover of a reused id: it must not preselect anything
                existing = row?.takeIf { WidgetKind.isGraph(it.kind) == graphMode }
                if (graphMode) {
                    existing?.let { r -> GraphWidgetSpec.parse(r.customValue)?.let { range = it.range } }
                    updateRangeButton()
                }
                checkPremium()
            }
        }
    }

    /**
     * Widgets are premium only; the user is in the app, so wait for the entitlement lookup (5 s at most).
     * FREE: upsell, RESULT_CANCELED stays so no widget is placed or changed. UNKNOWN (offline, lookup failed or
     * timed out): configuring is allowed, so a paying user is never locked out.
     */
    private fun checkPremium() {
        WidgetEntitlement.resolve { status ->
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                if (WidgetGate.configBlocked(status)) {
                    progress.visibility = View.GONE
                    upsell.visibility = View.VISIBLE
                } else {
                    start()
                }
            }
        }
    }

    private fun start() {
        val serverUtil = StaticHelper.getServerUtil(this)
        val enabled: List<ServerInfo> = serverUtil.enabledServerList ?: emptyList()
        val active: ServerInfo? = serverUtil.activeServer
        val multi = SharedPrefUtil(this).isMultiServerEnabled
        val picker = WidgetConfigModel.showServerPicker(multi, enabled.size)
        // Without a picker the widget goes to the app's active server, as it always did
        servers = if (picker) enabled else listOfNotNull(active ?: enabled.firstOrNull())
        val index = WidgetConfigModel.initialServerIndex(servers, existing?.serverId, existing?.serverName, active)
        if (index < 0) {
            showState(getString(R.string.dialog_list_empty), false)
            return
        }
        initialServer = servers[index]
        storedPickApplies = WidgetConfigModel.storedPickApplies(servers, existing?.serverId, existing?.serverName)
        server = servers[index]
        if (picker) {
            val names = servers.map { it.serverName ?: getString(R.string.unknown) }
            serverInput.setSimpleItems(names.toTypedArray())
            serverInput.setText(names[index], false)
            serverInput.setOnItemClickListener { _, _, position, _ ->
                val chosen = servers.getOrNull(position) ?: return@setOnItemClickListener
                if (chosen !== server) {
                    server = chosen
                    load(chosen)
                }
            }
            serverLayout.visibility = View.VISIBLE
        } else {
            serverLayout.visibility = View.GONE
        }
        load(servers[index])
    }

    private fun load(target: ServerInfo) {
        val generation = ++loadGeneration
        selected = -1
        password = null
        save.isEnabled = false
        items = emptyList()
        rows = emptyList()
        shown = emptyList()
        adapter.notifyDataSetChanged()
        searchLayout.visibility = View.GONE
        stateGroup.visibility = View.GONE
        progress.visibility = View.VISIBLE

        val name = target.serverName ?: getString(R.string.unknown)
        val domoticz = try {
            WidgetDomoticz.forServer(this, target)
        } catch (e: Exception) {
            Log.e(TAG, "No connection for the chosen server", e)
            if (generation == loadGeneration) {
                progress.visibility = View.GONE
                showState(getString(R.string.widget_config_load_failed, name), true)
            }
            return
        }

        var devices: List<DevicesInfo>? = null
        var scenes: List<SceneInfo>? = null
        var devicesDone = false
        // a graph widget shows no scenes: do not ask for them
        var scenesDone = graphMode
        fun finishLoad() {
            if (generation != loadGeneration || !devicesDone || !scenesDone) return
            if (isFinishing || isDestroyed) return
            progress.visibility = View.GONE
            val d = devices
            if (d == null) {
                showState(getString(R.string.widget_config_load_failed, name), true)
                return
            }
            if (!graphMode && scenes == null) AppMessages.show(this, R.string.widget_config_scenes_failed, MessageKind.ERROR)
            // The scene endpoint is the source of scenes; scene rows in the device list only stand in when it failed
            val built = d.map { ConfigItem.fromDevice(it) }.filter { scenes == null || !it.isScene } +
                (scenes ?: emptyList()).map { ConfigItem.fromScene(it) }
            show(WidgetConfigModel.listFor(built, graphMode), target)
        }

        domoticz.getDevices(object : DevicesReceiver {
            override fun onReceiveDevices(mDevicesInfo: ArrayList<DevicesInfo>?) {
                devices = mDevicesInfo ?: ArrayList()
                devicesDone = true
                finishLoad()
            }

            override fun onReceiveDevice(device: DevicesInfo?) {}

            override fun onError(error: Exception?) {
                Log.e(TAG, "Loading devices failed", error)
                devicesDone = true
                finishLoad()
            }
        }, 0, null)
        if (!graphMode) domoticz.getScenes(object : ScenesReceiver {
            override fun onReceiveScenes(result: ArrayList<SceneInfo>?) {
                scenes = result ?: ArrayList()
                scenesDone = true
                finishLoad()
            }

            override fun onReceiveScene(scene: SceneInfo?) {}

            override fun onError(error: Exception?) {
                Log.e(TAG, "Loading scenes failed", error)
                scenesDone = true
                finishLoad()
            }
        })
    }

    private fun show(built: List<ConfigItem>, target: ServerInfo) {
        items = built
        rows = built.mapIndexed { pos, it -> DevicePickerRow(it.idx, it.name, it.type, pos) }
        searchInput.setText("")
        searchLayout.visibility = if (built.isEmpty()) View.GONE else View.VISIBLE

        // Reconfigure: the widget's current entity, once, and only on the server it is pinned to
        val current = existing
        if (preselectPending && target === initialServer && storedPickApplies && current != null) {
            preselectPending = false
            val pos = WidgetConfigModel.preselect(built, current.entityIdx, current.isScene)
            if (pos >= 0) {
                selected = pos
                password = WidgetCodes.open(current.password)?.takeIf { !graphMode && built[pos].isProtected && it.isNotEmpty() }
                save.isEnabled = true
                updateRangeButton()
            }
        }
        applyFilter()
        if (selected >= 0) {
            val at = shown.indexOfFirst { it.pos == selected }
            if (at >= 0) list.scrollToPosition(at)
        }
    }

    private fun applyFilter() {
        shown = DevicePickerFilter.filter(rows, searchInput.text?.toString().orEmpty())
        adapter.notifyDataSetChanged()
        when {
            rows.isEmpty() -> if (progress.visibility != View.VISIBLE && stateGroup.visibility != View.VISIBLE) {
                showState(getString(R.string.dialog_list_empty), false)
            }
            shown.isEmpty() -> showState(getString(R.string.device_picker_no_results), false)
            else -> stateGroup.visibility = View.GONE
        }
    }

    private fun showState(text: String, canRetry: Boolean) {
        stateText.text = text
        retry.visibility = if (canRetry) View.VISIBLE else View.GONE
        stateGroup.visibility = View.VISIBLE
    }

    private fun onItemClicked(position: Int) {
        val item = DevicePickerFilter.resolve(shown, position, items) ?: return
        val pos = shown[position].pos
        val target = server
        // a sensor graph is read-only: no passcode, whatever the device is protected with
        if (graphMode || !item.isProtected) {
            choose(pos, null)
            return
        }
        // The widget's stored passcode still applies to the entity it was typed for
        val current = existing
        if (pos == selected && !password.isNullOrEmpty()) return
        val stored = current?.takeIf { sameTarget(it, item, target) }?.let { WidgetCodes.open(it.password) }
        if (!stored.isNullOrEmpty()) {
            choose(pos, stored)
            return
        }
        val dialog = PasswordDialog(this, null)
        dialog.show()
        dialog.onDismissListener(object : PasswordDialog.DismissListener {
            // An empty passcode counts as a cancel
            override fun onDismiss(password: String?) {
                if (password.isNullOrEmpty()) return
                choose(pos, password)
            }
            override fun onCancel() {}
        })
    }

    /** Whether [item] on [target] is what the widget already shows, so its stored passcode applies. */
    private fun sameTarget(current: WidgetEntity, item: ConfigItem, target: ServerInfo?) =
        current.entityIdx == item.idx && current.isScene == item.isScene && target === initialServer && storedPickApplies

    private fun choose(pos: Int, pass: String?) {
        selected = pos
        password = pass
        save.isEnabled = true
        updateRangeButton()
        adapter.notifyDataSetChanged()
    }

    /** The range as far as the picked sensor has it (a week only exists for counters and rain), on the button; enabled once a sensor is picked. */
    private fun updateRangeButton() {
        if (!graphMode) return
        val item = items.getOrNull(selected)
        range = WidgetConfigModel.rangeHeld(item, range)
        rangeButton.text = getString(R.string.widget_config_graph_range, rangeLabel(range))
        rangeButton.isEnabled = item != null
    }

    private fun rangeLabel(r: GraphRange): String = getString(
        when (r) {
            GraphRange.DAY -> R.string.graph_range_day
            GraphRange.WEEK -> R.string.graph_range_week
            GraphRange.MONTH -> R.string.graph_range_month
            GraphRange.YEAR -> R.string.graph_range_year
        }
    )

    private fun chooseRange() {
        val ranges = WidgetConfigModel.graphRanges(items.getOrNull(selected))
        if (ranges.isEmpty()) return
        DialogFactory.singleChoiceImmediate(
            this, getString(R.string.widget_config_graph_range_title), ranges.map { rangeLabel(it) }, ranges.indexOf(range)
        ) { which ->
            ranges.getOrNull(which)?.let { range = it }
            updateRangeButton()
        }
    }

    private fun saveConfiguration() {
        val item = items.getOrNull(selected)
        val target = server
        if (item == null || target == null) {
            AppMessages.show(this, if (graphMode) R.string.widget_config_graph_pick_first else R.string.widget_config_pick_first, MessageKind.ERROR)
            return
        }
        val now = System.currentTimeMillis()
        val previous = existing
        val entity: WidgetEntity
        if (graphMode) {
            entity = WidgetConfigModel.graphEntity(widgetId, item, target, range, now, previous) ?: run {
                AppMessages.show(this, R.string.widget_config_save_failed, MessageKind.ERROR, true)
                return
            }
            Log.d(TAG, "Saving graph widget $widgetId: ${entity.entityName} (idx ${entity.entityIdx}) on ${entity.serverName}")
        } else {
            val pick = WidgetConfigModel.select(item, target, password)
            // Never log the passcode
            Log.d(TAG, "Saving widget $widgetId: ${pick.entityName} (idx ${pick.entityIdx}, scene ${pick.isScene}) on ${pick.serverName}")
            entity = WidgetEntity(
                widgetId, pick.entityIdx, pick.entityName, pick.entityType, pick.isScene,
                previous?.layoutStyle ?: "auto", previous?.themeStyle ?: "auto", now,
                WidgetCodes.toStore(
                    pick.password, previous?.password,
                    item.isProtected && previous != null && sameTarget(previous, item, target)
                ),
                WidgetConfigModel.keptCustomValue(previous, pick, OldPin.of(target))
            )
            entity.serverId = pick.serverId
            entity.serverName = pick.serverName
            if (pick.cacheJson != null) {
                // the picked row seeds the widget until the first refresh
                entity.cacheJson = pick.cacheJson
                entity.cachedAt = now
            }
        }
        val id = widgetId
        // One save at a time: a second tap must not queue another write
        save.isEnabled = false
        WidgetStore.save(this, entity) { saved ->
            if (isFinishing || isDestroyed) return@save
            val outcome = WidgetConfigModel.saveOutcome(saved)
            if (outcome.showError) {
                AppMessages.show(this, R.string.widget_config_save_failed, MessageKind.ERROR, true)
                save.isEnabled = outcome.enableSave
                return@save
            }
            // wrapped so setResult and finish always run, even if the update kick-off fails
            try {
                if (graphMode) WidgetRefresher.refresh(this, intArrayOf(id), null)
                else AppWidgetManager.getInstance(this)?.let { DomoticzWidget.updateAppWidget(this, it, id) }
                WidgetUpdateHelper.requestImmediateReload(applicationContext)
            } catch (e: Exception) {
                Log.e(TAG, "Error triggering widget update after save (widget will refresh on next cycle)", e)
            }
            setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id))
            finish()
        }
    }

    private inner class ItemAdapter : RecyclerView.Adapter<ItemAdapter.Holder>() {
        inner class Holder(view: View) : RecyclerView.ViewHolder(view) {
            val icon: ImageView = view.findViewById(R.id.device_icon)
            val name: TextView = view.findViewById(R.id.device_name)
            val type: TextView = view.findViewById(R.id.device_type)
            val check: ImageView = view.findViewById(R.id.check_indicator)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder =
            Holder(LayoutInflater.from(parent.context).inflate(R.layout.widget_device_list_item, parent, false))

        override fun getItemCount() = shown.size

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val row = shown[position]
            val item = items[row.pos]
            holder.name.text = item.name
            holder.type.text = if (item.type.isEmpty()) "${item.idx}" else "${item.idx} | ${item.type}"
            // the same icon as the app's rows and the widget, bound the way the app binds them
            val icon = item.icon
            if (icon != null) DeviceIconBinder.bind(holder.icon, icon, item.iconOn)
            else DeviceIconBinder.bind(holder.icon, if (item.isScene) R.drawable.ic_auto_scenes else R.drawable.ic_auto_lightbulb)
            holder.check.visibility = if (row.pos == selected) View.VISIBLE else View.GONE
            holder.itemView.isSelected = row.pos == selected
            holder.itemView.setOnClickListener {
                val p = holder.bindingAdapterPosition
                if (p != RecyclerView.NO_POSITION) onItemClicked(p)
            }
        }
    }

    private companion object {
        const val TAG = "WidgetConfigActivity"
    }
}
