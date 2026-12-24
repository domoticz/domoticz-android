package nl.hnogames.domoticz.ui.triggers

import android.app.Activity
import android.bluetooth.BluetoothAdapter
import android.content.Context
import android.content.Intent
import android.location.LocationManager
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.nfc.NfcAdapter
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.speech.SpeechRecognizer
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentDialog
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.location.LocationManagerCompat
import androidx.core.os.bundleOf
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.FragmentManager
import androidx.fragment.app.viewModels
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import com.adevinta.leku.LocationPickerActivity
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.color.MaterialColors
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.progressindicator.LinearProgressIndicator
import com.google.android.material.snackbar.Snackbar
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import nl.hnogames.domoticz.QRCodeCaptureActivity
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.permissions.Feature
import nl.hnogames.domoticz.permissions.PermissionGate
import nl.hnogames.domoticz.permissions.PermissionManager
import nl.hnogames.domoticz.speech.SpeechSheet
import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.triggers.routine.RoutineStore
import nl.hnogames.domoticz.ui.dialog.NumberInputDialogFragment
import nl.hnogames.domoticz.ui.dialog.TextInputDialogFragment

/** What the add flow tells the hub that shows it. */
interface TriggerAddHost {
    /**
     * The entry is stored under [source], its stable id. [turnMasterOn]: the user wants it on while the master switch of [kind]
     * is off; the host runs the switch flow.
     */
    fun onTriggerAdded(kind: TriggerKind, source: String?, name: String, turnMasterOn: Boolean)

    /** The captured code is already a trigger: the host opens it, or in a routine uses it. */
    fun onOpenExisting(kind: TriggerKind, key: TriggerKey)

    /** The flow was asked to return what it captured ([AddTriggerState.returnEntry]); nothing was stored. */
    fun onStarterCaptured(kind: TriggerKind, entry: Any) {}
}

/**
 * State of the add flow. The step data lives in [SavedStateHandle], so rotation and process death keep it. The device
 * password is held in memory only (it is never written to saved state); after process death [AddTriggerState.needsPassword]
 * is still set and finishing asks for the password again.
 */
class AddTriggerViewModel(private val handle: SavedStateHandle) : ViewModel() {
    var password: String? = null

    var state: AddTriggerState
        @Suppress("UNCHECKED_CAST")
        get() = AddTriggerState.fromMap(handle.get<HashMap<String, Any?>>(KEY))
        set(value) {
            handle[KEY] = HashMap(value.toMap())
        }

    var turnOn: Boolean
        get() = handle.get<Boolean>(KEY_TURN_ON) ?: true
        set(value) {
            handle[KEY_TURN_ON] = value
        }

    private companion object {
        const val KEY = "add_state"
        const val KEY_TURN_ON = "add_turn_on"
    }
}

/** The flow stores one trigger for a routine, however often Finish is tapped while it closes. */
internal class FinishOnce {
    private var taken = false

    fun take(forRoutine: Boolean): Boolean {
        if (forRoutine && taken) return false
        taken = true
        return true
    }
}

/**
 * Full-screen add flow: Source, Capture, Action, Name. QR, NFC, Wi-Fi, Bluetooth, beacons, places and voice are wired (QR scans with the camera, NFC reads a tag in reader mode while the capture step is visible, Wi-Fi offers the connected and nearby networks or a typed name, Bluetooth lists the paired devices, a beacon is scanned for on a tap or typed, a voice phrase is spoken or typed). Back goes one step back and leaves the flow at the
 * first step; nothing is stored until the last step finishes, and then only through [TriggerRepository].
 */
class AddTriggerFlowFragment : DialogFragment() {
    private val model: AddTriggerViewModel by viewModels()
    private lateinit var repo: TriggerRepository
    private lateinit var chain: TriggerLinkChainController
    private lateinit var permissions: PermissionManager
    private var binding = false
    private var resumed = false
    private var readerOn = false
    private var lastTagId: String? = null
    private var lastTagAt = 0L

    // the beacon scan and what it found live only here: the scan never outlives the step (see stopScan), a rotation starts the step afresh
    private var beaconScanner: TriggerBeaconScanner? = null
    private val beaconsFound = TriggerAddBeacon.Collector()
    private var beaconScanned = false

    // the place step: the preview is made on the first place (a map is not started for the other kinds); a fix never outlives the step (see stopFix)
    private var placeView: TriggerPlaceRadiusView? = null
    private var placeFix: TriggerPlaceFix? = null
    private var placeStatus = PlaceFixStatus.IDLE

    // the place picker (Leku); its result goes through TriggerAddPlace.fromLeku into the state only
    private val placePicker = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) onPlacePicked(result.data)
    }

    private val scanner = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) onScanned(result.data?.getStringExtra(QRCodeCaptureActivity_EXTRA))
    }

    // the system dialog that turns Bluetooth on; whatever the answer, the step reads the state again
    private val bluetoothEnable = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { renderCapture() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        repo = TriggerRepository.create(requireContext())
        permissions = PermissionManager.forFragment(this) { feature, granted -> onPermission(feature, granted) }
        chain = TriggerLinkChainController(this, "add") { r ->
            model.password = r.password
            model.state = AddTriggerFlow.next(AddTriggerFlow.linkDevice(model.state, r.idx, r.name, r.isSceneOrGroup, r.value, r.password != null))
            render()
        }
        chain.restore(savedInstanceState)
        // a preset (a code scanned outside the flow) is applied once: a rotation or process death keeps what the user did since
        if (savedInstanceState == null) {
            @Suppress("UNCHECKED_CAST")
            (arguments?.getSerializable(ARG_PRESET) as? HashMap<String, Any?>)?.let { model.state = AddTriggerState.fromMap(it) }
        }
        TextInputDialogFragment.listen(childFragmentManager, this, KEY_PASSWORD) { text ->
            model.password = text
            finish()
        }
        TextInputDialogFragment.listen(childFragmentManager, this, KEY_SSID) { text -> onSsidTyped(text) }
        // the phrase of a voice trigger, typed or spoken (the capture sheet); a result that comes late is ignored (see onVoicePhrase)
        TextInputDialogFragment.listen(childFragmentManager, this, KEY_PHRASE) { text -> onVoicePhrase(text) }
        SpeechSheet.listenCapture(childFragmentManager, this) { text -> onVoicePhrase(text) }
        NumberInputDialogFragment.listen(childFragmentManager, this) { tag, value -> if (tag == TAG_RADIUS) onRadiusTyped(value) }
        TriggerPlaceDuplicateDialog.listen(childFragmentManager, this) { finish(true) }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        chain.save(outState)
    }

    override fun onResume() {
        super.onResume()
        resumed = true
        renderCapture()
        syncReader()
    }

    override fun onPause() {
        resumed = false
        syncReader()
        // no scan runs while the screen is not in front
        stopScan()
        super.onPause()
    }

    override fun onStop() {
        stopScan()
        super.onStop()
    }

    override fun onDestroyView() {
        stopScan()
        placeFix = null
        placeView = null
        super.onDestroyView()
    }

    override fun onDestroy() {
        stopScan()
        super.onDestroy()
    }

    override fun onStart() {
        super.onStart()
        dialog?.window?.apply {
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            setBackgroundDrawable(ColorDrawable(MaterialColors.getColor(requireView(), com.google.android.material.R.attr.colorSurface, Color.WHITE)))
        }
    }

    override fun onCreateView(inflater: android.view.LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View =
        inflater.inflate(R.layout.fragment_add_trigger, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        ViewCompat.setOnApplyWindowInsetsListener(view) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
        val toolbar = view.findViewById<androidx.appcompat.widget.Toolbar>(R.id.add_toolbar)
        toolbar.setNavigationIcon(R.drawable.ic_arrow_back)
        toolbar.setNavigationContentDescription(R.string.back)
        toolbar.setNavigationOnClickListener { goBack() }
        (requireDialog() as ComponentDialog).onBackPressedDispatcher.addCallback(viewLifecycleOwner, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = goBack()
        })

        buildTiles(view)
        view.findViewById<MaterialButton>(R.id.capture_scan).setOnClickListener { startScan() }
        view.findViewById<MaterialButton>(R.id.capture_nfc_settings).setOnClickListener { openNfcSettings() }
        view.findViewById<MaterialButton>(R.id.wifi_hidden).setOnClickListener { askSsid() }
        view.findViewById<MaterialButton>(R.id.wifi_off_button).setOnClickListener { openWifiSettings() }
        view.findViewById<MaterialButton>(R.id.wifi_location_button).setOnClickListener { permissions.request(Feature.WIFI_TRIGGER, false) }
        view.findViewById<MaterialButton>(R.id.voice_speak).setOnClickListener { onVoiceSpeakTap() }
        view.findViewById<MaterialButton>(R.id.voice_type).setOnClickListener { askPhrase() }
        view.findViewById<MaterialButton>(R.id.bt_action).setOnClickListener { onBluetoothAction() }
        view.findViewById<MaterialButton>(R.id.bt_settings).setOnClickListener { openBluetoothSettings() }
        view.findViewById<MaterialButton>(R.id.beacon_scan).setOnClickListener { onBeaconScanTap() }
        view.findViewById<MaterialButton>(R.id.beacon_bt_settings).setOnClickListener { openBluetoothSettings() }
        view.findViewById<MaterialButton>(R.id.beacon_use).setOnClickListener { onBeaconTyped() }
        placeFix = TriggerPlaceFix(requireContext(), { lat, lng -> onPlaceFix(lat, lng) }, { onPlaceNoFix() })
        view.findViewById<MaterialButton>(R.id.place_current).setOnClickListener { onPlaceCurrentTap() }
        view.findViewById<MaterialButton>(R.id.place_pick).setOnClickListener { onPlacePickTap() }
        view.findViewById<MaterialButton>(R.id.place_location_settings).setOnClickListener { openLocationSettings() }
        view.findViewById<MaterialButton>(R.id.place_use).setOnClickListener {
            model.state = AddTriggerFlow.next(model.state)
            render()
        }
        view.findViewById<MaterialButton>(R.id.action_choose).setOnClickListener { chooseDevice() }
        view.findViewById<MaterialButton>(R.id.action_later).setOnClickListener {
            model.password = null
            model.state = AddTriggerFlow.skipDevice(model.state)
            render()
        }
        view.findViewById<TextInputEditText>(R.id.name_input).addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                if (binding) return
                model.state = AddTriggerFlow.rename(model.state, s?.toString().orEmpty())
                view.findViewById<TextInputLayout>(R.id.name_layout).error = null
                updateFinish()
            }
        })
        view.findViewById<MaterialSwitch>(R.id.name_turn_on).setOnCheckedChangeListener { _, on ->
            if (binding) return@setOnCheckedChangeListener
            model.turnOn = on
            renderNote()
        }
        view.findViewById<MaterialButton>(R.id.add_finish).setOnClickListener { finish() }
        render()
    }

    // ---- steps ------------------------------------------------------------------------------------------------

    private fun goBack() {
        val previous = AddTriggerFlow.back(model.state)
        if (previous == null) dismissAllowingStateLoss()
        else {
            model.state = previous
            render()
        }
    }

    /** A stored duplicate is used by a routine and opened anywhere else. */
    private fun existingAction(): String =
        getString(if (model.state.forRoutine) R.string.routine_use_trigger else R.string.trigger_add_open)

    private fun buildTiles(view: View) {
        val ctx = requireContext()
        val container = view.findViewById<LinearLayout>(R.id.source_tiles)
        container.removeAllViews()
        val density = resources.displayMetrics.density
        for (tile in TriggerAddQr.tiles()) {
            val name = TriggerTexts.kindName(ctx, tile.kind)
            val card = MaterialCardView(ctx).apply {
                setCardBackgroundColor(MaterialColors.getColor(this, com.google.android.material.R.attr.colorSecondaryContainer))
                strokeWidth = 0
                cardElevation = 0f
                isClickable = tile.enabled
                isFocusable = tile.enabled
                isEnabled = tile.enabled
                alpha = if (tile.enabled) 1f else 0.38f
                contentDescription = if (tile.enabled) name else ctx.getString(R.string.trigger_add_source_soon, name)
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                    .apply { bottomMargin = (8 * density).toInt() }
                if (tile.enabled) setOnClickListener {
                    model.state = AddTriggerFlow.next(AddTriggerFlow.chooseKind(model.state, tile.kind))
                    render()
                }
            }
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = (64 * density).toInt()
                setPadding((16 * density).toInt(), 0, (16 * density).toInt(), 0)
            }
            row.addView(ImageView(ctx).apply {
                setImageResource(TriggerKindUi.icon(tile.kind))
                setColorFilter(MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSecondaryContainer))
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                layoutParams = LinearLayout.LayoutParams((28 * density).toInt(), (28 * density).toInt())
            })
            row.addView(TextView(ctx).apply {
                text = name
                setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_TitleMedium)
                setTextColor(MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSecondaryContainer))
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = (16 * density).toInt() }
            })
            card.addView(row)
            container.addView(card)
        }
    }

    private fun render() {
        val view = view ?: return
        val s = model.state
        val steps = mapOf(AddStep.SOURCE to R.id.step_source, AddStep.CAPTURE to R.id.step_capture, AddStep.ACTION to R.id.step_action, AddStep.NAME_REVIEW to R.id.step_name)
        for ((step, id) in steps) view.findViewById<View>(id).visibility = if (step == s.step) View.VISIBLE else View.GONE
        view.findViewById<LinearProgressIndicator>(R.id.add_progress).apply {
            val at = s.steps.indexOf(s.step) + 1
            max = s.steps.size
            setProgressCompat(at, true)
            contentDescription = getString(R.string.trigger_add_progress, at, s.steps.size)
        }
        view.findViewById<View>(R.id.add_finish).visibility = if (s.step == AddStep.NAME_REVIEW) View.VISIBLE else View.GONE
        val device = view.findViewById<MaterialButton>(R.id.action_choose)
        device.text = if (s.hasDevice) s.deviceName.ifBlank { getString(R.string.trigger_device_unnamed, s.deviceIdx) } else getString(R.string.trigger_choose_device)
        if (s.step == AddStep.NAME_REVIEW) renderName(view)
        renderCapture()
        syncReader()
        syncScanner()
        updateFinish()
    }

    /** The names a suggestion has to avoid; with closed lists those of the routines' starters. */
    private fun namesOf(kind: TriggerKind): List<String> =
        if (!repo.listsClosed) repo.rows(kind).map { it.draft.name }
        else RoutineStore.of(requireContext()).ready().flatMap { it.triggers }.filter { it.kind == kind }.mapNotNull { it.name }

    private fun renderName(view: View) {
        var s = model.state
        val suggestion = when (s.kind) {
            TriggerKind.NFC -> TriggerAddNfc.suggestion(s)
            TriggerKind.WIFI -> TriggerAddWifi.suggestion(s)
            TriggerKind.SPEECH -> TriggerAddVoice.suggestion(s)
            TriggerKind.BLUETOOTH -> TriggerAddBluetooth.suggestion(s)
            TriggerKind.BEACON -> TriggerAddBeacon.suggestion(s, namesOf(TriggerKind.BEACON))
            TriggerKind.GEOFENCE ->
                TriggerAddPlace.suggestion(s, namesOf(TriggerKind.GEOFENCE), getString(R.string.trigger_place_fallback_name))
            else -> TriggerAddQr.suggestion(s)
        }
        s = AddTriggerFlow.suggestName(s, suggestion)
        model.state = s
        binding = true
        val input = view.findViewById<TextInputEditText>(R.id.name_input)
        if (input.text?.toString() != s.name) input.setText(s.name)
        view.findViewById<TextView>(R.id.name_summary).text =
            if (s.forRoutine) getString(R.string.trigger_summary_routine)
            else if (!s.hasDevice) getString(R.string.trigger_summary_none)
            else TriggerTexts.summary(
                requireContext(), TriggerActionSummary.of(s.kind ?: TriggerKind.QR, null, s.isSceneOrGroup, false, s.value),
                s.deviceName.ifBlank { getString(R.string.trigger_device_unnamed, s.deviceIdx) },
            )
        view.findViewById<MaterialSwitch>(R.id.name_turn_on).apply {
            visibility = if (s.forRoutine) View.GONE else View.VISIBLE
            isEnabled = s.hasDevice
            isChecked = s.hasDevice && model.turnOn
        }
        binding = false
        renderNote()
    }

    private fun renderNote() {
        val view = view ?: return
        val s = model.state
        val kind = s.kind ?: return
        val show = AddTriggerFlow.showsMasterNote(s, model.turnOn, TriggerMasterPrefs.isOn(requireContext(), kind))
        view.findViewById<TextView>(R.id.name_master_note).apply {
            visibility = if (show) View.VISIBLE else View.GONE
            text = getString(R.string.trigger_add_master_off, TriggerTexts.kindName(requireContext(), kind))
        }
    }

    private fun updateFinish() {
        view?.findViewById<View>(R.id.add_finish)?.isEnabled = AddTriggerFlow.canSave(model.state)
    }

    // ---- capture ----------------------------------------------------------------------------------------------

    private fun startScan() {
        if (!PermissionGate.isUsable(requireContext(), Feature.QR_SCAN)) {
            permissions.request(Feature.QR_SCAN)
            return
        }
        scanner.launch(Intent(requireContext(), QRCodeCaptureActivity::class.java))
    }

    private fun onPermission(feature: Feature, granted: Boolean) {
        when (feature) {
            Feature.QR_SCAN -> if (granted) startScan() else snackbar(getString(PermissionGate.spec(feature).ifDenied), null, null)
            // the network list is read again in onResume and here, so a grant shows the networks at once
            Feature.WIFI_TRIGGER, Feature.BLUETOOTH_TRIGGER, Feature.BEACON ->
                if (granted) renderCapture() else snackbar(getString(PermissionGate.spec(feature).ifDenied), null, null)
            // only foreground location is asked for here; background location is asked for when the master switch is turned on
            Feature.GEOFENCE -> if (granted) onPlaceCurrentTap() else snackbar(getString(PermissionGate.spec(feature).ifDenied), null, null)
            Feature.SPEECH -> if (granted) onVoiceSpeakTap() else snackbar(getString(PermissionGate.spec(feature).ifDenied), null, null)
            else -> Unit
        }
    }

    private fun onScanned(code: String?) {
        if (code.isNullOrEmpty()) return
        val s = model.state
        val kind = s.kind ?: return
        if (kind != TriggerKind.QR || s.step != AddStep.CAPTURE) return
        onCaptured(kind, code)
    }

    /**
     * The capture step got [code] (QR text as hex, the NFC tag id, the Wi-Fi network or the Bluetooth address; [label] is the
     * Bluetooth device name): an entry that has it is offered for opening, otherwise the flow goes on.
     */
    private fun onCaptured(kind: TriggerKind, code: String, label: String? = null) {
        val rows = repo.rows(kind)
        val existing = if (kind == TriggerKind.BLUETOOTH) TriggerAddBluetooth.existing(rows, TriggerAddBluetooth.Device(code, label))
        else TriggerAddQr.existing(rows, code)
        if (existing != null) {
            val name = TriggerKindUi.shownName(kind, existing.draft.name).ifBlank {
                when (kind) {
                    TriggerKind.QR -> TriggerDisplayText.of(TriggerQr.text(code), 40)
                    TriggerKind.WIFI, TriggerKind.BLUETOOTH -> TriggerKindUi.shownName(kind, label ?: code)
                    else -> label ?: code
                }
            }
            snackbar(getString(R.string.trigger_add_already, name), existingAction()) {
                (parentFragment as? TriggerAddHost)?.onOpenExisting(kind, existing.draft.key)
                dismissAllowingStateLoss()
            }
            return
        }
        model.state = AddTriggerFlow.next(AddTriggerFlow.capture(model.state, code, label))
        render()
    }

    // ---- voice capture ----------------------------------------------------------------------------------------

    /** The microphone is asked for only here, from a tap; a grant opens the capture sheet. */
    private fun onVoiceSpeakTap() {
        val s = model.state
        if (s.kind != TriggerKind.SPEECH || s.step != AddStep.CAPTURE) return
        if (PermissionGate.isUsable(requireContext(), Feature.SPEECH)) SpeechSheet.showCapture(childFragmentManager)
        else permissions.request(Feature.SPEECH)
    }

    /** "Type the phrase": the text dialog lives in the child fragment manager, so it survives a rotation. */
    private fun askPhrase() {
        TextInputDialogFragment.show(
            childFragmentManager, "add:phrase_dialog", KEY_PHRASE, getString(R.string.trigger_add_voice_type_title), null,
            getString(R.string.trigger_add_voice_type_hint), null, requireNonBlank = true, phraseRule = true,
        )
    }

    /** A phrase was spoken or typed: an entry that already answers to it is offered for opening, otherwise the flow goes on. */
    private fun onVoicePhrase(raw: String) {
        val s = model.state
        if (s.kind != TriggerKind.SPEECH || s.step != AddStep.CAPTURE) return
        val phrase = TriggerAddVoice.phrase(raw, repo.speechNormalize) ?: return
        // the typed dialog refuses a long phrase on the field; this is the backstop and the only check of a spoken one
        if (TriggerAddVoice.tooLong(phrase)) {
            snackbar(getString(R.string.trigger_add_voice_error_long, TriggerAddVoice.MAX_PHRASE_CHARS), null, null)
            return
        }
        val existing = TriggerAddVoice.existing(repo.rows(TriggerKind.SPEECH), phrase, repo.speechNormalize)
        if (existing != null) {
            snackbar(getString(R.string.trigger_add_already, TriggerDisplayText.of(existing.draft.name).ifBlank { TriggerDisplayText.of(phrase) }), existingAction()) {
                (parentFragment as? TriggerAddHost)?.onOpenExisting(TriggerKind.SPEECH, existing.draft.key)
                dismissAllowingStateLoss()
            }
            return
        }
        model.state = AddTriggerFlow.next(AddTriggerFlow.capture(s, phrase))
        render()
    }

    // ---- Wi-Fi capture ----------------------------------------------------------------------------------------

    /** The networks are read from the last scan results when the step shows (no scan is started; Android throttles it). */
    private fun renderWifi(view: View) {
        val ctx = requireContext()
        val snap = TriggerWifiReader.read(ctx)
        val o = TriggerAddWifi.options(snap.wifiOn, snap.locationGranted, snap.connectedRaw, snap.scanRaw)
        val rows = repo.rows(TriggerKind.WIFI)
        val connected = view.findViewById<LinearLayout>(R.id.wifi_connected)
        val list = view.findViewById<LinearLayout>(R.id.wifi_list)
        connected.removeAllViews()
        list.removeAllViews()
        o.connected?.let { connected.addView(networkButton(it, rows, true)) }
        for (ssid in o.networks) list.addView(networkButton(ssid, rows, false))
        view.findViewById<View>(R.id.wifi_connected_label).visibility = if (o.connected != null) View.VISIBLE else View.GONE
        view.findViewById<View>(R.id.wifi_nearby_label).visibility = if (o.networks.isNotEmpty()) View.VISIBLE else View.GONE
        view.findViewById<View>(R.id.wifi_none).visibility =
            if (!o.wifiOff && !o.needsLocation && o.connected == null && o.networks.isEmpty()) View.VISIBLE else View.GONE
        view.findViewById<View>(R.id.wifi_off_text).visibility = if (o.wifiOff) View.VISIBLE else View.GONE
        view.findViewById<View>(R.id.wifi_off_button).visibility = if (o.wifiOff) View.VISIBLE else View.GONE
        view.findViewById<View>(R.id.wifi_location_text).visibility = if (o.needsLocation) View.VISIBLE else View.GONE
        view.findViewById<View>(R.id.wifi_location_button).visibility = if (o.needsLocation) View.VISIBLE else View.GONE
        val locationManager = ctx.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        val servicesOn = locationManager == null || LocationManagerCompat.isLocationEnabled(locationManager)
        view.findViewById<View>(R.id.wifi_services_text).visibility = if (TriggerAddWifi.showLocationServicesHint(o, servicesOn)) View.VISIBLE else View.GONE
    }

    private fun networkButton(ssid: String, rows: List<TriggerRow>, tonal: Boolean): MaterialButton {
        val ctx = requireContext()
        val added = TriggerAddWifi.existing(rows, ssid) != null
        val style = if (tonal) com.google.android.material.R.attr.materialButtonStyle else com.google.android.material.R.attr.materialButtonOutlinedStyle
        return MaterialButton(ctx, null, style).apply {
            // the SSID is shown made safe (see TriggerDisplayText); the click uses the raw one
            val shown = TriggerDisplayText.of(ssid)
            text = if (added) getString(R.string.trigger_add_wifi_row_added, shown) else shown
            isAllCaps = false
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            minHeight = (48 * resources.displayMetrics.density).toInt()
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = (8 * resources.displayMetrics.density).toInt() }
            setOnClickListener { onNetworkChosen(ssid) }
        }
    }

    private fun onNetworkChosen(raw: String?) {
        val ssid = TriggerAddWifi.normalize(raw)
        val s = model.state
        if (ssid == null) {
            snackbar(getString(R.string.trigger_add_wifi_invalid), null, null)
            return
        }
        if (s.kind != TriggerKind.WIFI || s.step != AddStep.CAPTURE) return
        onCaptured(TriggerKind.WIFI, ssid)
    }

    /** "Hidden network / enter name": the text dialog lives in the child fragment manager, so it survives a rotation. */
    private fun askSsid() {
        TextInputDialogFragment.show(
            childFragmentManager, "add:ssid_dialog", KEY_SSID, getString(R.string.trigger_add_wifi_name_title), null,
            getString(R.string.trigger_add_wifi_name_hint), null, requireNonBlank = true, ssidRule = true,
        )
    }

    private fun onSsidTyped(text: String) {
        // the dialog already refuses these; this is the backstop. Scanned names are not checked (see TriggerAddWifi.validateTyped)
        if (TriggerAddWifi.validateTyped(text) != null) {
            snackbar(getString(R.string.trigger_add_wifi_invalid), null, null)
            return
        }
        onNetworkChosen(text)
    }

    private fun openWifiSettings() {
        try {
            startActivity(Intent(TriggerAddWifi.settingsAction(Build.VERSION.SDK_INT)))
        } catch (e: Exception) {
            try {
                startActivity(Intent(Settings.ACTION_WIFI_SETTINGS))
            } catch (e2: Exception) {
                PermissionManager.openAppSettings(requireContext())
            }
        }
    }

    // ---- Bluetooth capture ------------------------------------------------------------------------------------

    /** Shows the paired devices (no scan), or what is needed to see them: the permission, Bluetooth switched on, or hardware. */
    private fun renderBluetooth(view: View) {
        val ctx = requireContext()
        val snap = TriggerBluetoothReader.read(ctx)
        val readiness = TriggerAddBluetooth.readiness(snap.hasAdapter, snap.permissionGranted, snap.enabled)
        val devices = if (readiness == TriggerAddBluetooth.Readiness.READY) TriggerAddBluetooth.devices(snap.bonded) else emptyList()
        val rows = repo.rows(TriggerKind.BLUETOOTH)
        val list = view.findViewById<LinearLayout>(R.id.bt_list)
        list.removeAllViews()
        for (d in devices) list.addView(deviceButton(d, rows))
        val status = view.findViewById<TextView>(R.id.bt_status)
        val action = view.findViewById<MaterialButton>(R.id.bt_action)
        val text = when (readiness) {
            TriggerAddBluetooth.Readiness.NO_HARDWARE -> R.string.bluetooth_not_supported
            TriggerAddBluetooth.Readiness.PERMISSION_NEEDED -> R.string.trigger_add_bt_permission
            TriggerAddBluetooth.Readiness.OFF -> R.string.trigger_add_bt_off
            TriggerAddBluetooth.Readiness.READY -> if (devices.isEmpty()) R.string.trigger_add_bt_none else 0
        }
        status.visibility = if (text == 0) View.GONE else View.VISIBLE
        if (text != 0) status.setText(text)
        val actionText = when (readiness) {
            TriggerAddBluetooth.Readiness.PERMISSION_NEEDED -> R.string.trigger_add_bt_permission_button
            TriggerAddBluetooth.Readiness.OFF -> R.string.trigger_add_bt_on_button
            else -> 0
        }
        action.visibility = if (actionText == 0) View.GONE else View.VISIBLE
        if (actionText != 0) action.setText(actionText)
        view.findViewById<View>(R.id.bt_settings).visibility =
            if (readiness == TriggerAddBluetooth.Readiness.OFF || readiness == TriggerAddBluetooth.Readiness.READY) View.VISIBLE else View.GONE
    }

    private fun deviceButton(d: TriggerAddBluetooth.Device, rows: List<TriggerRow>): MaterialButton {
        val label = TriggerAddBluetooth.label(d)
        val added = TriggerAddBluetooth.existing(rows, d) != null
        return MaterialButton(requireContext(), null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = if (added) getString(R.string.trigger_add_bt_row_added, label) else label
            isAllCaps = false
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            minHeight = (48 * resources.displayMetrics.density).toInt()
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = (8 * resources.displayMetrics.density).toInt() }
            setOnClickListener {
                val s = model.state
                if (s.kind == TriggerKind.BLUETOOTH && s.step == AddStep.CAPTURE) onCaptured(TriggerKind.BLUETOOTH, d.address, d.name)
            }
        }
    }

    /** The one button of the step, only on a user tap: ask for the permission, or ask the system to turn Bluetooth on. */
    private fun onBluetoothAction() {
        val snap = TriggerBluetoothReader.read(requireContext())
        when (TriggerAddBluetooth.readiness(snap.hasAdapter, snap.permissionGranted, snap.enabled)) {
            TriggerAddBluetooth.Readiness.PERMISSION_NEEDED -> permissions.request(Feature.BLUETOOTH_TRIGGER, false)
            TriggerAddBluetooth.Readiness.OFF -> try {
                bluetoothEnable.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
            } catch (e: Exception) {
                openBluetoothSettings()
            }
            else -> renderCapture()
        }
    }

    private fun openBluetoothSettings() {
        try {
            startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
        } catch (e: Exception) {
            PermissionManager.openAppSettings(requireContext())
        }
    }

    // ---- beacon capture ---------------------------------------------------------------------------------------

    /**
     * The beacons the scan found, the one button of the scan (allow it, start it, stop it) and what is needed to scan. Typing a beacon is
     * always possible. A scan starts only from the button.
     */
    private fun renderBeacon(view: View) {
        val ctx = requireContext()
        val snap = TriggerBeaconReader.read(ctx)
        val ready = snap.readiness == TriggerAddBluetooth.Readiness.READY
        val scanning = beaconScanner?.running == true
        val rows = repo.rows(TriggerKind.BEACON)
        val list = view.findViewById<LinearLayout>(R.id.beacon_list)
        list.removeAllViews()
        val seen = beaconsFound.list()
        for (b in seen) list.addView(beaconButton(b, rows))
        val text = when {
            snap.readiness == TriggerAddBluetooth.Readiness.NO_HARDWARE -> R.string.beacon_not_supported
            snap.readiness == TriggerAddBluetooth.Readiness.PERMISSION_NEEDED -> R.string.trigger_add_beacon_permission
            snap.readiness == TriggerAddBluetooth.Readiness.OFF -> R.string.trigger_add_beacon_off
            scanning -> R.string.trigger_add_beacon_scanning
            beaconScanned && seen.isEmpty() -> R.string.trigger_add_beacon_none
            !snap.locationServicesOn -> R.string.trigger_add_beacon_services
            else -> 0
        }
        val status = view.findViewById<TextView>(R.id.beacon_status)
        status.visibility = if (text == 0) View.GONE else View.VISIBLE
        if (text != 0) status.setText(text)
        val button = view.findViewById<MaterialButton>(R.id.beacon_scan)
        val buttonText = when {
            snap.readiness == TriggerAddBluetooth.Readiness.PERMISSION_NEEDED -> R.string.trigger_add_beacon_permission_button
            scanning -> R.string.trigger_add_beacon_stop
            ready -> R.string.trigger_add_beacon_scan
            else -> 0
        }
        button.visibility = if (buttonText == 0) View.GONE else View.VISIBLE
        if (buttonText != 0) button.setText(buttonText)
        view.findViewById<View>(R.id.beacon_progress).visibility = if (scanning) View.VISIBLE else View.GONE
        view.findViewById<View>(R.id.beacon_bt_settings).visibility = if (snap.readiness == TriggerAddBluetooth.Readiness.OFF) View.VISIBLE else View.GONE
    }

    private fun beaconButton(b: TriggerAddBeacon.Seen, rows: List<TriggerRow>): MaterialButton {
        // the UUID is shown made safe (see TriggerDisplayText); the click uses the raw one
        val label = TriggerAddBeacon.label(b.uuid, b.major, b.minor)
        val added = TriggerAddBeacon.existing(rows, b.uuid, b.major, b.minor) != null
        return MaterialButton(requireContext(), null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = if (added) getString(R.string.trigger_add_beacon_row_added, label) else label
            isAllCaps = false
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            minHeight = (48 * resources.displayMetrics.density).toInt()
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = (8 * resources.displayMetrics.density).toInt() }
            setOnClickListener { onBeaconChosen(b.uuid, b.major, b.minor) }
        }
    }

    /** The scan button, only on a user tap: ask for the permission, start the scan, or stop it. */
    private fun onBeaconScanTap() {
        val ctx = requireContext()
        when (TriggerBeaconReader.read(ctx).readiness) {
            TriggerAddBluetooth.Readiness.PERMISSION_NEEDED -> permissions.request(Feature.BEACON, false)
            TriggerAddBluetooth.Readiness.READY -> if (beaconScanner?.running == true) stopScan() else startBeaconScan(ctx)
            else -> renderCapture()
        }
    }

    private fun startBeaconScan(ctx: Context) {
        val s = model.state
        if (!TriggerAddBeacon.scanMayRun(s, resumed)) return
        val scanner = beaconScanner ?: TriggerBeaconScanner(
            ctx,
            { seen, rssi -> if (isAdded && view != null && beaconsFound.add(seen, rssi)) renderCapture() },
            { if (isAdded && view != null) renderCapture() },
        ).also { beaconScanner = it }
        beaconsFound.clear()
        beaconScanned = true
        if (!scanner.start()) {
            snackbar(getString(R.string.trigger_add_beacon_failed), null, null)
        }
        renderCapture()
    }

    /** Stops the scan if one runs. Called when the step is left, the screen pauses, stops or is destroyed, and before saving. */
    private fun stopScan() {
        beaconScanner?.stop()
        stopFix()
    }

    /** Stops a scan or a location fix that may not run now (another step or kind, or the screen is not resumed). */
    private fun syncScanner() {
        if (!TriggerAddBeacon.scanMayRun(model.state, resumed)) beaconScanner?.stop()
        if (!TriggerAddPlace.fixMayRun(model.state, resumed)) stopFix()
    }

    /** Cancels a running location fix: nothing it would still find is used. */
    private fun stopFix() {
        placeFix?.cancel()
        if (placeStatus == PlaceFixStatus.LOCATING) placeStatus = PlaceFixStatus.IDLE
    }

    private fun onBeaconTyped() {
        val view = view ?: return
        val uuid = view.findViewById<TextInputEditText>(R.id.beacon_uuid)
        val major = view.findViewById<TextInputEditText>(R.id.beacon_major)
        val minor = view.findViewById<TextInputEditText>(R.id.beacon_minor)
        val m = TriggerAddBeacon.manual(uuid.text, major.text, minor.text)
        view.findViewById<TextInputLayout>(R.id.beacon_uuid_layout).error = if (m.uuid != null) null else getString(R.string.beacon_error_uuid)
        view.findViewById<TextInputLayout>(R.id.beacon_major_layout).error = if (m.major != null) null else getString(R.string.beacon_error_number)
        view.findViewById<TextInputLayout>(R.id.beacon_minor_layout).error = if (m.minor != null) null else getString(R.string.beacon_error_number)
        if (m.valid) onBeaconChosen(m.uuid!!, m.major!!, m.minor!!)
    }

    /** A beacon was chosen (scanned or typed): an entry that has it is offered for opening, otherwise the flow goes on. */
    private fun onBeaconChosen(uuid: String, major: Int, minor: Int) {
        val s = model.state
        if (s.kind != TriggerKind.BEACON || s.step != AddStep.CAPTURE) return
        stopScan()
        val existing = TriggerAddBeacon.existing(repo.rows(TriggerKind.BEACON), uuid, major, minor)
        if (existing != null) {
            val name = TriggerDisplayText.of(existing.draft.name).ifBlank { TriggerDisplayText.of(uuid) }
            snackbar(getString(R.string.trigger_add_already, name), existingAction()) {
                (parentFragment as? TriggerAddHost)?.onOpenExisting(TriggerKind.BEACON, existing.draft.key)
                dismissAllowingStateLoss()
            }
            renderCapture()
            return
        }
        model.state = AddTriggerFlow.next(AddTriggerFlow.captureBeacon(s, uuid, major, minor))
        render()
    }

    // ---- place capture ----------------------------------------------------------------------------------------

    /** The choice of a place (current location or the map), then, once there is one, its radius with the preview. */
    private fun renderPlace(view: View) {
        val s = model.state
        val lat = s.latitude
        val lng = s.longitude
        val chosen = lat != null && lng != null
        view.findViewById<View>(R.id.place_choose).visibility = if (chosen) View.GONE else View.VISIBLE
        view.findViewById<View>(R.id.place_radius).visibility = if (chosen) View.VISIBLE else View.GONE
        view.findViewById<View>(R.id.place_pick).visibility = if (TriggerAddPlace.mapsKeyUsable(getString(R.string.google_maps_key))) View.VISIBLE else View.GONE
        val status = view.findViewById<TextView>(R.id.place_status)
        status.visibility = if (placeStatus.text == 0) View.GONE else View.VISIBLE
        if (placeStatus.text != 0) status.setText(placeStatus.text)
        view.findViewById<View>(R.id.place_location_settings).visibility = if (placeStatus == PlaceFixStatus.LOCATION_OFF) View.VISIBLE else View.GONE
        view.findViewById<View>(R.id.place_current).isEnabled = placeStatus != PlaceFixStatus.LOCATING
        if (!chosen) return
        val shown = placeView ?: TriggerPlaceRadiusView(
            this, view.findViewById(R.id.place_editor),
            onSlide = { position -> setPlaceRadius(TriggerAddPlace.metresAt(position)) },
            onSlideDone = { },
            onExact = { askRadius() },
        ).also { placeView = it }
        shown.render(lat, lng, s.radius, TriggerAddPlace.sliderPosition(s.radius))
    }

    private fun placeStep(): Boolean = model.state.let { it.kind == TriggerKind.GEOFENCE && it.step == AddStep.CAPTURE }

    private fun setPlaceRadius(metres: Int) {
        if (!placeStep()) return
        model.state = AddTriggerFlow.setRadius(model.state, metres)
        renderCapture()
    }

    private fun askRadius() {
        if (!placeStep()) return
        NumberInputDialogFragment.show(
            childFragmentManager, TAG_RADIUS, getString(R.string.trigger_place_enter_exact), null, getString(R.string.radius),
            model.state.radius.toString(), TriggerRadius.MIN, TriggerRadius.MAX,
        )
    }

    private fun onRadiusTyped(value: Int) = setPlaceRadius(value)

    /** "Use current location", only on a tap: foreground location is asked for first, then one fix is made. */
    private fun onPlaceCurrentTap() {
        if (!placeStep()) return
        val ctx = requireContext()
        if (!PermissionGate.hasForeground(ctx, Feature.GEOFENCE)) {
            permissions.request(Feature.GEOFENCE, false)
            return
        }
        if (!PlaceFixStatus.locationOn(ctx)) {
            placeStatus = PlaceFixStatus.LOCATION_OFF
            renderCapture()
            return
        }
        if (!TriggerAddPlace.fixMayRun(model.state, resumed)) return
        placeStatus = if (placeFix?.start() == true) PlaceFixStatus.LOCATING else PlaceFixStatus.NO_FIX
        renderCapture()
    }

    private fun onPlaceFix(lat: Double, lng: Double) {
        if (view == null || !TriggerAddPlace.fixMayRun(model.state, resumed)) return
        onPlaceCaptured(lat, lng, null)
    }

    private fun onPlaceNoFix() {
        if (view == null || !TriggerAddPlace.fixMayRun(model.state, resumed)) return
        placeStatus = if (PlaceFixStatus.locationOn(requireContext())) PlaceFixStatus.NO_FIX else PlaceFixStatus.LOCATION_OFF
        renderCapture()
    }

    private fun onPlacePickTap() {
        if (!placeStep()) return
        val s = model.state
        val intent = Intent(requireContext(), LocationPickerActivity::class.java)
        if (s.latitude != null && s.longitude != null) {
            intent.putExtra(EXTRA_LATITUDE, s.latitude)
            intent.putExtra(EXTRA_LONGITUDE, s.longitude)
        }
        placePicker.launch(intent)
    }

    private fun onPlacePicked(data: Intent?) {
        // a missing extra is never read as (0, 0); the address is untrusted text, only shown through TriggerDisplayText
        val p = TriggerAddPlace.fromLeku(
            data?.hasExtra(EXTRA_LATITUDE) == true, data?.getDoubleExtra(EXTRA_LATITUDE, 0.0) ?: 0.0,
            data?.hasExtra(EXTRA_LONGITUDE) == true, data?.getDoubleExtra(EXTRA_LONGITUDE, 0.0) ?: 0.0,
            data?.getStringExtra(EXTRA_ADDRESS),
        ) ?: return
        if (placeStep()) onPlaceCaptured(p.latitude, p.longitude, p.address)
    }

    private fun onPlaceCaptured(lat: Double, lng: Double, label: String?) {
        stopFix()
        placeStatus = PlaceFixStatus.IDLE
        model.state = AddTriggerFlow.capturePlace(model.state, lat, lng, label)
        render()
    }

    private fun openLocationSettings() {
        try {
            startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
        } catch (e: Exception) {
            PermissionManager.openAppSettings(requireContext())
        }
    }

    // ---- NFC capture ------------------------------------------------------------------------------------------

    private fun nfcReadiness(): TriggerAddNfc.Readiness {
        val adapter = NfcAdapter.getDefaultAdapter(requireContext())
        return TriggerAddNfc.readiness(adapter != null, adapter?.isEnabled == true)
    }

    /** The capture step shows the QR scan button, the NFC state or the Wi-Fi network choice, and the matching words. */
    private fun renderCapture() {
        val view = view ?: return
        val kind = model.state.kind
        val nfc = kind == TriggerKind.NFC
        val wifi = kind == TriggerKind.WIFI
        val bluetooth = kind == TriggerKind.BLUETOOTH
        val beacon = kind == TriggerKind.BEACON
        val place = kind == TriggerKind.GEOFENCE
        val voice = kind == TriggerKind.SPEECH
        view.findViewById<TextView>(R.id.capture_title).setText(
            when (kind) {
                TriggerKind.NFC -> R.string.trigger_add_capture_nfc_title
                TriggerKind.WIFI -> R.string.trigger_add_wifi_title
                TriggerKind.BLUETOOTH -> R.string.trigger_add_bt_title
                TriggerKind.BEACON -> R.string.trigger_add_beacon_title
                TriggerKind.GEOFENCE -> R.string.trigger_add_place_title
                TriggerKind.SPEECH -> R.string.trigger_add_voice_title
                else -> R.string.trigger_add_capture_title
            }
        )
        view.findViewById<TextView>(R.id.capture_text).setText(
            when (kind) {
                TriggerKind.NFC -> R.string.trigger_add_capture_nfc_text
                TriggerKind.WIFI -> R.string.trigger_add_wifi_text
                TriggerKind.BLUETOOTH -> R.string.trigger_add_bt_text
                TriggerKind.BEACON -> R.string.trigger_add_beacon_text
                TriggerKind.GEOFENCE -> R.string.trigger_add_place_text
                TriggerKind.SPEECH -> R.string.trigger_add_voice_text
                else -> R.string.trigger_add_capture_text
            }
        )
        view.findViewById<View>(R.id.capture_scan).visibility = if (nfc || wifi || bluetooth || beacon || place || voice) View.GONE else View.VISIBLE
        view.findViewById<View>(R.id.capture_wifi).visibility = if (wifi) View.VISIBLE else View.GONE
        view.findViewById<View>(R.id.capture_bluetooth).visibility = if (bluetooth) View.VISIBLE else View.GONE
        view.findViewById<View>(R.id.capture_beacon).visibility = if (beacon) View.VISIBLE else View.GONE
        view.findViewById<View>(R.id.capture_place).visibility = if (place) View.VISIBLE else View.GONE
        view.findViewById<View>(R.id.capture_voice).visibility = if (voice) View.VISIBLE else View.GONE
        // typing always works; speaking needs a recognizer on the device
        view.findViewById<View>(R.id.voice_speak).visibility =
            if (voice && SpeechRecognizer.isRecognitionAvailable(requireContext())) View.VISIBLE else View.GONE
        if (wifi) renderWifi(view)
        if (bluetooth) renderBluetooth(view)
        if (beacon) renderBeacon(view)
        if (place) renderPlace(view)
        val status = view.findViewById<TextView>(R.id.capture_nfc_status)
        val settings = view.findViewById<View>(R.id.capture_nfc_settings)
        if (!nfc) {
            status.visibility = View.GONE
            settings.visibility = View.GONE
            return
        }
        val readiness = nfcReadiness()
        status.visibility = View.VISIBLE
        status.setText(
            when (readiness) {
                TriggerAddNfc.Readiness.READY -> R.string.trigger_add_nfc_waiting
                TriggerAddNfc.Readiness.OFF -> R.string.trigger_add_nfc_off
                TriggerAddNfc.Readiness.NO_HARDWARE -> R.string.nfc_not_supported
            }
        )
        settings.visibility = if (readiness == TriggerAddNfc.Readiness.OFF) View.VISIBLE else View.GONE
    }

    /** Reader mode is on only while the NFC capture step is in front: enabled from onResume, disabled in onPause and when the step changes. */
    private fun syncReader() {
        val activity = activity ?: return
        val adapter = NfcAdapter.getDefaultAdapter(activity)
        val wanted = adapter != null && TriggerAddNfc.readerWanted(model.state, resumed, nfcReadiness())
        try {
            if (wanted && !readerOn) {
                adapter!!.enableReaderMode(
                    activity,
                    { tag ->
                        val id = TriggerAddNfc.tagId(tag.id)
                        activity.runOnUiThread { if (isAdded && view != null && id != null) onTagRead(id) }
                    },
                    NfcAdapter.FLAG_READER_NFC_A or NfcAdapter.FLAG_READER_NFC_B or NfcAdapter.FLAG_READER_NFC_F or NfcAdapter.FLAG_READER_NFC_V or
                        NfcAdapter.FLAG_READER_SKIP_NDEF_CHECK or NfcAdapter.FLAG_READER_NO_PLATFORM_SOUNDS,
                    // some Broadcom chips drop a read when the presence check comes too early (as the old tag screen did)
                    bundleOf(NfcAdapter.EXTRA_READER_PRESENCE_CHECK_DELAY to 5000),
                )
                readerOn = true
            } else if (!wanted && readerOn) {
                adapter?.disableReaderMode(activity)
                readerOn = false
            }
        } catch (e: Exception) {
            // the adapter went away or the activity is finishing: reader mode is off then
            readerOn = false
        }
    }

    private fun onTagRead(id: String) {
        val s = model.state
        if (s.kind != TriggerKind.NFC || s.step != AddStep.CAPTURE) return
        val now = SystemClock.elapsedRealtime()
        if (TriggerAddNfc.isRepeat(lastTagId, lastTagAt, id, now)) return
        lastTagId = id
        lastTagAt = now
        onCaptured(TriggerKind.NFC, id)
    }

    private fun openNfcSettings() {
        try {
            startActivity(Intent(Settings.ACTION_NFC_SETTINGS))
        } catch (e: Exception) {
            PermissionManager.openAppSettings(requireContext())
        }
    }

    // ---- action and finish ------------------------------------------------------------------------------------

    private fun chooseDevice() {
        val active = repo.activeServer()
        chain.start(null, active?.serverUniqueId, active?.serverName, model.state.kind == TriggerKind.SPEECH)
    }

    private val finishOnce = FinishOnce()

    private fun finish(duplicateConfirmed: Boolean = false) {
        val s = model.state
        val kind = s.kind ?: return
        if (!AddTriggerFlow.canSave(s)) return
        // no scan may run while the entry is stored
        stopScan()
        // the password is not kept across process death: a protected device is never saved with an empty one, it is asked for again
        if (AddTriggerFlow.passwordMissing(s, model.password)) {
            TextInputDialogFragment.show(
                childFragmentManager, "add:password_dialog", KEY_PASSWORD, getString(R.string.trigger_password_title),
                getString(R.string.trigger_password_message), getString(R.string.trigger_password_title), null,
                password = true, requireNonBlank = true,
            )
            return
        }
        // the entry may have appeared meanwhile (a second scan, another screen): never store a second one for the same code
        val duplicate = when (kind) {
            TriggerKind.BLUETOOTH -> TriggerAddBluetooth.existing(repo.rows(kind), TriggerAddBluetooth.Device(s.captured.orEmpty(), s.capturedLabel))
            TriggerKind.BEACON -> TriggerAddBeacon.existing(repo.rows(kind), s.captured, s.major, s.minor)
            // a place is not blocked as a duplicate: it is warned about below
            TriggerKind.GEOFENCE -> null
            TriggerKind.SPEECH -> TriggerAddVoice.existing(repo.rows(kind), s.captured, repo.speechNormalize)
            else -> TriggerAddQr.existing(repo.rows(kind), s.captured)
        }
        if (duplicate != null) {
            val text = getString(R.string.trigger_add_already, TriggerKindUi.shownName(kind, s.name))
            if (!s.forRoutine) snackbar(text, null, null)
            else snackbar(text, existingAction()) {
                (parentFragment as? TriggerAddHost)?.onOpenExisting(kind, duplicate.draft.key)
                dismissAllowingStateLoss()
            }
            return
        }
        // a beacon is monitored under its name: two beacons may not share one
        if (kind == TriggerKind.BEACON && TriggerValidation.isDuplicateBeaconName(repo.rows(kind).map { it.draft.name }, s.name)) {
            view?.findViewById<TextInputLayout>(R.id.name_layout)?.error = getString(R.string.trigger_add_beacon_name_taken)
            return
        }
        // a voice name is a phrase the matcher answers to: it may not be the phrase or name of another entry
        if (kind == TriggerKind.SPEECH && TriggerAddVoice.nameTaken(repo.rows(kind), s.name, null, repo.speechNormalize)) {
            view?.findViewById<TextInputLayout>(R.id.name_layout)?.error = getString(R.string.trigger_add_voice_name_taken)
            return
        }
        // the entry of a place needs a valid place; one that is not (state from an old save) goes back to the place step
        if (kind == TriggerKind.GEOFENCE) {
            if (!AddTriggerFlow.canAdvance(s.copy(step = AddStep.CAPTURE))) {
                model.state = s.copy(step = AddStep.CAPTURE, latitude = null, longitude = null)
                render()
                return
            }
            val lat = s.latitude
            val lng = s.longitude
            if (!duplicateConfirmed && lat != null && lng != null && TriggerAddPlace.existing(repo.rows(kind), lat, lng, s.radius) != null) {
                TriggerPlaceDuplicateDialog.show(childFragmentManager)
                return
            }
        }
        val active = repo.activeServer()
        val turnOn = model.turnOn && s.enabledOnSave
        if (!finishOnce.take(s.forRoutine)) return
        val entry: Any =
            when (kind) {
                TriggerKind.NFC -> TriggerAddNfc.entry(s, active?.serverUniqueId, active?.serverName, model.password, turnOn)
                TriggerKind.SPEECH -> TriggerAddVoice.entry(s, active?.serverUniqueId, active?.serverName, model.password, turnOn)
                TriggerKind.WIFI -> TriggerAddWifi.entry(s, active?.serverUniqueId, active?.serverName, model.password, turnOn)
                TriggerKind.BLUETOOTH -> TriggerAddBluetooth.entry(s, active?.serverUniqueId, active?.serverName, model.password, turnOn)
                TriggerKind.BEACON -> TriggerAddBeacon.entry(s, active?.serverUniqueId, active?.serverName, model.password, turnOn)
                TriggerKind.GEOFENCE -> TriggerAddPlace.entry(
                    s, repo.nextPlaceId(),
                    active?.serverUniqueId, active?.serverName, model.password, turnOn,
                )
                else -> TriggerAddQr.entry(s, active?.serverUniqueId, active?.serverName, model.password, turnOn)
            }
        if (repo.listsClosed && !s.returnEntry) {
            Toast.makeText(requireContext().applicationContext, R.string.trigger_refused_lists_closed, Toast.LENGTH_LONG).show()
            model.password = null
            dismissAllowingStateLoss()
            return
        }
        val host = parentFragment as? TriggerAddHost
        val finished = AddTriggerFlow.finish(s, { repo.add(kind, entry) }, { host?.onStarterCaptured(kind, entry) })
        model.password = null
        if (finished !is AddFinished.Stored) {
            dismissAllowingStateLoss()
            return
        }
        val source = finished.source
        val masterOff = !TriggerMasterPrefs.isOn(requireContext(), kind)
        host?.onTriggerAdded(kind, source, s.name.trim(), turnOn && masterOff)
        dismissAllowingStateLoss()
    }

    private fun snackbar(text: String, action: String?, onAction: (() -> Unit)?) {
        val v = view ?: return
        Snackbar.make(v, text, Snackbar.LENGTH_LONG).apply {
            if (action != null && onAction != null) setAction(action) { onAction() }
        }.show()
    }

    companion object {
        const val TAG = "add_trigger_flow"
        private const val ARG_PRESET = "preset"
        private const val KEY_PASSWORD = "add:password_result"
        private const val KEY_SSID = "add:ssid_result"
        private const val KEY_PHRASE = "add:phrase_result"
        private const val TAG_RADIUS = "add:radius_dialog"
        private const val EXTRA_LATITUDE = "latitude"
        private const val EXTRA_LONGITUDE = "longitude"
        private const val EXTRA_ADDRESS = "location_address"
        private const val QRCodeCaptureActivity_EXTRA = "QRCODE"

        fun show(fm: FragmentManager, preset: AddTriggerState? = null) {
            if (fm.isStateSaved || fm.findFragmentByTag(TAG) != null) return
            AddTriggerFlowFragment().apply {
                if (preset != null) arguments = Bundle().apply { putSerializable(ARG_PRESET, HashMap(preset.toMap())) }
            }.show(fm, TAG)
        }
    }
}
