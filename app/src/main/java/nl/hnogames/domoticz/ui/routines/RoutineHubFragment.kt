package nl.hnogames.domoticz.ui.routines

import nl.hnogames.domoticz.ui.message.AppMessage
import nl.hnogames.domoticz.ui.message.AppMessages
import nl.hnogames.domoticz.ui.message.MessageKind
import nl.hnogames.domoticz.utils.UsefulBits
import nl.hnogames.domoticz.billing.EntitlementRepository
import nl.hnogames.domoticz.billing.PremiumChange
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
import com.google.android.material.snackbar.Snackbar
import nl.hnogames.domoticz.app.AppController
import nl.hnogames.domoticz.routines.engine.RoutineSideEffects
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.routines.engine.RepairProblem
import nl.hnogames.domoticz.routines.engine.StoredRepair
import nl.hnogames.domoticz.routines.engine.RoutineUpgrade
import nl.hnogames.domoticz.routines.engine.UpgradeDiscard
import nl.hnogames.domoticz.routines.engine.UpgradeWait
import nl.hnogames.domoticz.routines.engine.text
import nl.hnogames.domoticz.ui.servers.ServersActivity
import nl.hnogames.domoticz.permissions.Feature
import nl.hnogames.domoticz.permissions.PermissionGate
import nl.hnogames.domoticz.permissions.PermissionManager
import nl.hnogames.domoticz.permissions.PermissionsSettingsActivity
import nl.hnogames.domoticz.routines.StarterKind
import nl.hnogames.domoticz.routines.KindSwitchRules
import nl.hnogames.domoticz.routines.engine.Routine
import nl.hnogames.domoticz.routines.engine.RoutineEntry
import nl.hnogames.domoticz.routines.engine.RoutineList
import nl.hnogames.domoticz.routines.engine.RoutineRemoved
import nl.hnogames.domoticz.routines.engine.RoutineRunLog
import nl.hnogames.domoticz.routines.engine.RoutineSnapshot
import nl.hnogames.domoticz.routines.engine.RoutineStore
import nl.hnogames.domoticz.routines.engine.RoutineWrite
import nl.hnogames.domoticz.ui.routines.editor.GuardSummary
import nl.hnogames.domoticz.ui.routines.editor.GuardedYes
import nl.hnogames.domoticz.ui.routines.editor.ReviewRead
import nl.hnogames.domoticz.routines.engine.RoutineAction
import nl.hnogames.domoticz.ui.routines.editor.RoutineEditorActivity
import nl.hnogames.domoticz.ui.routines.editor.RoutineReviewActivity
import nl.hnogames.domoticz.ui.routines.editor.RoutineGuardTexts
import nl.hnogames.domoticz.ui.routines.editor.RoutineMasterAsk
import nl.hnogames.domoticz.utils.SharedPrefUtil

/** What outlives a rotation of the hub: the routine that was just deleted and can still be brought back. */
class RoutineHubViewModel : ViewModel() {
    class PendingRoutine(val removed: RoutineRemoved, val name: String)

    var pendingRoutineUndo: PendingRoutine? = null
}

/**
 * The routine hub: hint banners, filter chips, the routines, a section per starter kind (header with master switch and
 * settings) and the empty state. It reloads on resume.
 */
class RoutineHubFragment : Fragment(R.layout.fragment_routine_hub), RoutineHubActions, StarterKindHost {
    private val model: RoutineHubViewModel by viewModels()
    private val asks: RoutineAskViewModel by viewModels()
    private lateinit var routines: RoutineStore
    private lateinit var effects: RoutineSideEffects
    private lateinit var repo: StarterRepository
    private lateinit var master: KindMasterController
    private lateinit var adapter: RoutineHubAdapter
    private var filter: StarterKind? = null
    private val premiumChanged = Runnable { reload() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        repo = StarterRepository.create(requireContext())
        routines = RoutineStore.of(requireContext())
        effects = RoutineSideEffects.of(requireContext())
        RoutineConfirmDialog.listen(childFragmentManager, this, ::confirmed)
        // a question that was held back is asked when the dialog in its way is gone
        childFragmentManager.registerFragmentLifecycleCallbacks(object : FragmentManager.FragmentLifecycleCallbacks() {
            override fun onFragmentDetached(fm: FragmentManager, f: Fragment) {
                if (f is RoutineConfirmDialog) askPending()
            }
        }, false)
        filter = HubKinds.parseFilter(savedInstanceState?.getString(STATE_FILTER) ?: requireArguments().getString(ARG_FILTER))
        master = KindMasterController(this, repo, ::message, ::changed)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(STATE_FILTER, filter?.name)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        adapter = RoutineHubAdapter(this)
        view.findViewById<RecyclerView>(R.id.routine_list).apply {
            layoutManager = LinearLayoutManager(requireContext())
            adapter = this@RoutineHubFragment.adapter
            itemAnimator = null
        }
        buildChips(view)
        val add = View.OnClickListener { onRoutineCreate() }
        view.findViewById<View>(R.id.routine_fab).setOnClickListener(add)
        requireActivity().addMenuProvider(object : MenuProvider {
            override fun onCreateMenu(menu: Menu, inflater: MenuInflater) = inflater.inflate(R.menu.menu_routines, menu)

            override fun onPrepareMenu(menu: Menu) {
                menu.findItem(R.id.action_delete_backups)?.isVisible = RoutineUpgrade.hasBackups(requireContext())
            }

            override fun onMenuItemSelected(item: MenuItem): Boolean {
                if (item.itemId == R.id.action_delete_backups) {
                    RoutineConfirmDialog.show(
                        childFragmentManager, ACTION_DELETE_BACKUPS, "", getString(R.string.routine_backups_delete),
                        getString(R.string.routine_backups_delete_message), getString(R.string.delete), freshOnly = true,
                    )
                    return true
                }
                if (item.itemId != R.id.action_permissions) return false
                startActivity(Intent(requireContext(), PermissionsSettingsActivity::class.java))
                return true
            }
        }, viewLifecycleOwner, Lifecycle.State.RESUMED)
        model.pendingRoutineUndo?.let { showRoutineUndo(it) }
        asks.question.observe(viewLifecycleOwner) { askPending() }
        val readingRow = view.findViewById<View>(R.id.reading_row)
        asks.reading.observe(viewLifecycleOwner) { readingRow.visibility = if (it) View.VISIBLE else View.GONE }
    }

    override fun onResume() {
        super.onResume()
        convert()
        reload()
        askPending()
        PremiumChange.watch(premiumChanged)
    }

    override fun onPause() {
        PremiumChange.unwatch(premiumChanged)
        super.onPause()
    }

    /**
     * Tries the conversion of old triggers that waits or failed, and monitors the beacons of what it brought. The banners
     * of [reload] tell how it went.
     */
    private fun convert() {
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
        for (chip in HubKinds.chips()) {
            val c = LayoutInflater.from(group.context).inflate(R.layout.chip_filter_item, group, false) as Chip
            c.id = View.generateViewId()
            c.text = chip.kind?.let { StarterTexts.kindName(requireContext(), it) } ?: getString(R.string.starter_filter_all)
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
        val stored = routines.snapshot()
        val items = HubSections.build(
            filter, master::isOn, repo.serverList().size, System.currentTimeMillis(),
            settingChecked = { if (it == HubSetting.VOICE_TEMPLATES) SharedPrefUtil(ctx).isSpeechTemplatesEnabled else null },
            routines = routineInput(stored),
            available = { StarterKindUi.isAvailable(ctx, it) },
        )
        val paused = EntitlementRepository.isPaused()
        val appears = paused && adapter.currentList.firstOrNull() != HubItem.Paused
        adapter.submitList(HubSections.withPaused(items, paused)) {
            // added above what was in view, it would stay out of sight
            if (appears) view.findViewById<RecyclerView>(R.id.routine_list).scrollToPosition(0)
        }
        showBanners(view, stored)
        // an open settings sheet shows the same switches; a refused one must not stay as tapped
        (childFragmentManager.findFragmentByTag(StarterKindSheet.TAG) as? StarterKindSheet)?.refresh()
    }

    // ---- banners -------------------------------------------------------------------------------------------

    @Suppress("DEPRECATION")
    private fun showBanners(view: View, stored: RoutineSnapshot) {
        val ctx = requireContext()
        val ready = (stored.list as? RoutineList.Ok)?.entries.orEmpty()
            .filterIsInstance<RoutineEntry.Ready>().map { it.routine }
        val facts = HubKinds.kinds().associateWith { k ->
            val feature = KindSwitchRules.featureOf(k)
            StarterKindFacts(master.isOn(k), RoutineNotice.starts(ready, k), feature == null || PermissionGate.isUsable(ctx, feature))
        }
        val location = ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val banners = StarterBanners.pick(
            StarterBannerFacts(
                kinds = facts,
                nfcHardwareOn = NfcAdapter.getDefaultAdapter(ctx)?.isEnabled == true,
                bluetoothOn = BluetoothAdapter.getDefaultAdapter()?.isEnabled == true,
                locationServicesOn = LocationManagerCompat.isLocationEnabled(location),
                // Wi-Fi, Bluetooth, beacon and place have a "notify when it runs" option
                notificationsWanted = listOf(StarterKind.WIFI, StarterKind.BLUETOOTH, StarterKind.BEACON, StarterKind.GEOFENCE).any { master.isOn(it) && notifyOn(it) },
                notificationsDenied = !PermissionGate.isUsable(ctx, Feature.NOTIFICATIONS),
            )
        )
        val area = view.findViewById<LinearLayout>(R.id.banner_area)
        area.removeAllViews()
        val repair = RoutineRepair.of(stored.list, stored.isNewer())
        val notices = RoutineNotice.of(ready, routines.repairs(), RoutineUpgrade.last, RoutineUpgrade.canDiscard())
        area.visibility = if (banners.isEmpty() && repair == null && notices.isEmpty()) View.GONE else View.VISIBLE
        if (repair != null) addRepairBanner(area, repair)
        notices.forEach { addNotice(area, it) }
        for (b in banners) {
            val item = LayoutInflater.from(ctx).inflate(R.layout.item_starter_banner, area, false)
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

    private fun bannerText(b: StarterBanner): String = when (b.type) {
        StarterBannerType.PERMISSION_MISSING ->
            getString(R.string.starter_banner_permission, b.kinds.joinToString(", ") { StarterTexts.kindName(requireContext(), it) })
        StarterBannerType.NFC_OFF -> getString(R.string.starter_banner_nfc_off)
        StarterBannerType.BLUETOOTH_OFF -> getString(R.string.starter_banner_bluetooth_off)
        StarterBannerType.LOCATION_OFF -> getString(R.string.starter_banner_location_off)
        StarterBannerType.NOTIFICATIONS_DENIED -> getString(R.string.starter_banner_notifications)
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

    override fun onMasterSwitch(kind: StarterKind, on: Boolean) {
        if (!master.toggle(kind, on)) adapter.rebind("h:${kind.name}")
    }

    override fun onKindSettings(kind: StarterKind) = StarterKindSheet.show(childFragmentManager, kind)

    override fun onSetting(setting: HubSetting) = when (setting) {
        HubSetting.VOICE_HELP -> VoiceHelpSheet.show(childFragmentManager)
        HubSetting.VOICE_TEMPLATES -> Unit
    }

    override fun onSettingSwitch(setting: HubSetting, on: Boolean) {
        if (setting == HubSetting.VOICE_TEMPLATES) SharedPrefUtil(requireContext()).setSpeechTemplatesEnabled(on)
        reload()
    }

    // ---- the kind settings sheet -------------------------------------------------------------------------------

    override fun isMasterOn(kind: StarterKind): Boolean = master.isOn(kind)

    override fun requestMaster(kind: StarterKind, on: Boolean) {
        master.toggle(kind, on)
        reload()
    }

    override fun requestPermission(kind: StarterKind) {
        KindSwitchRules.featureOf(kind)?.let { master.requestPermission(it) }
    }

    override fun isNotifyOn(kind: StarterKind): Boolean = notifyOn(kind)

    override fun setNotify(kind: StarterKind, on: Boolean) {
        val prefs = SharedPrefUtil(requireContext())
        when (kind) {
            StarterKind.WIFI -> prefs.setWifiNotificationsEnabled(on)
            StarterKind.BLUETOOTH -> prefs.setBluetoothNotificationsEnabled(on)
            StarterKind.BEACON -> prefs.setBeaconNotificationsEnabled(on)
            StarterKind.GEOFENCE -> prefs.setGeofenceNotificationsEnabled(on)
            else -> return
        }
        if (on) master.requestPermission(Feature.NOTIFICATIONS)
        reload()
    }

    private fun notifyOn(kind: StarterKind): Boolean = SharedPrefUtil(requireContext()).let {
        when (kind) {
            StarterKind.WIFI -> it.isWifiNotificationsEnabled
            StarterKind.BLUETOOTH -> it.isBluetoothNotificationsEnabled
            StarterKind.BEACON -> it.isBeaconNotificationsEnabled
            StarterKind.GEOFENCE -> it.isGeofenceNotificationsEnabled
            else -> false
        }
    }

    // ---- routines ------------------------------------------------------------------------------------------------

    private fun routineInput(stored: RoutineSnapshot): RoutineHubInput {
        val ctx = requireContext()
        val runs = RoutineRunLog.of(ctx)
        val servers = repo.serverList()
        val active = repo.activeServer()
        return RoutineHubInput(stored.list, runs::last) {
            StarterRow.serverStateOf(servers, it.serverId, it.serverName, active) == StarterServerState.Missing
        }
    }

    override fun onRoutineSwitch(card: HubItem.RoutineCard, on: Boolean) {
        val routine = (card.entry as? RoutineEntry.Ready)?.routine ?: return
        if (refused(if (on) HubAction.ENABLE else HubAction.SWITCH_OFF)) {
            adapter.rebind(card.key)
            return
        }
        when (effects.around { routines.setEnabled(routine.id, on) }) {
            RoutineWrite.OK -> if (on) askMasters(routine.id)
            // reads the devices first: a yes allows more than the guard does only for one that was read as guarded
            RoutineWrite.UNCONFIRMED -> if (!asks.start(routine.id)) message(getString(R.string.routine_reading_device), null, null, MessageKind.INFO)
            RoutineWrite.PHRASE_TAKEN -> message(getString(R.string.routine_phrase_taken), null, null)
            RoutineWrite.OLD_TRIGGER -> message(getString(R.string.routine_old_trigger_on), null, null)
            else -> message(getString(R.string.routine_not_saved), null, null)
        }
        reload()
        adapter.rebind(card.key)
    }

    /** After the routine [id] was switched on. */
    private fun askMasters(id: String) {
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
                val (cause, unread) = UnreadCause.told(question.reads, question.causes)
                val names = unread.joinToString(", ") { question.actions[it].name }
                asks.asked()
                message(
                    when (cause) {
                        UnreadCause.NO_SERVER -> getString(R.string.routine_switch_no_server)
                        UnreadCause.DEVICE_GONE -> getString(R.string.routine_switch_gone, names)
                        UnreadCause.NOT_READ -> getString(R.string.routine_switch_unread, names)
                    },
                    null, null,
                )
            }
        }
    }

    private fun ask(routine: Routine, actions: List<RoutineAction>, reads: List<ReviewRead?>): Boolean {
        val guarded = actions.filterIndexed { i, _ -> reads[i] == ReviewRead.GUARDED }.mapNotNull { it.id }.toSet()
        val summary = GuardSummary.of(routine, actions) { _, _ -> null }.copy(unchecked = guarded.isEmpty() && actions.isNotEmpty())
        return RoutineConfirmDialog.show(
            childFragmentManager, ACTION_ENABLE_ROUTINE,
            GuardedYes(routine.id, guarded, RoutineStore.baselineOf(routine)).encode(),
            getString(RoutineGuardTexts.title(summary)), RoutineGuardTexts.message(requireContext(), summary),
            getString(R.string.routine_guard_allow), freshOnly = true,
        )
    }

    override fun onRoutineOpen(card: HubItem.RoutineCard) {
        val routine = (card.entry as? RoutineEntry.Ready)?.routine ?: return
        if (refused(HubAction.EDIT)) return
        startActivity(RoutineEditorActivity.intent(requireContext(), routine.id))
    }

    override fun onRoutineCreate() {
        if (!refused(HubAction.ADD)) startActivity(RoutineEditorActivity.intent(requireContext()))
    }

    override fun onRoutineDelete(card: HubItem.RoutineCard) {
        val message =
            if (RoutineNote.MISSING_STARTER in card.notes) R.string.routine_delete_no_starter
            else R.string.routine_delete_message
        RoutineConfirmDialog.show(
            childFragmentManager, ACTION_DELETE_ROUTINE, identity(card.entry),
            getString(R.string.routine_delete_title, RoutineTexts.name(requireContext(), card.entry)),
            getString(message), getString(R.string.delete),
        )
    }

    private fun deleteBackups() {
        val done = RoutineUpgrade.deleteBackups(requireContext())
        val text = if (done) R.string.routine_backups_deleted else R.string.routine_backups_not_deleted
        AppMessages.show(requireContext(), text, if (done) MessageKind.SUCCESS else MessageKind.ERROR, true)
        requireActivity().invalidateMenu()
    }

    private fun identity(entry: RoutineEntry) = when (entry) {
        is RoutineEntry.Ready -> "id:${entry.routine.id}"
        is RoutineEntry.Blocked -> "raw:${entry.raw}"
    }

    private fun confirmed(action: String, payload: String) {
        when (action) {
            ACTION_DELETE_ROUTINE -> deleteRoutine(payload)
            ACTION_DELETE_BACKUPS -> deleteBackups()
            ACTION_ENABLE_ROUTINE -> {
                val yes = GuardedYes.decode(payload) ?: return
                // asked before the pause, answered after it
                if (refused(HubAction.ENABLE)) return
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
            ACTION_DISCARD_OLD -> {
                when (effects.around { RoutineUpgrade.discard(requireContext()) }) {
                    UpgradeDiscard.NOT_SAVED -> message(getString(R.string.routine_not_saved), null, null)
                    UpgradeDiscard.CONVERTED -> message(getString(R.string.routine_upgrade_done), null, null, MessageKind.SUCCESS)
                    // the banners tell
                    UpgradeDiscard.DISCARDED, UpgradeDiscard.WAITING -> Unit
                }
                convert()
                reload()
            }
            ACTION_DISCARD -> {
                val result = effects.around { routines.discardUnreadable() }
                // the conversion waited for this
                convert()
                repaired(result)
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
        val pending = RoutineHubViewModel.PendingRoutine(removed, RoutineTexts.name(requireContext(), entry))
        model.pendingRoutineUndo = pending
        showRoutineUndo(pending)
    }

    private fun showRoutineUndo(pending: RoutineHubViewModel.PendingRoutine) {
        val view = view ?: return
        var restoredOff = false
        val undo = Runnable {
            val written = effects.around { routines.restore(pending.removed, repo.speechNormalize) }
            when (written) {
                RoutineWrite.OK -> (pending.removed.entry as? RoutineEntry.Ready)?.routine
                    ?.takeIf { it.enabled }?.let { askMasters(it.id) }
                // told when the Undo bar is gone: beside a bar with a button it would only be a toast
                RoutineWrite.RESTORED_OFF -> restoredOff = true
                else -> message(getString(R.string.routine_not_saved), null, null)
            }
            if (model.pendingRoutineUndo === pending) model.pendingRoutineUndo = null
            reload()
        }
        val closed = object : Snackbar.Callback() {
            override fun onDismissed(transientBottomBar: Snackbar?, event: Int) {
                // a rotation drops the view without one of these events; then the undo is offered again
                if (event == DISMISS_EVENT_TIMEOUT || event == DISMISS_EVENT_SWIPE || event == DISMISS_EVENT_CONSECUTIVE) {
                    if (model.pendingRoutineUndo === pending) model.pendingRoutineUndo = null
                }
                if (event == DISMISS_EVENT_ACTION && restoredOff) {
                    message(getString(R.string.routine_restored_off), null, null, MessageKind.INFO)
                }
            }
        }
        AppMessages.offer(view, AppMessage(getString(R.string.starter_deleted, pending.name), MessageKind.UNDO, true,
            getString(R.string.undo), undo), closed)
    }

    override fun onPausedUpgrade() = openPremium()

    override fun onPausedRestore() {
        UsefulBits.RestoreSubscriptions(requireContext()) { reload() }
    }

    private fun openPremium() {
        UsefulBits.openPremiumAppStore(activity ?: return) { reload() }
    }

    /** Whether [action] is not to be had while paused; the user is then told how to get it back. */
    private fun refused(action: HubAction): Boolean {
        if (action.allowed(EntitlementRepository.isPaused())) return false
        message(getString(R.string.routines_title) + " " + getString(R.string.premium_feature), getString(R.string.upgrade), {
            openPremium()
        })
        return true
    }

    private fun addRepairBanner(area: LinearLayout, repair: RoutineRepair) {
        val item = LayoutInflater.from(area.context).inflate(R.layout.item_starter_banner, area, false)
        item.findViewById<TextView>(R.id.banner_text).text = when (repair) {
            RoutineRepair.Newer -> getString(R.string.routine_repair_newer)
            RoutineRepair.Damaged -> getString(R.string.routine_repair_damaged)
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
            }
        }
        area.addView(item)
    }

    private fun addNotice(area: LinearLayout, notice: RoutineNotice) {
        val item = LayoutInflater.from(area.context).inflate(R.layout.item_starter_banner, area, false)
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
                        startActivity(Intent(requireContext(), ServersActivity::class.java))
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
                    if (!refused(HubAction.REVIEW)) startActivity(RoutineReviewActivity.intent(requireContext()))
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
        val kind = item.kind?.let { StarterTexts.kindName(requireContext(), it) } ?: getString(R.string.routine_item_entry)
        val name = item.name?.takeIf { it.isNotBlank() }?.let { StarterDisplayText.of(it, 40) }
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

    private fun repaired(result: RoutineWrite) {
        if (result != RoutineWrite.OK) message(getString(R.string.routine_not_saved), null, null)
        reload()
    }

    private fun message(text: String, actionLabel: String?, action: (() -> Unit)?, kind: MessageKind? = null) {
        val v = view ?: return
        val told = kind ?: if (action != null) MessageKind.INFO else MessageKind.ERROR
        val message = AppMessage(text, told, true, actionLabel, action?.let { run -> Runnable { run() } })
        if (message.hasAction) AppMessages.offer(v, message) else AppMessages.show(v.context, message, v)
    }

    private fun changed() = reload()

    companion object {
        private const val ARG_FILTER = "filter"
        private const val STATE_FILTER = "filter"
        private const val ACTION_DELETE_ROUTINE = "delete_routine"
        private const val ACTION_DELETE_BACKUPS = "delete_old_backups"
        private const val ACTION_MASTER_ON = "routine_master_on"
        private const val ACTION_ENABLE_ROUTINE = "enable_routine"
        private const val ACTION_DISCARD = "discard"
        private const val ACTION_DISCARD_OLD = "discard_old"

        fun newInstance(filter: String?) = RoutineHubFragment().apply { arguments = bundleOf(ARG_FILTER to filter) }

    }
}
