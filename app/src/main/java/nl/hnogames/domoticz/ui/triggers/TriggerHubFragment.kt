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
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.permissions.Feature
import nl.hnogames.domoticz.permissions.PermissionGate
import nl.hnogames.domoticz.permissions.PermissionManager
import nl.hnogames.domoticz.permissions.PermissionsSettingsActivity
import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.triggers.TriggerOutcome
import nl.hnogames.domoticz.triggers.TriggerRunLog
import nl.hnogames.domoticz.triggers.TriggerSwitchRules
import nl.hnogames.domoticz.ui.dialog.TextInputDialogFragment
import nl.hnogames.domoticz.utils.SharedPrefUtil

/** What outlives a rotation of the hub: the entry that was just deleted and can still be brought back. */
class TriggerHubViewModel : ViewModel() {
    class Pending(val removed: TriggerRemoved, val name: String)

    var pendingUndo: Pending? = null
}

/**
 * The trigger hub: hint banners, filter chips, the list grouped by kind (header with master switch and settings, then a
 * card per trigger) and the empty state. It reloads on resume. Every change goes through [TriggerEntryEditor] and
 * [TriggerRepository], never straight to the stored lists.
 */
class TriggerHubFragment : Fragment(R.layout.fragment_trigger_hub), TriggerHubHost, TriggerHubActions, TriggerKindHost, TriggerAddHost {
    private val model: TriggerHubViewModel by viewModels()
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
        editor = TriggerEntryEditor(repo)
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
        view.findViewById<View>(R.id.trigger_fab).setOnClickListener { AddTriggerFlowFragment.show(childFragmentManager) }
        view.findViewById<View>(R.id.empty_add).setOnClickListener { AddTriggerFlowFragment.show(childFragmentManager) }
        requireActivity().addMenuProvider(object : MenuProvider {
            override fun onCreateMenu(menu: Menu, inflater: MenuInflater) = inflater.inflate(R.menu.menu_triggers, menu)

            override fun onMenuItemSelected(item: MenuItem): Boolean {
                if (item.itemId != R.id.action_permissions) return false
                startActivity(Intent(requireContext(), PermissionsSettingsActivity::class.java))
                return true
            }
        }, viewLifecycleOwner, Lifecycle.State.RESUMED)
        model.pendingUndo?.let { showUndo(it) }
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
        val items = TriggerHubSections.build(
            filter, rows, master::isOn, repo.serverList().size, runLog::last, System.currentTimeMillis(),
            settingChecked = { if (it == HubSetting.VOICE_TEMPLATES) SharedPrefUtil(ctx).isSpeechTemplatesEnabled else null },
        )
        adapter.submitList(items)
        showEmpty(view, TriggerHubSections.emptyState(items, filter))
        showBanners(view, rows)
        (childFragmentManager.findFragmentByTag(TriggerKindSheet.TAG) as? TriggerKindSheet)?.refresh()
    }

    private fun showEmpty(view: View, empty: HubEmpty) {
        val list = view.findViewById<View>(R.id.trigger_list)
        val state = view.findViewById<View>(R.id.empty_state)
        list.visibility = if (empty == HubEmpty.None) View.VISIBLE else View.GONE
        state.visibility = if (empty == HubEmpty.None) View.GONE else View.VISIBLE
        if (empty == HubEmpty.None) return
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
    private fun showBanners(view: View, rows: Map<TriggerKind, List<TriggerRow>>) {
        val ctx = requireContext()
        val facts = rows.mapValues { (k, list) ->
            val feature = TriggerSwitchRules.featureOf(k)
            TriggerKindFacts(master.isOn(k), list.any { it.draft.enabled }, feature == null || PermissionGate.isUsable(ctx, feature))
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
        area.visibility = if (banners.isEmpty()) View.GONE else View.VISIBLE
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
        popup.menu.findItem(R.id.action_test).isVisible = row.canEnable
        popup.menu.findItem(R.id.action_change_device).isVisible = !row.serverMissing
        popup.menu.findItem(R.id.action_remove_device).isVisible = row.draft.hasDevice
        popup.menu.findItem(R.id.action_move_server).isVisible = row.serverMissing
        popup.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                R.id.action_test -> test(card)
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
        val removed = repo.remove(card.kind, d.key)
        if (removed == null) {
            message(getString(R.string.trigger_gone), null, null)
            reload()
            return
        }
        onTriggerDeleted(removed, d.name.ifBlank { TriggerTexts.kindName(requireContext(), card.kind) })
    }

    // ---- TriggerAddHost ------------------------------------------------------------------------------------------

    override fun onTriggerAdded(kind: TriggerKind, name: String, turnMasterOn: Boolean) {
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

        fun newInstance(filter: String?) = TriggerHubFragment().apply { arguments = bundleOf(ARG_FILTER to filter) }

        /** The hub on [filter] that starts adding the scanned code [addQr] (hex). */
        fun newInstance(filter: String?, addQr: String?) = TriggerHubFragment().apply { arguments = bundleOf(ARG_FILTER to filter, ARG_ADD_QR to addQr) }
    }
}
