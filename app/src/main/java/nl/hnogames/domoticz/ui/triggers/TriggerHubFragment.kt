package nl.hnogames.domoticz.ui.triggers

import android.bluetooth.BluetoothAdapter
import android.content.Context
import android.content.Intent
import android.location.LocationManager
import android.nfc.NfcAdapter
import android.os.Bundle
import android.provider.Settings
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.location.LocationManagerCompat
import androidx.core.os.bundleOf
import androidx.core.view.MenuProvider
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentManager
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.color.MaterialColors
import com.google.android.material.snackbar.BaseTransientBottomBar
import com.google.android.material.snackbar.Snackbar
import nl.hnogames.domoticz.app.AppController
import nl.hnogames.domoticz.triggers.routine.RoutineSideEffects
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.triggers.routine.RepairProblem
import nl.hnogames.domoticz.triggers.routine.StoredRepair
import nl.hnogames.domoticz.triggers.routine.RoutineUpgrade
import nl.hnogames.domoticz.triggers.routine.UpgradeDiscard
import nl.hnogames.domoticz.triggers.routine.UpgradeWait
import nl.hnogames.domoticz.triggers.routine.text
import nl.hnogames.domoticz.ServerListSettingsActivity
import nl.hnogames.domoticz.permissions.Feature
import nl.hnogames.domoticz.permissions.PermissionGate
import nl.hnogames.domoticz.permissions.PermissionManager
import nl.hnogames.domoticz.permissions.PermissionsSettingsActivity
import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.triggers.TriggerOutcome
import nl.hnogames.domoticz.triggers.TriggerRunLog
import nl.hnogames.domoticz.triggers.TriggerSwitchRules
import nl.hnogames.domoticz.triggers.routine.Routine
import nl.hnogames.domoticz.triggers.routine.RoutineEntry
import nl.hnogames.domoticz.triggers.routine.RoutineList
import nl.hnogames.domoticz.triggers.routine.RoutineRemoved
import nl.hnogames.domoticz.triggers.routine.RoutineRunLog
import nl.hnogames.domoticz.triggers.routine.RoutineSnapshot
import nl.hnogames.domoticz.triggers.routine.RoutineSource
import nl.hnogames.domoticz.triggers.routine.RoutineStore
import nl.hnogames.domoticz.triggers.routine.RoutineWrite
import nl.hnogames.domoticz.ui.dialog.TextInputDialogFragment
import nl.hnogames.domoticz.ui.triggers.routine.GuardSummary
import nl.hnogames.domoticz.ui.triggers.routine.GuardedYes
import nl.hnogames.domoticz.ui.triggers.routine.ReviewRead
import nl.hnogames.domoticz.triggers.routine.RoutineAction
import nl.hnogames.domoticz.ui.triggers.routine.RoutineEditorActivity
import nl.hnogames.domoticz.ui.triggers.routine.RoutineReviewActivity
import nl.hnogames.domoticz.ui.triggers.routine.RoutineGuardTexts
import nl.hnogames.domoticz.ui.triggers.routine.RoutineMasterAsk
import nl.hnogames.domoticz.utils.SharedPrefUtil

/** What outlives a rotation of the hub: the entry that was just deleted and can still be brought back. */
class TriggerHubViewModel : ViewModel() {
    class Pending(val removed: TriggerRemoved, val name: String)

    var pendingUndo: Pending? = null

    class PendingRoutine(val removed: RoutineRemoved, val name: String)

    var pendingRoutineUndo: PendingRoutine? = null
}

/**
 * The trigger hub: hint banners, filter chips, the list grouped by kind (header with master switch and settings, then a
 * card per trigger) and the empty state. It reloads on resume. Every change goes through [TriggerEntryEditor] and
 * [TriggerRepository], never straight to the stored lists.
 */
class TriggerHubFragment : Fragment(R.layout.fragment_trigger_hub), TriggerHubHost, TriggerHubActions, TriggerKindHost, TriggerAddHost {
    private val model: TriggerHubViewModel by viewModels()
    private val conversion: RoutineConvertViewModel by viewModels()
    private val asks: RoutineAskViewModel by viewModels()
    private lateinit var routines: RoutineStore
    private lateinit var effects: RoutineSideEffects
    private lateinit var repo: TriggerRepository
    private lateinit var editor: TriggerEntryEditor
    private lateinit var master: TriggerMasterController
    private lateinit var chain: TriggerLinkChainController
    private lateinit var adapter: TriggerHubAdapter
    private var filter: TriggerKind? = null
    private var renameTarget: String? = null
    private var passwordTarget: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        repo = TriggerRepository.create(requireContext())
        routines = RoutineStore.of(requireContext())
        effects = RoutineSideEffects.of(requireContext())
        RoutineConfirmDialog.listen(childFragmentManager, this, ::confirmed)
        // a question that was held back is asked when the dialog in its way is gone
        childFragmentManager.registerFragmentLifecycleCallbacks(object : FragmentManager.FragmentLifecycleCallbacks() {
            override fun onFragmentDetached(fm: FragmentManager, f: Fragment) {
                if (f is RoutineConfirmDialog) askPending()
            }
        }, false)
        editor = TriggerEntryEditor(repo, RoutineStore.claimedBy(requireContext()))
        filter = TriggerHubKinds.parseFilter(savedInstanceState?.getString(STATE_FILTER) ?: requireArguments().getString(ARG_FILTER))
        renameTarget = savedInstanceState?.getString(STATE_RENAME)
        passwordTarget = savedInstanceState?.getString(STATE_PASSWORD)
        master = TriggerMasterController(this, repo, ::message, ::changed)
        chain = TriggerLinkChainController(this, "hub") { r ->
            TriggerLinkTarget.decode(r.target)?.let { (kind, key) -> handle(editor.link(kind, key, r)) }
        }
        chain.restore(savedInstanceState)
        TextInputDialogFragment.listen(childFragmentManager, this, KEY_RENAME) { text ->
            TriggerLinkTarget.decode(renameTarget)?.let { (kind, key) -> handle(editor.apply(kind, key, TriggerEdit.Rename(text))) }
        }
        TextInputDialogFragment.listen(childFragmentManager, this, KEY_PASSWORD) { text ->
            TriggerLinkTarget.decode(passwordTarget)?.let { (kind, key) -> handle(editor.apply(kind, key, TriggerEdit.SetPassword(text))) }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(STATE_FILTER, filter?.name)
        outState.putString(STATE_RENAME, renameTarget)
        outState.putString(STATE_PASSWORD, passwordTarget)
        chain.save(outState)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        adapter = TriggerHubAdapter(this)
        view.findViewById<RecyclerView>(R.id.trigger_list).apply {
            layoutManager = LinearLayoutManager(requireContext())
            adapter = this@TriggerHubFragment.adapter
            itemAnimator = null
        }
        buildChips(view)
        val add = View.OnClickListener {
            if (repo.listsClosed) onRoutineCreate() else AddTriggerFlowFragment.show(childFragmentManager)
        }
        view.findViewById<View>(R.id.trigger_fab).setOnClickListener(add)
        view.findViewById<View>(R.id.empty_add).setOnClickListener(add)
        if (repo.listsClosed) listOf(R.id.trigger_fab, R.id.empty_add).forEach {
            val button = view.findViewById<View>(it)
            (button as? TextView)?.setText(R.string.routine_create)
            button.contentDescription = getString(R.string.routine_create)
        }
        view.findViewById<View>(R.id.empty_create).setOnClickListener { onRoutineCreate() }
        requireActivity().addMenuProvider(object : MenuProvider {
            override fun onCreateMenu(menu: Menu, inflater: MenuInflater) = inflater.inflate(R.menu.menu_triggers, menu)

            override fun onMenuItemSelected(item: MenuItem): Boolean {
                if (item.itemId != R.id.action_permissions) return false
                startActivity(Intent(requireContext(), PermissionsSettingsActivity::class.java))
                return true
            }
        }, viewLifecycleOwner, Lifecycle.State.RESUMED)
        model.pendingUndo?.let { showUndo(it) }
        model.pendingRoutineUndo?.let { showRoutineUndo(it) }
        conversion.outcome.observe(viewLifecycleOwner) { converted(it ?: return@observe) }
        asks.question.observe(viewLifecycleOwner) { askPending() }
        val readingRow = view.findViewById<View>(R.id.reading_row)
        asks.reading.observe(viewLifecycleOwner) { readingRow.visibility = if (it) View.VISIBLE else View.GONE }
        // a scanned code that is not known yet: only on a fresh start, so a rotation or process death never opens it again
        if (savedInstanceState == null) requireArguments().getString(ARG_ADD_QR)?.let { addScanned(it) }
    }

    /** [hex] came from a scan: open the entry that has it, otherwise start the add flow at the action step (nothing when it is not a valid code). */
    private fun addScanned(hex: String) {
        val existing = TriggerAddQr.existing(repo.rows(TriggerKind.QR), hex)
        if (existing != null) {
            onOpenExisting(TriggerKind.QR, existing.draft.key)
            return
        }
        AddTriggerFlow.presetQr(hex)?.let { AddTriggerFlowFragment.show(childFragmentManager, it) }
    }

    override fun onResume() {
        super.onResume()
        convert()
        reload()
        askPending()
    }

    /**
     * With routines owning their starters: tries the conversion that waits or failed, and monitors the beacons of what
     * it brought. The banners of [reload] tell how it went.
     */
    private fun convert() {
        if (!repo.listsClosed) return
        RoutineUpgrade.ensure(requireContext())
        runCatching { AppController.getInstance().updateRoutineBeacons() }
    }

    /** "Try again" of the banner: a failure after it lets the old triggers be discarded. */
    private fun retryUpgrade() {
        RoutineUpgrade.retry(requireContext())
        convert()
        reload()
    }

    // ---- list ----------------------------------------------------------------------------------------------

    private fun buildChips(view: View) {
        val group = view.findViewById<ChipGroup>(R.id.filter_chips)
        group.removeAllViews()
        for (chip in TriggerHubKinds.chips()) {
            val c = LayoutInflater.from(group.context).inflate(R.layout.chip_filter_item, group, false) as Chip
            c.id = View.generateViewId()
            c.text = chip.kind?.let { TriggerTexts.kindName(requireContext(), it) } ?: getString(R.string.trigger_filter_all)
            c.isChecked = chip.kind == filter
            c.setOnClickListener {
                filter = chip.kind
                reload()
            }
            group.addView(c)
        }
    }

    private fun reload() {
        val view = view ?: return
        val ctx = requireContext()
        val kinds = TriggerHubKinds.kinds()
        val rows = kinds.associateWith { repo.rows(it) }
        val runLog = TriggerRunLog.of(ctx)
        val stored = routines.snapshot()
        val items = TriggerHubSections.build(
            filter, rows, master::isOn, repo.serverList().size, runLog::last, System.currentTimeMillis(),
            settingChecked = { if (it == HubSetting.VOICE_TEMPLATES) SharedPrefUtil(ctx).isSpeechTemplatesEnabled else null },
            routines = routineInput(stored),
            onlyRoutines = repo.listsClosed,
        )
        adapter.submitList(items)
        showEmpty(view, TriggerHubSections.emptyState(items, filter))
        showBanners(view, stored, rows)
        (childFragmentManager.findFragmentByTag(TriggerKindSheet.TAG) as? TriggerKindSheet)?.refresh()
    }

    private fun showEmpty(view: View, empty: HubEmpty) {
        val list = view.findViewById<View>(R.id.trigger_list)
        val state = view.findViewById<View>(R.id.empty_state)
        list.visibility = if (empty == HubEmpty.None) View.VISIBLE else View.GONE
        state.visibility = if (empty == HubEmpty.None) View.GONE else View.VISIBLE
        if (empty == HubEmpty.None) return
        view.findViewById<View>(R.id.empty_create).visibility = // with closed lists the other button creates a routine already
            if (empty == HubEmpty.All && !repo.listsClosed) View.VISIBLE else View.GONE
        val icons = view.findViewById<LinearLayout>(R.id.empty_icons)
        icons.removeAllViews()
        val kinds = (empty as? HubEmpty.Filtered)?.let { listOf(it.kind) } ?: TriggerHubKinds.kinds()
        val size = (32 * resources.displayMetrics.density).toInt()
        val gap = (8 * resources.displayMetrics.density).toInt()
        val tint = MaterialColors.getColor(icons, com.google.android.material.R.attr.colorOnSecondaryContainer)
        for (k in kinds) {
            icons.addView(ImageView(requireContext()).apply {
                setImageResource(TriggerKindUi.icon(k))
                setColorFilter(tint)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                layoutParams = LinearLayout.LayoutParams(size, size).apply { marginStart = gap; marginEnd = gap }
            })
        }
        view.findViewById<TextView>(R.id.empty_text).setText(
            (empty as? HubEmpty.Filtered)?.let { TriggerKindUi.emptyText(it.kind) } ?: R.string.trigger_empty_text
        )
    }

    // ---- banners -------------------------------------------------------------------------------------------

    @Suppress("DEPRECATION")
    private fun showBanners(view: View, stored: RoutineSnapshot, rows: Map<TriggerKind, List<TriggerRow>>) {
        val ctx = requireContext()
        val ready = (stored.list as? RoutineList.Ok)?.entries.orEmpty()
            .filterIsInstance<RoutineEntry.Ready>().map { it.routine }
        val facts = rows.mapValues { (k, list) ->
            val feature = TriggerSwitchRules.featureOf(k)
            val used = if (repo.listsClosed) RoutineNotice.starts(ready, k) else list.any { it.draft.enabled }
            TriggerKindFacts(master.isOn(k), used, feature == null || PermissionGate.isUsable(ctx, feature))
        }
        val location = ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val banners = TriggerBanners.pick(
            TriggerBannerFacts(
                kinds = facts,
                nfcHardwareOn = NfcAdapter.getDefaultAdapter(ctx)?.isEnabled == true,
                bluetoothOn = BluetoothAdapter.getDefaultAdapter()?.isEnabled == true,
                locationServicesOn = LocationManagerCompat.isLocationEnabled(location),
                // Wi-Fi, Bluetooth, beacon and place have a "notify when it runs" option
                notificationsWanted = listOf(TriggerKind.WIFI, TriggerKind.BLUETOOTH, TriggerKind.BEACON, TriggerKind.GEOFENCE).any { master.isOn(it) && notifyOn(it) },
                notificationsDenied = !PermissionGate.isUsable(ctx, Feature.NOTIFICATIONS),
            )
        )
        val area = view.findViewById<LinearLayout>(R.id.banner_area)
        area.removeAllViews()
        // claims belong to the lists, so with those closed there is nothing to resolve or release
        val repair = RoutineRepair.of(stored.list, stored.isNewer(), stored.cannotTell(), stored.keptClaims())
            ?.takeUnless { repo.listsClosed && (it == RoutineRepair.Unknown || it is RoutineRepair.Kept) }
        val notices =
            if (repo.listsClosed) RoutineNotice.of(ready, routines.repairs(), RoutineUpgrade.last, RoutineUpgrade.canDiscard())
            else emptyList()
        area.visibility = if (banners.isEmpty() && repair == null && notices.isEmpty()) View.GONE else View.VISIBLE
        if (repair != null) addRepairBanner(area, repair)
        notices.forEach { addNotice(area, it) }
        for (b in banners) {
            val item = LayoutInflater.from(ctx).inflate(R.layout.item_trigger_banner, area, false)
            item.findViewById<TextView>(R.id.banner_text).text = bannerText(b)
            val fix = BannerFix.of(b)
            item.findViewById<MaterialButton>(R.id.banner_fix).apply {
                if (fix == null) visibility = View.GONE
                else {
                    setText(if (fix is BannerFix.RequestPermission || fix == BannerFix.RequestNotifications) R.string.perm_fix else R.string.perm_sys_open_settings)
                    setOnClickListener { fix(fix) }
                }
            }
            area.addView(item)
        }
    }

    private fun bannerText(b: TriggerBanner): String = when (b.type) {
        TriggerBannerType.PERMISSION_MISSING ->
            getString(R.string.trigger_banner_permission, b.kinds.joinToString(", ") { TriggerTexts.kindName(requireContext(), it) })
        TriggerBannerType.NFC_OFF -> getString(R.string.trigger_banner_nfc_off)
        TriggerBannerType.BLUETOOTH_OFF -> getString(R.string.trigger_banner_bluetooth_off)
        TriggerBannerType.LOCATION_OFF -> getString(R.string.trigger_banner_location_off)
        TriggerBannerType.NOTIFICATIONS_DENIED -> getString(R.string.trigger_banner_notifications)
    }

    private fun fix(fix: BannerFix) {
        when (fix) {
            is BannerFix.RequestPermission -> master.requestPermission(fix.feature)
            BannerFix.RequestNotifications -> master.requestPermission(Feature.NOTIFICATIONS)
            BannerFix.NfcSettings -> open(Settings.ACTION_NFC_SETTINGS)
            BannerFix.BluetoothSettings -> open(Settings.ACTION_BLUETOOTH_SETTINGS)
            BannerFix.LocationSettings -> open(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
        }
    }

    private fun open(action: String) {
        try {
            startActivity(Intent(action))
        } catch (e: Exception) {
            PermissionManager.openAppSettings(requireContext())
        }
    }

    // ---- actions of the list ---------------------------------------------------------------------------------

    override fun onCard(card: HubItem.Card) = TriggerEditSheet.show(childFragmentManager, card.kind, card.row.draft.key)

    override fun onCardSwitch(card: HubItem.Card, checked: Boolean) {
        handle(editor.apply(card.kind, card.row.draft.key, TriggerEdit.SetEnabled(checked)), card)
        // the switch may have been flipped without the data following (refused, or waiting for a device)
        adapter.rebind(card.key)
    }

    override fun onCardMenu(card: HubItem.Card, anchor: View) {
        val popup = androidx.appcompat.widget.PopupMenu(requireContext(), anchor)
        popup.menuInflater.inflate(R.menu.menu_trigger_card, popup.menu)
        val row = card.row
        // the test runs the trigger's own action, without the checks of a routine that holds it
        popup.menu.findItem(R.id.action_test).isVisible = row.canEnable && card.usedBy == null
        popup.menu.findItem(R.id.action_make_routine).isVisible = card.usedBy == null
        popup.menu.findItem(R.id.action_change_device).isVisible = !row.serverMissing
        popup.menu.findItem(R.id.action_remove_device).isVisible = row.draft.hasDevice
        popup.menu.findItem(R.id.action_move_server).isVisible = row.serverMissing
        popup.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                R.id.action_test -> test(card)
                R.id.action_make_routine -> onMakeRoutine(card.kind, row.draft.key)
                R.id.action_rename -> {
                    renameTarget = TriggerLinkTarget.encode(card.kind, row.draft.key)
                    TextInputDialogFragment.show(
                        childFragmentManager, "hub:rename", KEY_RENAME, getString(R.string.trigger_rename_title), null,
                        getString(R.string.trigger_name_hint), row.draft.name, requireNonBlank = true,
                    )
                }
                R.id.action_change_device -> chain.start(TriggerLinkTarget.encode(card.kind, row.draft.key), row.draft.serverId, row.draft.serverName, card.kind == TriggerKind.SPEECH)
                R.id.action_remove_device -> handle(editor.apply(card.kind, row.draft.key, TriggerEdit.Unlink))
                R.id.action_move_server -> {
                    val active = repo.activeServer()
                    handle(editor.apply(card.kind, row.draft.key, TriggerEdit.MoveToActiveServer(active?.serverUniqueId, active?.serverName)))
                }
                R.id.action_delete -> delete(card)
                else -> return@setOnMenuItemClickListener false
            }
            true
        }
        popup.show()
    }

    override fun onMasterSwitch(kind: TriggerKind, on: Boolean) {
        if (!master.toggle(kind, on)) adapter.rebind("h:${kind.name}")
    }

    override fun onKindSettings(kind: TriggerKind) = TriggerKindSheet.show(childFragmentManager, kind)

    override fun onSetting(setting: HubSetting) = when (setting) {
        HubSetting.VOICE_HELP -> TriggerVoiceHelpSheet.show(childFragmentManager)
        HubSetting.VOICE_TEMPLATES -> Unit
    }

    override fun onSettingSwitch(setting: HubSetting, on: Boolean) {
        if (setting == HubSetting.VOICE_TEMPLATES) SharedPrefUtil(requireContext()).setSpeechTemplatesEnabled(on)
        reload()
    }

    // ---- the kind settings sheet -------------------------------------------------------------------------------

    override fun isMasterOn(kind: TriggerKind): Boolean = master.isOn(kind)

    override fun requestMaster(kind: TriggerKind, on: Boolean) {
        master.toggle(kind, on)
        reload()
    }

    override fun requestPermission(kind: TriggerKind) {
        TriggerSwitchRules.featureOf(kind)?.let { master.requestPermission(it) }
    }

    override fun isNotifyOn(kind: TriggerKind): Boolean = notifyOn(kind)

    override fun setNotify(kind: TriggerKind, on: Boolean) {
        val prefs = SharedPrefUtil(requireContext())
        when (kind) {
            TriggerKind.WIFI -> prefs.setWifiNotificationsEnabled(on)
            TriggerKind.BLUETOOTH -> prefs.setBluetoothNotificationsEnabled(on)
            TriggerKind.BEACON -> prefs.setBeaconNotificationsEnabled(on)
            TriggerKind.GEOFENCE -> prefs.setGeofenceNotificationsEnabled(on)
            else -> return
        }
        if (on) master.requestPermission(Feature.NOTIFICATIONS)
        reload()
    }

    private fun notifyOn(kind: TriggerKind): Boolean = SharedPrefUtil(requireContext()).let {
        when (kind) {
            TriggerKind.WIFI -> it.isWifiNotificationsEnabled
            TriggerKind.BLUETOOTH -> it.isBluetoothNotificationsEnabled
            TriggerKind.BEACON -> it.isBeaconNotificationsEnabled
            TriggerKind.GEOFENCE -> it.isGeofenceNotificationsEnabled
            else -> false
        }
    }

    // ---- edits -------------------------------------------------------------------------------------------------

    private fun handle(outcome: TriggerEntryEditor.Outcome, card: HubItem.Card? = null) {
        when (outcome) {
            is TriggerEntryEditor.Outcome.Saved, is TriggerEntryEditor.Outcome.Unchanged -> Unit
            TriggerEntryEditor.Outcome.NeedsLink -> card?.let {
                chain.start(TriggerLinkTarget.encode(it.kind, it.row.draft.key), it.row.draft.serverId, it.row.draft.serverName, it.kind == TriggerKind.SPEECH)
            }
            is TriggerEntryEditor.Outcome.Refused -> message(TriggerTexts.refusal(requireContext(), outcome.reason), null, null)
            TriggerEntryEditor.Outcome.Gone -> message(getString(R.string.trigger_gone), null, null)
        }
        reload()
    }

    private fun test(card: HubItem.Card) {
        val d = card.row.draft
        val name = d.name.ifBlank { TriggerTexts.kindName(requireContext(), card.kind) }
        // a routine may have taken the trigger over since the menu was opened
        val stored = routines.snapshot()
        val usedBy = RoutineHubSection.usedBy(RoutineHubInput(stored.list, stored::isClaimed, { null }, { false }), card.kind, d.runId)
        if (usedBy != null) {
            reload()
            message(RoutineTexts.usedBy(requireContext(), usedBy), null, null)
            return
        }
        TriggerTestRunner.run(requireContext(), card.kind, d) { outcome ->
            if (view == null) return@run
            reload()
            val text = getString(R.string.trigger_test_result, name, TriggerTexts.outcome(requireContext(), outcome))
            if (outcome == TriggerOutcome.WRONG_CODE) {
                message(text, getString(R.string.trigger_update_password)) {
                    passwordTarget = TriggerLinkTarget.encode(card.kind, d.key)
                    TextInputDialogFragment.show(
                        childFragmentManager, "hub:password", KEY_PASSWORD, getString(R.string.trigger_password_title), null,
                        getString(R.string.trigger_password_title), null, password = true, requireNonBlank = true,
                    )
                }
            } else message(text, null, null)
        }
    }

    private fun delete(card: HubItem.Card) {
        val d = card.row.draft
        val using = d.runId?.let { RoutineHubSection.using(routines.list(), card.kind, it) }.orEmpty()
        if (using.isEmpty()) {
            deleteTrigger(card.kind, d.key)
            return
        }
        RoutineConfirmDialog.show(
            childFragmentManager, ACTION_DELETE_TRIGGER, TriggerLinkTarget.encode(card.kind, d.key),
            getString(R.string.routine_delete_trigger_title),
            getString(R.string.routine_delete_trigger_message, RoutineTexts.names(requireContext(), using)), getString(R.string.delete),
        )
    }

    private fun deleteTrigger(kind: TriggerKind, key: TriggerKey) {
        val d = repo.draft(kind, key)
        val removed = if (d == null) null else repo.remove(kind, key)
        if (removed == null) {
            message(getString(R.string.trigger_gone), null, null)
            reload()
            return
        }
        onTriggerDeleted(removed, d?.name.orEmpty().ifBlank { TriggerTexts.kindName(requireContext(), kind) })
    }

    // ---- routines ------------------------------------------------------------------------------------------------

    private fun routineInput(stored: RoutineSnapshot): RoutineHubInput {
        val ctx = requireContext()
        val runs = RoutineRunLog.of(ctx)
        val servers = repo.serverList()
        val active = repo.activeServer()
        return RoutineHubInput(stored.list, stored::isClaimed, runs::last) {
            TriggerRow.serverStateOf(servers, it.serverId, it.serverName, active) == TriggerServerState.Missing
        }
    }

    override fun onMakeRoutine(kind: TriggerKind, key: TriggerKey) {
        if (conversion.start(kind, key)) message(getString(R.string.routine_reading_device), null, null)
    }

    private fun converted(outcome: RoutineConvertViewModel.Outcome) {
        conversion.shown()
        reload()
        val text = when (outcome) {
            is RoutineConvertViewModel.Outcome.Created -> getString(R.string.routine_created, outcome.name)
            is RoutineConvertViewModel.Outcome.Refused -> RoutineTexts.refusal(requireContext(), outcome.reason)
            RoutineConvertViewModel.Outcome.NotSaved -> getString(R.string.routine_not_saved)
            RoutineConvertViewModel.Outcome.OldTrigger -> getString(R.string.routine_old_trigger)
            RoutineConvertViewModel.Outcome.Gone -> getString(R.string.trigger_gone)
        }
        message(text, null, null)
    }

    override fun onRoutineSwitch(card: HubItem.RoutineCard, on: Boolean) {
        val routine = (card.entry as? RoutineEntry.Ready)?.routine ?: return
        when (effects.around { routines.setEnabled(routine.id, on) }) {
            RoutineWrite.OK -> if (on) askMasters(routine.id)
            // reads the devices first: a yes allows more than the guard does only for one that was read as guarded
            RoutineWrite.UNCONFIRMED -> if (!asks.start(routine.id)) message(getString(R.string.routine_reading_device), null, null)
            RoutineWrite.PHRASE_TAKEN -> message(getString(R.string.routine_phrase_taken), null, null)
            RoutineWrite.OLD_TRIGGER -> message(getString(R.string.routine_old_trigger_on), null, null)
            else -> message(getString(R.string.routine_not_saved), null, null)
        }
        reload()
        adapter.rebind(card.key)
    }

    /** After the routine [id] was switched on. */
    private fun askMasters(id: String) {
        if (!repo.listsClosed) return
        asks.masterPending = asks.masterPending + id
        askPending()
    }

    private val askNow = Runnable { ask() }

    /** Asks what is still to be asked; what cannot be shown now stays with [asks]. */
    private fun askPending() {
        // posted: whether a dialog is up is only known outside the transactions of the fragment manager
        view?.run {
            removeCallbacks(askNow)
            post(askNow)
        }
    }

    /** One question at a time: none opens over another dialog that asks something. */
    private fun ask() {
        if (view == null || childFragmentManager.isStateSaved || RoutineConfirmDialog.isUp(childFragmentManager)) return
        val pending = asks.masterPending
        if (pending.isNotEmpty()) {
            asks.masterPending =
                RoutineMasterAsk.show(requireContext(), childFragmentManager, ACTION_MASTER_ON, pending, routines.ready())
            if (RoutineConfirmDialog.isUp(childFragmentManager)) return
        }
        val question = asks.question.value ?: return
        val now = routines.ready().firstOrNull { it.id == question.routine.id }
        when (RoutineQuestionStep.of(question.routine, now, question.reads)) {
            RoutineQuestionStep.ASK -> if (ask(question.routine, question.actions, question.reads)) asks.asked()
            RoutineQuestionStep.READ_AGAIN -> asks.readAgain()
            RoutineQuestionStep.DROP -> asks.asked()
            RoutineQuestionStep.REFUSE -> {
                val unread = question.actions.filterIndexed { i, _ -> (question.reads[i] ?: ReviewRead.UNREADABLE) == ReviewRead.UNREADABLE }
                asks.asked()
                message(getString(R.string.routine_switch_unread, unread.joinToString(", ") { it.name }), null, null)
            }
        }
    }

    private fun ask(routine: Routine, actions: List<RoutineAction>, reads: List<ReviewRead?>): Boolean {
        val guarded = actions.filterIndexed { i, _ -> reads[i] == ReviewRead.GUARDED }.mapNotNull { it.id }.toSet()
        val summary = GuardSummary.of(routine, actions) { kind, source ->
            repo.rows(kind).firstOrNull { it.draft.runId == source }
                ?.let { TriggerKindUi.shownName(kind, it.draft.name) }?.ifBlank { null }
        }.copy(unchecked = guarded.isEmpty() && actions.isNotEmpty())
        return RoutineConfirmDialog.show(
            childFragmentManager, ACTION_ENABLE_ROUTINE,
            GuardedYes(routine.id, guarded, RoutineStore.baselineOf(routine)).encode(),
            getString(RoutineGuardTexts.title(summary)), RoutineGuardTexts.message(requireContext(), summary),
            getString(R.string.routine_guard_allow), freshOnly = true,
        )
    }

    override fun onRoutineOpen(card: HubItem.RoutineCard) {
        val routine = (card.entry as? RoutineEntry.Ready)?.routine ?: return
        startActivity(RoutineEditorActivity.intent(requireContext(), routine.id))
    }

    override fun onRoutineCreate() = startActivity(RoutineEditorActivity.intent(requireContext()))

    override fun onRoutineDelete(card: HubItem.RoutineCard) {
        val message = when {
            routines.heldAfterDelete(card.entry) -> R.string.routine_delete_held
            RoutineNote.MISSING_TRIGGER in card.notes -> R.string.routine_delete_no_trigger
            else -> R.string.routine_delete_message
        }
        RoutineConfirmDialog.show(
            childFragmentManager, ACTION_DELETE_ROUTINE, identity(card.entry),
            getString(R.string.routine_delete_title, RoutineTexts.name(requireContext(), card.entry)),
            getString(message), getString(R.string.delete),
        )
    }

    private fun identity(entry: RoutineEntry) = when (entry) {
        is RoutineEntry.Ready -> "id:${entry.routine.id}"
        is RoutineEntry.Blocked -> "raw:${entry.raw}"
    }

    private fun confirmed(action: String, payload: String) {
        when (action) {
            ACTION_DELETE_TRIGGER -> TriggerLinkTarget.decode(payload)?.let { (kind, key) -> deleteTrigger(kind, key) }
            ACTION_DELETE_ROUTINE -> deleteRoutine(payload)
            ACTION_ENABLE_ROUTINE -> {
                val yes = GuardedYes.decode(payload) ?: return
                val result = effects.around {
                    routines.confirmAndEnable(yes.id, yes.shown, { it.id != null && it.id in yes.guarded })
                }
                if (result != RoutineWrite.OK) {
                    val why = when (result) {
                        RoutineWrite.PHRASE_TAKEN -> R.string.routine_phrase_taken
                        RoutineWrite.OLD_TRIGGER -> R.string.routine_old_trigger_on
                        else -> R.string.routine_not_saved
                    }
                    message(getString(why), null, null)
                } else {
                    askMasters(yes.id)
                }
                reload()
            }
            ACTION_MASTER_ON -> master.turnOnInTurn(RoutineMasterAsk.kinds(payload))
            ACTION_PICK_CLAIM -> confirmRelease(payload)
            ACTION_DISCARD_OLD -> {
                when (effects.around { RoutineUpgrade.discard(requireContext()) }) {
                    UpgradeDiscard.NOT_SAVED -> message(getString(R.string.routine_not_saved), null, null)
                    UpgradeDiscard.CONVERTED -> message(getString(R.string.routine_upgrade_done), null, null)
                    // the banners tell
                    UpgradeDiscard.DISCARDED, UpgradeDiscard.WAITING -> Unit
                }
                convert()
                reload()
            }
            ACTION_RESOLVE -> repaired(routines.resolveUnknown())
            ACTION_DISCARD -> {
                val result = effects.around { routines.discardUnreadable() }
                // the conversion waited for this
                convert()
                repaired(result)
            }
            ACTION_RELEASE -> {
                val kind = TriggerKind.values().firstOrNull { it.name == payload.substringBefore('\n') } ?: return
                repaired(routines.release(kind, payload.substringAfter('\n')))
            }
        }
    }

    private fun deleteRoutine(identity: String) {
        val entry = (routines.list() as? RoutineList.Ok)?.entries?.firstOrNull { identity(it) == identity }
        val (result, removed) = entry?.let { effects.around { routines.deleteForUndo(it) } } ?: (RoutineWrite.INVALID to null)
        reload()
        if (entry == null || removed == null || result != RoutineWrite.OK) {
            message(getString(R.string.routine_not_saved), null, null)
            return
        }
        val pending = TriggerHubViewModel.PendingRoutine(removed, RoutineTexts.name(requireContext(), entry))
        model.pendingRoutineUndo = pending
        showRoutineUndo(pending)
    }

    private fun showRoutineUndo(pending: TriggerHubViewModel.PendingRoutine) {
        val view = view ?: return
        Snackbar.make(view, getString(R.string.trigger_deleted, pending.name), Snackbar.LENGTH_LONG)
            .setAction(R.string.undo) {
                val written = effects.around { routines.restore(pending.removed, repo.speechNormalize) }
                when (written) {
                    RoutineWrite.OK -> (pending.removed.entry as? RoutineEntry.Ready)?.routine
                        ?.takeIf { it.enabled }?.let { askMasters(it.id) }
                    RoutineWrite.RESTORED_OFF -> message(getString(R.string.routine_restored_off), null, null)
                    else -> message(getString(R.string.routine_not_saved), null, null)
                }
                if (model.pendingRoutineUndo === pending) model.pendingRoutineUndo = null
                reload()
            }
            .addCallback(object : BaseTransientBottomBar.BaseCallback<Snackbar>() {
                override fun onDismissed(transientBottomBar: Snackbar?, event: Int) {
                    // a rotation drops the view without one of these events; then the undo is offered again
                    if (event == DISMISS_EVENT_TIMEOUT || event == DISMISS_EVENT_SWIPE || event == DISMISS_EVENT_CONSECUTIVE) {
                        if (model.pendingRoutineUndo === pending) model.pendingRoutineUndo = null
                    }
                }
            })
            .show()
    }

    private fun addRepairBanner(area: LinearLayout, repair: RoutineRepair) {
        val item = LayoutInflater.from(area.context).inflate(R.layout.item_trigger_banner, area, false)
        item.findViewById<TextView>(R.id.banner_text).text = when (repair) {
            RoutineRepair.Newer -> getString(R.string.routine_repair_newer)
            RoutineRepair.Damaged -> getString(R.string.routine_repair_damaged)
            RoutineRepair.Unknown -> getString(R.string.routine_repair_unknown)
            is RoutineRepair.Kept -> getString(R.string.routine_repair_kept)
        }
        item.findViewById<MaterialButton>(R.id.banner_fix).apply {
            when (repair) {
                RoutineRepair.Newer -> visibility = View.GONE
                RoutineRepair.Damaged -> {
                    setText(R.string.routine_repair_remove)
                    setOnClickListener {
                        ask(ACTION_DISCARD, "", R.string.routine_repair_remove, getString(R.string.routine_repair_remove_message))
                    }
                }
                RoutineRepair.Unknown -> {
                    setText(R.string.routine_repair_resolve)
                    setOnClickListener {
                        ask(ACTION_RESOLVE, "", R.string.routine_repair_resolve, getString(R.string.routine_repair_resolve_message))
                    }
                }
                is RoutineRepair.Kept -> {
                    setText(R.string.routine_repair_review)
                    setOnClickListener {
                        RoutineConfirmDialog.showList(
                            childFragmentManager, ACTION_PICK_CLAIM, getString(R.string.routine_repair_review_title),
                            repair.claims.map { claimLine(it) }, repair.claims.map { ClaimPayload.of(it) },
                        )
                    }
                }
            }
        }
        area.addView(item)
    }

    private fun addNotice(area: LinearLayout, notice: RoutineNotice) {
        val item = LayoutInflater.from(area.context).inflate(R.layout.item_trigger_banner, area, false)
        val text = item.findViewById<TextView>(R.id.banner_text)
        val button = item.findViewById<MaterialButton>(R.id.banner_fix)
        fun action(label: Int, run: () -> Unit) {
            button.setText(label)
            button.setOnClickListener { run() }
        }
        button.visibility = View.VISIBLE
        when (notice) {
            is RoutineNotice.Waiting -> {
                text.setText(notice.reason.text)
                // coming back from the server settings tries again
                if (notice.reason == UpgradeWait.NO_SERVER || notice.reason == UpgradeWait.SERVERS_UNREADABLE) {
                    action(R.string.perm_sys_open_settings) {
                        startActivity(Intent(requireContext(), ServerListSettingsActivity::class.java))
                    }
                } else action(R.string.routine_upgrade_retry) { retryUpgrade() }
            }
            RoutineNotice.Failed -> {
                text.setText(R.string.routine_upgrade_failed)
                action(R.string.routine_upgrade_retry) { retryUpgrade() }
            }
            RoutineNotice.Discard -> {
                text.setText(R.string.routine_upgrade_discard_offer)
                action(R.string.routine_upgrade_discard) {
                    // not answerable after the process died: whether discarding is allowed is only known in memory
                    RoutineConfirmDialog.show(
                        childFragmentManager, ACTION_DISCARD_OLD, "", getString(R.string.routine_upgrade_discard),
                        getString(R.string.routine_upgrade_discard_message), getString(R.string.routine_upgrade_discard),
                        freshOnly = true,
                    )
                }
            }
            is RoutineNotice.Unconfirmed -> {
                text.text = resources.getQuantityString(R.plurals.routine_waiting_confirm, notice.count, notice.count)
                action(R.string.routine_repair_review) {
                    startActivity(RoutineReviewActivity.intent(requireContext()))
                }
            }
            is RoutineNotice.Repair -> {
                text.text = repairText(notice.item)
                action(R.string.routine_item_dismiss) {
                    // INVALID: it is gone already
                    if (routines.dismissRepair(notice.item) == RoutineWrite.COMMIT_FAILED) message(getString(R.string.routine_not_saved), null, null)
                    reload()
                }
                button.contentDescription = getString(R.string.routine_item_dismiss) + ": " + text.text
            }
        }
        area.addView(item)
    }

    private fun repairText(item: StoredRepair): String {
        val kind = item.kind?.let { TriggerTexts.kindName(requireContext(), it) } ?: getString(R.string.routine_item_entry)
        val name = item.name?.takeIf { it.isNotBlank() }?.let { TriggerDisplayText.of(it, 40) }
            ?: if (item.position < 0) kind else getString(R.string.routine_item_numbered, kind, item.position + 1)
        return when (item.problem) {
            RepairProblem.LIST_UNREADABLE -> getString(R.string.routine_item_list_unreadable, kind)
            RepairProblem.ENTRY_UNREADABLE -> getString(R.string.routine_item_entry_unreadable, name)
            RepairProblem.ENTRY_UNUSABLE -> getString(R.string.routine_item_entry_unusable, name)
            RepairProblem.CODE_SERVER_UNKNOWN -> getString(R.string.routine_item_code_server, name)
            RepairProblem.ROUTINE_UNREADABLE -> getString(R.string.routine_item_routine_unreadable, name)
            RepairProblem.CODES_UNREADABLE -> getString(R.string.routine_item_codes_unreadable)
            RepairProblem.LEAVING_NOT_SENT -> getString(R.string.routine_item_leaving_not_sent)
            RepairProblem.WIFI_ACTION_DROPPED -> getString(R.string.routine_item_wifi_action_dropped)
        }
    }

    private fun ask(action: String, payload: String, title: Int, message: String) =
        RoutineConfirmDialog.show(childFragmentManager, action, payload, getString(title), message, getString(title))

    private fun claimLine(claim: RoutineSource): String {
        val kind = TriggerKind.valueOf(claim.kind)
        val name = repo.rows(kind).firstOrNull { it.draft.runId == claim.source }?.draft?.name
        return RoutineTexts.claim(requireContext(), kind, name?.takeIf { it.isNotBlank() } ?: TriggerDisplayText.of(claim.source, 40))
    }

    private fun confirmRelease(payload: String) {
        val claim = ClaimPayload.find(payload, routines.keptClaims()) ?: return
        ask(
            ACTION_RELEASE, payload, R.string.routine_repair_release,
            getString(R.string.routine_repair_release_message, claimLine(claim)),
        )
    }

    private fun repaired(result: RoutineWrite) {
        if (result != RoutineWrite.OK) message(getString(R.string.routine_not_saved), null, null)
        reload()
    }

    // ---- TriggerAddHost ------------------------------------------------------------------------------------------

    override fun onTriggerAdded(kind: TriggerKind, source: String?, name: String, turnMasterOn: Boolean) {
        reload()
        message(getString(R.string.trigger_added, name), null, null)
        // the entry is stored; this only runs the usual switch flow (premium, permission) for the master
        if (turnMasterOn && !master.isOn(kind)) master.toggle(kind, true)
    }

    override fun onOpenExisting(kind: TriggerKind, key: TriggerKey) = TriggerEditSheet.show(childFragmentManager, kind, key)

    // ---- TriggerHubHost ----------------------------------------------------------------------------------------

    override fun onTriggerChanged() = reload()

    override fun onTriggerDeleted(removed: TriggerRemoved, name: String) {
        val pending = TriggerHubViewModel.Pending(removed, name)
        model.pendingUndo = pending
        reload()
        showUndo(pending)
    }

    /** The entry is already deleted and saved; this only offers to bring it back. Nothing happens when the snackbar times out. */
    private fun showUndo(pending: TriggerHubViewModel.Pending) {
        val view = view ?: return
        Snackbar.make(view, getString(R.string.trigger_deleted, pending.name), Snackbar.LENGTH_LONG)
            .setAction(R.string.undo) {
                repo.restore(pending.removed)
                if (model.pendingUndo === pending) model.pendingUndo = null
                reload()
            }
            .addCallback(object : BaseTransientBottomBar.BaseCallback<Snackbar>() {
                override fun onDismissed(transientBottomBar: Snackbar?, event: Int) {
                    // a rotation drops the view without one of these events; then the undo is offered again
                    if (event == DISMISS_EVENT_TIMEOUT || event == DISMISS_EVENT_SWIPE || event == DISMISS_EVENT_CONSECUTIVE) {
                        if (model.pendingUndo === pending) model.pendingUndo = null
                    }
                }
            })
            .show()
    }

    private fun message(text: String, actionLabel: String?, action: (() -> Unit)?) {
        val v = view ?: return
        Snackbar.make(v, text, Snackbar.LENGTH_LONG).apply {
            if (actionLabel != null && action != null) setAction(actionLabel) { action() }
        }.show()
    }

    private fun changed() = reload()

    companion object {
        private const val ARG_FILTER = "filter"
        private const val ARG_ADD_QR = "add_qr"
        private const val STATE_FILTER = "filter"
        private const val STATE_RENAME = "rename_target"
        private const val STATE_PASSWORD = "password_target"
        private const val KEY_RENAME = "hub:rename_result"
        private const val KEY_PASSWORD = "hub:password_result"
        private const val ACTION_PICK_CLAIM = "pick_claim"
        private const val ACTION_DELETE_TRIGGER = "delete_trigger"
        private const val ACTION_DELETE_ROUTINE = "delete_routine"
        private const val ACTION_MASTER_ON = "routine_master_on"
        private const val ACTION_ENABLE_ROUTINE = "enable_routine"
        private const val ACTION_RESOLVE = "resolve"
        private const val ACTION_DISCARD = "discard"
        private const val ACTION_DISCARD_OLD = "discard_old"
        private const val ACTION_RELEASE = "release"

        fun newInstance(filter: String?) = TriggerHubFragment().apply { arguments = bundleOf(ARG_FILTER to filter) }

        /** The hub on [filter] that starts adding the scanned code [addQr] (hex). */
        fun newInstance(filter: String?, addQr: String?) = TriggerHubFragment().apply { arguments = bundleOf(ARG_FILTER to filter, ARG_ADD_QR to addQr) }
    }
}
