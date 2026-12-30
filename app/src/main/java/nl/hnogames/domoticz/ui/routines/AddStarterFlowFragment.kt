package nl.hnogames.domoticz.ui.routines

import nl.hnogames.domoticz.ui.message.AppMessage
import nl.hnogames.domoticz.ui.message.AppMessages
import nl.hnogames.domoticz.ui.message.MessageKind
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
import com.google.android.material.progressindicator.LinearProgressIndicator
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import nl.hnogames.domoticz.QRCodeCaptureActivity
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.permissions.Feature
import nl.hnogames.domoticz.utils.WifiReader
import nl.hnogames.domoticz.permissions.PermissionGate
import nl.hnogames.domoticz.permissions.PermissionManager
import nl.hnogames.domoticz.speech.SpeechSheet
import nl.hnogames.domoticz.routines.StarterKind
import nl.hnogames.domoticz.routines.engine.RoutineStore
import nl.hnogames.domoticz.ui.routines.editor.StarterChange
import nl.hnogames.domoticz.ui.dialog.NumberInputDialogFragment
import nl.hnogames.domoticz.ui.dialog.TextInputDialogFragment

/** What the add flow tells the routine editor that shows it. */
interface StarterAddHost {
    /** What was captured, as the entry of its kind. Nothing is stored by the flow. */
    fun onStarterCaptured(kind: StarterKind, entry: Any)
}

/** State of the add flow. The step data lives in [SavedStateHandle], so rotation and process death keep it. */
class AddStarterViewModel(private val handle: SavedStateHandle) : ViewModel() {
    var state: AddStarterState
        @Suppress("UNCHECKED_CAST")
        get() = AddStarterState.fromMap(handle.get<HashMap<String, Any?>>(KEY))
        set(value) {
            handle[KEY] = HashMap(value.toMap())
        }

    private companion object {
        const val KEY = "add_state"
    }
}

/** The flow hands back one starter, however often Finish is tapped while it closes. */
internal class FinishOnce {
    private var taken = false

    fun take(): Boolean {
        if (taken) return false
        taken = true
        return true
    }
}

/**
 * Full-screen add flow of a routine: Source, Capture, Name. QR, NFC, Wi-Fi, Bluetooth, beacons, places and voice are wired (QR scans with the camera, NFC reads a tag in reader mode while the capture step is visible, Wi-Fi offers the connected and nearby networks or a typed name, Bluetooth lists the paired devices, a beacon is scanned for on a tap or typed, a voice phrase is spoken or typed). Back goes one step back and leaves the flow at the
 * first step. The flow stores nothing: the last step hands the entry to the [StarterAddHost].
 */
class AddStarterFlowFragment : DialogFragment() {
    private val model: AddStarterViewModel by viewModels()

    /** The starter as it is, when the flow changes one; null when it adds one. */
    @Suppress("UNCHECKED_CAST", "DEPRECATION")
    private val original: AddStarterState?
        get() = (arguments?.getSerializable(ARG_CHANGE) as? HashMap<String, Any?>)?.let { AddStarterState.fromMap(it) }
    private lateinit var repo: StarterRepository
    private lateinit var permissions: PermissionManager
    private var binding = false
    private var resumed = false
    private var readerOn = false
    private var lastTagId: String? = null
    private var lastTagAt = 0L

    // the beacon scan and what it found live only here: the scan never outlives the step (see stopScan), a rotation starts the step afresh
    private var beaconScanner: StarterBeaconScanner? = null
    private val beaconsFound = StarterAddBeacon.Collector()
    private var beaconScanned = false

    // the place step: the preview is made on the first place (a map is not started for the other kinds); a fix never outlives the step (see stopFix)
    private var placeView: StarterPlaceRadiusView? = null
    private var placeFix: StarterPlaceFix? = null
    private var placeStatus = PlaceFixStatus.IDLE

    // the place picker (Leku); its result goes through StarterAddPlace.fromLeku into the state only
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
        repo = StarterRepository.create(requireContext())
        if (savedInstanceState == null) original?.let { model.state = prefilled(it) }
        permissions = PermissionManager.forFragment(this) { feature, granted -> onPermission(feature, granted) }
        TextInputDialogFragment.listen(childFragmentManager, this, KEY_SSID) { text -> onSsidTyped(text) }
        // the phrase of a voice starter, typed or spoken (the capture sheet); a result that comes late is ignored (see onVoicePhrase)
        TextInputDialogFragment.listen(childFragmentManager, this, KEY_PHRASE) { text -> onVoicePhrase(text) }
        SpeechSheet.listenCapture(childFragmentManager, this) { text -> onVoicePhrase(text) }
        NumberInputDialogFragment.listen(childFragmentManager, this) { tag, value -> if (tag == TAG_RADIUS) onRadiusTyped(value) }
    }

    /** A name the flow made itself follows the new choice; one the user gave stays. */
    private fun prefilled(start: AddStarterState): AddStarterState {
        var s = start
        // only the address of such a device is stored; its name is that of the paired device
        if (s.kind == StarterKind.BLUETOOTH && s.capturedLabel == null) {
            val bonded = StarterAddBluetooth.devices(StarterBluetoothReader.read(requireContext()).bonded)
            s = s.copy(capturedLabel = bonded.firstOrNull { it.address.equals(s.captured, ignoreCase = true) }?.name)
        }
        val kind = s.kind ?: return s
        val made = listOf(suggestion(s, emptyList()), StarterTexts.kindName(requireContext(), kind))
        return s.copy(nameEdited = !StarterChange.generated(s.name, made))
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
        AppMessages.sheetStopped(this)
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
        // messages show in this dialog, not under it
        AppMessages.sheetShown(this)
        dialog?.window?.apply {
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            setBackgroundDrawable(ColorDrawable(MaterialColors.getColor(requireView(), com.google.android.material.R.attr.colorSurface, Color.WHITE)))
        }
    }

    override fun onCreateView(inflater: android.view.LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View =
        inflater.inflate(R.layout.fragment_add_starter, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        ViewCompat.setOnApplyWindowInsetsListener(view) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
        val toolbar = view.findViewById<androidx.appcompat.widget.Toolbar>(R.id.add_toolbar)
        if (original != null) toolbar.setTitle(R.string.starter_change)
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
        placeFix = StarterPlaceFix(requireContext(), { lat, lng -> onPlaceFix(lat, lng) }, { onPlaceNoFix() })
        view.findViewById<MaterialButton>(R.id.place_current).setOnClickListener { onPlaceCurrentTap() }
        view.findViewById<MaterialButton>(R.id.place_pick).setOnClickListener { onPlacePickTap() }
        view.findViewById<MaterialButton>(R.id.place_location_settings).setOnClickListener { openLocationSettings() }
        view.findViewById<MaterialButton>(R.id.place_use).setOnClickListener {
            model.state = AddStarterFlow.next(model.state)
            render()
        }
        view.findViewById<MaterialButton>(R.id.place_other).setOnClickListener {
            model.state = AddStarterFlow.chooseOtherPlace(model.state)
            render()
        }
        view.findViewById<TextInputEditText>(R.id.name_input).addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                if (binding) return
                model.state = AddStarterFlow.rename(model.state, s?.toString().orEmpty())
                view.findViewById<TextInputLayout>(R.id.name_layout).error = null
                updateFinish()
            }
        })
        view.findViewById<MaterialButton>(R.id.add_finish).setOnClickListener { finish() }
        val start = model.state
        // later the fields keep what was typed by themselves
        if (savedInstanceState == null && start.changing && start.kind == StarterKind.BEACON) {
            view.findViewById<TextInputEditText>(R.id.beacon_uuid).setText(start.captured)
            view.findViewById<TextInputEditText>(R.id.beacon_major).setText(start.major.toString())
            view.findViewById<TextInputEditText>(R.id.beacon_minor).setText(start.minor.toString())
        }
        render()
    }

    // ---- steps ------------------------------------------------------------------------------------------------

    private fun goBack() {
        val previous = AddStarterFlow.back(model.state)
        if (previous == null) dismissAllowingStateLoss()
        else {
            model.state = previous
            render()
        }
    }

    private fun buildTiles(view: View) {
        val ctx = requireContext()
        val container = view.findViewById<LinearLayout>(R.id.source_tiles)
        container.removeAllViews()
        val density = resources.displayMetrics.density
        for (tile in StarterAddQr.tiles()) {
            val name = StarterTexts.kindName(ctx, tile.kind)
            val card = MaterialCardView(ctx).apply {
                setCardBackgroundColor(MaterialColors.getColor(this, com.google.android.material.R.attr.colorSecondaryContainer))
                strokeWidth = 0
                cardElevation = 0f
                isClickable = tile.enabled
                isFocusable = tile.enabled
                isEnabled = tile.enabled
                alpha = if (tile.enabled) 1f else 0.38f
                contentDescription = if (tile.enabled) name else ctx.getString(R.string.starter_add_source_soon, name)
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                    .apply { bottomMargin = (8 * density).toInt() }
                if (tile.enabled) setOnClickListener {
                    model.state = AddStarterFlow.next(AddStarterFlow.chooseKind(model.state, tile.kind))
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
                setImageResource(StarterKindUi.icon(tile.kind))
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
        val steps = mapOf(AddStep.SOURCE to R.id.step_source, AddStep.CAPTURE to R.id.step_capture, AddStep.NAME_REVIEW to R.id.step_name)
        for ((step, id) in steps) view.findViewById<View>(id).visibility = if (step == s.step) View.VISIBLE else View.GONE
        view.findViewById<LinearProgressIndicator>(R.id.add_progress).apply {
            val count = AddStep.values().size
            val at = s.step.ordinal + 1
            max = count
            setProgressCompat(at, true)
            contentDescription = getString(R.string.starter_add_progress, at, count)
        }
        view.findViewById<View>(R.id.add_finish).visibility = if (s.step == AddStep.NAME_REVIEW) View.VISIBLE else View.GONE
        if (s.step == AddStep.NAME_REVIEW) renderName(view)
        renderCapture()
        syncReader()
        syncScanner()
        updateFinish()
    }

    /** The names a suggestion has to avoid: those of the routines' starters. */
    private fun namesOf(kind: StarterKind): List<String> =
        RoutineStore.of(requireContext()).ready().flatMap { it.starters }.filter { it.kind == kind }.mapNotNull { it.name }

    private fun suggestion(s: AddStarterState, taken: List<String>): String = when (s.kind) {
            StarterKind.NFC -> StarterAddNfc.suggestion(s)
            StarterKind.WIFI -> StarterAddWifi.suggestion(s)
            StarterKind.SPEECH -> StarterAddVoice.suggestion(s)
            StarterKind.BLUETOOTH -> StarterAddBluetooth.suggestion(s)
            StarterKind.BEACON -> StarterAddBeacon.suggestion(s, taken)
            StarterKind.GEOFENCE ->
                StarterAddPlace.suggestion(s, taken, getString(R.string.starter_place_fallback_name))
            else -> StarterAddQr.suggestion(s)
    }

    private fun renderName(view: View) {
        var s = model.state
        val old = original
        // the starter being changed does not count against itself, and keeps its name while its source stays
        val made = if (old != null && s.sameChoice(old)) old.name
        else suggestion(s, s.kind?.let { namesOf(it) }.orEmpty().toMutableList().also { names -> old?.let { names.remove(it.name) } })
        s = AddStarterFlow.suggestName(s, made)
        model.state = s
        binding = true
        val input = view.findViewById<TextInputEditText>(R.id.name_input)
        if (input.text?.toString() != s.name) input.setText(s.name)
        binding = false
    }

    private fun updateFinish() {
        view?.findViewById<View>(R.id.add_finish)?.isEnabled = AddStarterFlow.canSave(model.state)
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
        if (kind != StarterKind.QR || s.step != AddStep.CAPTURE) return
        onCaptured(code)
    }

    /** The capture step got [code] (QR text as hex, the NFC tag id, the Wi-Fi network or the Bluetooth address; [label] is the Bluetooth device name). */
    private fun onCaptured(code: String, label: String? = null) {
        model.state = AddStarterFlow.next(AddStarterFlow.capture(model.state, code, label))
        render()
    }

    // ---- voice capture ----------------------------------------------------------------------------------------

    /** The microphone is asked for only here, from a tap; a grant opens the capture sheet. */
    private fun onVoiceSpeakTap() {
        val s = model.state
        if (s.kind != StarterKind.SPEECH || s.step != AddStep.CAPTURE) return
        if (PermissionGate.isUsable(requireContext(), Feature.SPEECH)) SpeechSheet.showCapture(childFragmentManager)
        else permissions.request(Feature.SPEECH)
    }

    /** "Type the phrase": the text dialog lives in the child fragment manager, so it survives a rotation. */
    private fun askPhrase() {
        TextInputDialogFragment.show(
            childFragmentManager, "add:phrase_dialog", KEY_PHRASE, getString(R.string.starter_add_voice_type_title), null,
            getString(R.string.starter_add_voice_type_hint), model.state.takeIf { it.changing }?.captured,
            requireNonBlank = true, phraseRule = true,
        )
    }

    /** A phrase was spoken or typed: an entry that already answers to it is offered for opening, otherwise the flow goes on. */
    private fun onVoicePhrase(raw: String) {
        val s = model.state
        if (s.kind != StarterKind.SPEECH || s.step != AddStep.CAPTURE) return
        val phrase = StarterAddVoice.phrase(raw, repo.speechNormalize) ?: return
        // the typed dialog refuses a long phrase on the field; this is the backstop and the only check of a spoken one
        if (StarterAddVoice.tooLong(phrase)) {
            snackbar(getString(R.string.starter_add_voice_error_long, StarterAddVoice.MAX_PHRASE_CHARS), null, null)
            return
        }
        model.state = AddStarterFlow.next(AddStarterFlow.capture(s, phrase))
        render()
    }

    // ---- Wi-Fi capture ----------------------------------------------------------------------------------------

    /** The networks are read from the last scan results when the step shows (no scan is started; Android throttles it). */
    private fun renderWifi(view: View) {
        val ctx = requireContext()
        val snap = WifiReader.read(ctx, Feature.WIFI_TRIGGER)
        val o = StarterAddWifi.options(snap.wifiOn, snap.locationGranted, snap.connectedRaw, snap.scanRaw)
        val connected = view.findViewById<LinearLayout>(R.id.wifi_connected)
        val list = view.findViewById<LinearLayout>(R.id.wifi_list)
        connected.removeAllViews()
        list.removeAllViews()
        val current = model.state.takeIf { it.changing }?.captured
        o.connected?.let { connected.addView(networkButton(it, true, it == current)) }
        // the chosen network is offered also when it is not around
        if (current != null && current != o.connected && current !in o.networks) {
            list.addView(networkButton(current, false, true))
        }
        for (ssid in o.networks) list.addView(networkButton(ssid, false, ssid == current))
        view.findViewById<View>(R.id.wifi_connected_label).visibility = if (o.connected != null) View.VISIBLE else View.GONE
        view.findViewById<View>(R.id.wifi_nearby_label).visibility = if (o.networks.isNotEmpty()) View.VISIBLE else View.GONE
        view.findViewById<View>(R.id.wifi_none).visibility =
            if (!o.wifiOff && !o.needsLocation && o.connected == null && o.networks.isEmpty() && current == null) View.VISIBLE else View.GONE
        view.findViewById<View>(R.id.wifi_off_text).visibility = if (o.wifiOff) View.VISIBLE else View.GONE
        view.findViewById<View>(R.id.wifi_off_button).visibility = if (o.wifiOff) View.VISIBLE else View.GONE
        view.findViewById<View>(R.id.wifi_location_text).visibility = if (o.needsLocation) View.VISIBLE else View.GONE
        view.findViewById<View>(R.id.wifi_location_button).visibility = if (o.needsLocation) View.VISIBLE else View.GONE
        val locationManager = ctx.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        val servicesOn = locationManager == null || LocationManagerCompat.isLocationEnabled(locationManager)
        view.findViewById<View>(R.id.wifi_services_text).visibility = if (StarterAddWifi.showLocationServicesHint(o, servicesOn)) View.VISIBLE else View.GONE
    }

    private fun networkButton(ssid: String, tonal: Boolean, current: Boolean): MaterialButton {
        val ctx = requireContext()
        val style = if (tonal) com.google.android.material.R.attr.materialButtonStyle else com.google.android.material.R.attr.materialButtonOutlinedStyle
        return MaterialButton(ctx, null, style).apply {
            // the SSID is shown made safe (see StarterDisplayText); the click uses the raw one
            text = StarterDisplayText.of(ssid)
            isAllCaps = false
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            minHeight = (48 * resources.displayMetrics.density).toInt()
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = (8 * resources.displayMetrics.density).toInt() }
            if (current) markCurrent(this)
            setOnClickListener { onNetworkChosen(ssid) }
        }
    }

    private fun onNetworkChosen(raw: String?) {
        val ssid = StarterAddWifi.normalize(raw)
        val s = model.state
        if (ssid == null) {
            snackbar(getString(R.string.starter_add_wifi_invalid), null, null)
            return
        }
        if (s.kind != StarterKind.WIFI || s.step != AddStep.CAPTURE) return
        onCaptured(ssid)
    }

    /** "Hidden network / enter name": the text dialog lives in the child fragment manager, so it survives a rotation. */
    private fun askSsid() {
        TextInputDialogFragment.show(
            childFragmentManager, "add:ssid_dialog", KEY_SSID, getString(R.string.starter_add_wifi_name_title), null,
            getString(R.string.starter_add_wifi_name_hint), null, requireNonBlank = true, ssidRule = true,
        )
    }

    private fun onSsidTyped(text: String) {
        // the dialog already refuses these; this is the backstop. Scanned names are not checked (see StarterAddWifi.validateTyped)
        if (StarterAddWifi.validateTyped(text) != null) {
            snackbar(getString(R.string.starter_add_wifi_invalid), null, null)
            return
        }
        onNetworkChosen(text)
    }

    private fun openWifiSettings() {
        try {
            startActivity(Intent(StarterAddWifi.settingsAction(Build.VERSION.SDK_INT)))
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
        val snap = StarterBluetoothReader.read(ctx)
        val readiness = StarterAddBluetooth.readiness(snap.hasAdapter, snap.permissionGranted, snap.enabled)
        val devices = if (readiness == StarterAddBluetooth.Readiness.READY) StarterAddBluetooth.devices(snap.bonded) else emptyList()
        val list = view.findViewById<LinearLayout>(R.id.bt_list)
        list.removeAllViews()
        val chosen = model.state.takeIf { it.changing }
        val current = chosen?.captured
        if (current != null && devices.none { it.address.equals(current, ignoreCase = true) }) {
            list.addView(deviceButton(StarterAddBluetooth.Device(current, StarterAddBluetooth.displayText(chosen.capturedLabel)))
                .also(::markCurrent))
        }
        for (d in devices) list.addView(deviceButton(d).also { if (d.address.equals(current, ignoreCase = true)) markCurrent(it) })
        val status = view.findViewById<TextView>(R.id.bt_status)
        val action = view.findViewById<MaterialButton>(R.id.bt_action)
        val text = when (readiness) {
            StarterAddBluetooth.Readiness.NO_HARDWARE -> R.string.bluetooth_not_supported
            StarterAddBluetooth.Readiness.PERMISSION_NEEDED -> R.string.starter_add_bt_permission
            StarterAddBluetooth.Readiness.OFF -> R.string.starter_add_bt_off
            StarterAddBluetooth.Readiness.READY -> if (devices.isEmpty()) R.string.starter_add_bt_none else 0
        }
        status.visibility = if (text == 0) View.GONE else View.VISIBLE
        if (text != 0) status.setText(text)
        val actionText = when (readiness) {
            StarterAddBluetooth.Readiness.PERMISSION_NEEDED -> R.string.starter_add_bt_permission_button
            StarterAddBluetooth.Readiness.OFF -> R.string.starter_add_bt_on_button
            else -> 0
        }
        action.visibility = if (actionText == 0) View.GONE else View.VISIBLE
        if (actionText != 0) action.setText(actionText)
        view.findViewById<View>(R.id.bt_settings).visibility =
            if (readiness == StarterAddBluetooth.Readiness.OFF || readiness == StarterAddBluetooth.Readiness.READY) View.VISIBLE else View.GONE
    }

    private fun deviceButton(d: StarterAddBluetooth.Device): MaterialButton {
        val label = StarterAddBluetooth.label(d)
        return MaterialButton(requireContext(), null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = label
            isAllCaps = false
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            minHeight = (48 * resources.displayMetrics.density).toInt()
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = (8 * resources.displayMetrics.density).toInt() }
            setOnClickListener {
                val s = model.state
                if (s.kind == StarterKind.BLUETOOTH && s.step == AddStep.CAPTURE) onCaptured(d.address, d.name)
            }
        }
    }

    /** The one button of the step, only on a user tap: ask for the permission, or ask the system to turn Bluetooth on. */
    private fun onBluetoothAction() {
        val snap = StarterBluetoothReader.read(requireContext())
        when (StarterAddBluetooth.readiness(snap.hasAdapter, snap.permissionGranted, snap.enabled)) {
            StarterAddBluetooth.Readiness.PERMISSION_NEEDED -> permissions.request(Feature.BLUETOOTH_TRIGGER, false)
            StarterAddBluetooth.Readiness.OFF -> try {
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
        val snap = StarterBeaconReader.read(ctx)
        val ready = snap.readiness == StarterAddBluetooth.Readiness.READY
        val scanning = beaconScanner?.running == true
        val list = view.findViewById<LinearLayout>(R.id.beacon_list)
        list.removeAllViews()
        val seen = beaconsFound.list()
        for (b in seen) list.addView(beaconButton(b))
        val text = when {
            snap.readiness == StarterAddBluetooth.Readiness.NO_HARDWARE -> R.string.beacon_not_supported
            snap.readiness == StarterAddBluetooth.Readiness.PERMISSION_NEEDED -> R.string.starter_add_beacon_permission
            snap.readiness == StarterAddBluetooth.Readiness.OFF -> R.string.starter_add_beacon_off
            scanning -> R.string.starter_add_beacon_scanning
            beaconScanned && seen.isEmpty() -> R.string.starter_add_beacon_none
            !snap.locationServicesOn -> R.string.starter_add_beacon_services
            else -> 0
        }
        val status = view.findViewById<TextView>(R.id.beacon_status)
        status.visibility = if (text == 0) View.GONE else View.VISIBLE
        if (text != 0) status.setText(text)
        val button = view.findViewById<MaterialButton>(R.id.beacon_scan)
        val buttonText = when {
            snap.readiness == StarterAddBluetooth.Readiness.PERMISSION_NEEDED -> R.string.starter_add_beacon_permission_button
            scanning -> R.string.starter_add_beacon_stop
            ready -> R.string.starter_add_beacon_scan
            else -> 0
        }
        button.visibility = if (buttonText == 0) View.GONE else View.VISIBLE
        if (buttonText != 0) button.setText(buttonText)
        view.findViewById<View>(R.id.beacon_progress).visibility = if (scanning) View.VISIBLE else View.GONE
        view.findViewById<View>(R.id.beacon_bt_settings).visibility = if (snap.readiness == StarterAddBluetooth.Readiness.OFF) View.VISIBLE else View.GONE
    }

    private fun beaconButton(b: StarterAddBeacon.Seen): MaterialButton {
        // the UUID is shown made safe (see StarterDisplayText); the click uses the raw one
        val label = StarterAddBeacon.label(b.uuid, b.major, b.minor)
        return MaterialButton(requireContext(), null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = label
            isAllCaps = false
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            minHeight = (48 * resources.displayMetrics.density).toInt()
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = (8 * resources.displayMetrics.density).toInt() }
            val s = model.state
            if (s.changing && b.uuid.equals(s.captured, ignoreCase = true) && b.major == s.major && b.minor == s.minor) {
                markCurrent(this)
            }
            setOnClickListener { onBeaconChosen(b.uuid, b.major, b.minor) }
        }
    }

    /** The choice the starter has now: a check mark, and said by a screen reader. */
    private fun markCurrent(button: MaterialButton) {
        button.setIconResource(R.drawable.check_24px)
        button.contentDescription = getString(R.string.starter_change_current, button.text)
    }

    /** The scan button, only on a user tap: ask for the permission, start the scan, or stop it. */
    private fun onBeaconScanTap() {
        val ctx = requireContext()
        when (StarterBeaconReader.read(ctx).readiness) {
            StarterAddBluetooth.Readiness.PERMISSION_NEEDED -> permissions.request(Feature.BEACON, false)
            StarterAddBluetooth.Readiness.READY -> if (beaconScanner?.running == true) stopScan() else startBeaconScan(ctx)
            else -> renderCapture()
        }
    }

    private fun startBeaconScan(ctx: Context) {
        val s = model.state
        if (!StarterAddBeacon.scanMayRun(s, resumed)) return
        val scanner = beaconScanner ?: StarterBeaconScanner(
            ctx,
            { seen, rssi -> if (isAdded && view != null && beaconsFound.add(seen, rssi)) renderCapture() },
            { if (isAdded && view != null) renderCapture() },
        ).also { beaconScanner = it }
        beaconsFound.clear()
        beaconScanned = true
        if (!scanner.start()) {
            snackbar(getString(R.string.starter_add_beacon_failed), null, null)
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
        if (!StarterAddBeacon.scanMayRun(model.state, resumed)) beaconScanner?.stop()
        if (!StarterAddPlace.fixMayRun(model.state, resumed)) stopFix()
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
        val m = StarterAddBeacon.manual(uuid.text, major.text, minor.text)
        view.findViewById<TextInputLayout>(R.id.beacon_uuid_layout).error = if (m.uuid != null) null else getString(R.string.beacon_error_uuid)
        view.findViewById<TextInputLayout>(R.id.beacon_major_layout).error = if (m.major != null) null else getString(R.string.beacon_error_number)
        view.findViewById<TextInputLayout>(R.id.beacon_minor_layout).error = if (m.minor != null) null else getString(R.string.beacon_error_number)
        if (m.valid) onBeaconChosen(m.uuid!!, m.major!!, m.minor!!)
    }

    /** A beacon was chosen (scanned or typed): the flow goes on. */
    private fun onBeaconChosen(uuid: String, major: Int, minor: Int) {
        val s = model.state
        if (s.kind != StarterKind.BEACON || s.step != AddStep.CAPTURE) return
        stopScan()
        model.state = AddStarterFlow.next(AddStarterFlow.captureBeacon(s, uuid, major, minor))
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
        view.findViewById<View>(R.id.place_pick).visibility = if (StarterAddPlace.mapsKeyUsable(getString(R.string.google_maps_key))) View.VISIBLE else View.GONE
        val status = view.findViewById<TextView>(R.id.place_status)
        status.visibility = if (placeStatus.text == 0) View.GONE else View.VISIBLE
        if (placeStatus.text != 0) status.setText(placeStatus.text)
        view.findViewById<View>(R.id.place_location_settings).visibility = if (placeStatus == PlaceFixStatus.LOCATION_OFF) View.VISIBLE else View.GONE
        view.findViewById<View>(R.id.place_current).isEnabled = placeStatus != PlaceFixStatus.LOCATING
        if (!chosen) return
        val shown = placeView ?: StarterPlaceRadiusView(
            this, view.findViewById(R.id.place_editor),
            onSlide = { position -> setPlaceRadius(StarterAddPlace.metresAt(position)) },
            onSlideDone = { },
            onExact = { askRadius() },
        ).also { placeView = it }
        shown.render(lat, lng, s.radius, StarterAddPlace.sliderPosition(s.radius))
    }

    private fun placeStep(): Boolean = model.state.let { it.kind == StarterKind.GEOFENCE && it.step == AddStep.CAPTURE }

    private fun setPlaceRadius(metres: Int) {
        if (!placeStep()) return
        model.state = AddStarterFlow.setRadius(model.state, metres)
        renderCapture()
    }

    private fun askRadius() {
        if (!placeStep()) return
        NumberInputDialogFragment.show(
            childFragmentManager, TAG_RADIUS, getString(R.string.starter_place_enter_exact), null, getString(R.string.radius),
            model.state.radius.toString(), StarterRadius.MIN, StarterRadius.MAX,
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
        if (!StarterAddPlace.fixMayRun(model.state, resumed)) return
        placeStatus = if (placeFix?.start() == true) PlaceFixStatus.LOCATING else PlaceFixStatus.NO_FIX
        renderCapture()
    }

    private fun onPlaceFix(lat: Double, lng: Double) {
        if (view == null || !StarterAddPlace.fixMayRun(model.state, resumed)) return
        onPlaceCaptured(lat, lng, null)
    }

    private fun onPlaceNoFix() {
        if (view == null || !StarterAddPlace.fixMayRun(model.state, resumed)) return
        placeStatus = if (PlaceFixStatus.locationOn(requireContext())) PlaceFixStatus.NO_FIX else PlaceFixStatus.LOCATION_OFF
        renderCapture()
    }

    private fun onPlacePickTap() {
        if (!placeStep()) return
        val s = model.state
        val intent = Intent(requireContext(), LocationPickerActivity::class.java)
        // back from the radius drops the place; a changed one still opens the map where it was
        val at = s.takeIf { it.latitude != null && it.longitude != null } ?: original
        if (at?.latitude != null && at.longitude != null) {
            intent.putExtra(EXTRA_LATITUDE, at.latitude)
            intent.putExtra(EXTRA_LONGITUDE, at.longitude)
        }
        placePicker.launch(intent)
    }

    private fun onPlacePicked(data: Intent?) {
        // a missing extra is never read as (0, 0); the address is untrusted text, only shown through StarterDisplayText
        val p = StarterAddPlace.fromLeku(
            data?.hasExtra(EXTRA_LATITUDE) == true, data?.getDoubleExtra(EXTRA_LATITUDE, 0.0) ?: 0.0,
            data?.hasExtra(EXTRA_LONGITUDE) == true, data?.getDoubleExtra(EXTRA_LONGITUDE, 0.0) ?: 0.0,
            data?.getStringExtra(EXTRA_ADDRESS),
        ) ?: return
        if (placeStep()) onPlaceCaptured(p.latitude, p.longitude, p.address)
    }

    private fun onPlaceCaptured(lat: Double, lng: Double, label: String?) {
        stopFix()
        placeStatus = PlaceFixStatus.IDLE
        model.state = AddStarterFlow.capturePlace(model.state, lat, lng, label)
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

    private fun nfcReadiness(): StarterAddNfc.Readiness {
        val adapter = NfcAdapter.getDefaultAdapter(requireContext())
        return StarterAddNfc.readiness(adapter != null, adapter?.isEnabled == true)
    }

    /** The capture step shows the QR scan button, the NFC state or the Wi-Fi network choice, and the matching words. */
    private fun renderCapture() {
        val view = view ?: return
        val kind = model.state.kind
        val nfc = kind == StarterKind.NFC
        val wifi = kind == StarterKind.WIFI
        val bluetooth = kind == StarterKind.BLUETOOTH
        val beacon = kind == StarterKind.BEACON
        val place = kind == StarterKind.GEOFENCE
        val voice = kind == StarterKind.SPEECH
        view.findViewById<TextView>(R.id.capture_title).setText(
            when (kind) {
                StarterKind.NFC -> R.string.starter_add_capture_nfc_title
                StarterKind.WIFI -> R.string.starter_add_wifi_title
                StarterKind.BLUETOOTH -> R.string.starter_add_bt_title
                StarterKind.BEACON -> R.string.starter_add_beacon_title
                StarterKind.GEOFENCE -> R.string.starter_add_place_title
                StarterKind.SPEECH -> R.string.starter_add_voice_title
                else -> R.string.starter_add_capture_title
            }
        )
        view.findViewById<TextView>(R.id.capture_text).setText(
            when (kind) {
                StarterKind.NFC -> R.string.starter_add_capture_nfc_text
                StarterKind.WIFI -> R.string.starter_add_wifi_text
                StarterKind.BLUETOOTH -> R.string.starter_add_bt_text
                StarterKind.BEACON -> R.string.starter_add_beacon_text
                StarterKind.GEOFENCE -> R.string.starter_add_place_text
                StarterKind.SPEECH -> R.string.starter_add_voice_text
                else -> R.string.starter_add_capture_text
            }
        )
        val phrase = model.state.takeIf { voice && it.changing }?.captured
        if (phrase != null) {
            view.findViewById<TextView>(R.id.capture_text).text =
                getString(R.string.starter_change_voice, StarterDisplayText.of(phrase))
        }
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
                StarterAddNfc.Readiness.READY -> R.string.starter_add_nfc_waiting
                StarterAddNfc.Readiness.OFF -> R.string.starter_add_nfc_off
                StarterAddNfc.Readiness.NO_HARDWARE -> R.string.nfc_not_supported
            }
        )
        settings.visibility = if (readiness == StarterAddNfc.Readiness.OFF) View.VISIBLE else View.GONE
    }

    /** Reader mode is on only while the NFC capture step is in front: enabled from onResume, disabled in onPause and when the step changes. */
    private fun syncReader() {
        val activity = activity ?: return
        val adapter = NfcAdapter.getDefaultAdapter(activity)
        val wanted = adapter != null && StarterAddNfc.readerWanted(model.state, resumed, nfcReadiness())
        try {
            if (wanted && !readerOn) {
                adapter!!.enableReaderMode(
                    activity,
                    { tag ->
                        val id = StarterAddNfc.tagId(tag.id)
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
        if (s.kind != StarterKind.NFC || s.step != AddStep.CAPTURE) return
        val now = SystemClock.elapsedRealtime()
        if (StarterAddNfc.isRepeat(lastTagId, lastTagAt, id, now)) return
        lastTagId = id
        lastTagAt = now
        onCaptured(id)
    }

    private fun openNfcSettings() {
        try {
            startActivity(Intent(Settings.ACTION_NFC_SETTINGS))
        } catch (e: Exception) {
            PermissionManager.openAppSettings(requireContext())
        }
    }

    // ---- finish -----------------------------------------------------------------------------------------------

    private val finishOnce = FinishOnce()

    private fun finish() {
        val s = model.state
        val kind = s.kind ?: return
        if (!AddStarterFlow.canSave(s)) return
        // no scan may run while the entry is handed back
        stopScan()
        // the entry of a place needs a valid place; one that is not (state from an old save) goes back to the place step
        if (kind == StarterKind.GEOFENCE && !AddStarterFlow.canAdvance(s.copy(step = AddStep.CAPTURE))) {
            model.state = s.copy(step = AddStep.CAPTURE, latitude = null, longitude = null)
            render()
            return
        }
        if (!finishOnce.take()) return
        val entry: Any = when (kind) {
            StarterKind.NFC -> StarterAddNfc.entry(s)
            StarterKind.SPEECH -> StarterAddVoice.entry(s)
            StarterKind.WIFI -> StarterAddWifi.entry(s)
            StarterKind.BLUETOOTH -> StarterAddBluetooth.entry(s)
            StarterKind.BEACON -> StarterAddBeacon.entry(s)
            // the routine editor gives the place its id
            StarterKind.GEOFENCE -> StarterAddPlace.entry(s, 0)
            else -> StarterAddQr.entry(s)
        }
        (parentFragment as? StarterAddHost)?.onStarterCaptured(kind, entry)
        dismissAllowingStateLoss()
    }

    private fun snackbar(text: String, action: String?, onAction: (() -> Unit)?, kind: MessageKind = MessageKind.ERROR) {
        val v = view ?: return
        val message = AppMessage(text, kind, true, action, onAction?.let { run -> Runnable { run() } })
        if (message.hasAction) AppMessages.offer(v, message) else AppMessages.show(v.context, message, v)
    }

    companion object {
        const val TAG = "add_trigger_flow"
        private const val ARG_CHANGE = "change"
        private const val KEY_SSID = "add:ssid_result"
        private const val KEY_PHRASE = "add:phrase_result"
        private const val TAG_RADIUS = "add:radius_dialog"
        private const val EXTRA_LATITUDE = "latitude"
        private const val EXTRA_LONGITUDE = "longitude"
        private const val EXTRA_ADDRESS = "location_address"
        private const val QRCodeCaptureActivity_EXTRA = "QRCODE"

        /** With [change], the flow opens filled with that starter and changes it. */
        fun show(fm: FragmentManager, change: AddStarterState? = null) {
            if (fm.isStateSaved || fm.findFragmentByTag(TAG) != null) return
            AddStarterFlowFragment().apply {
                if (change != null) arguments = bundleOf(ARG_CHANGE to HashMap(change.toMap()))
            }.show(fm, TAG)
        }
    }
}
