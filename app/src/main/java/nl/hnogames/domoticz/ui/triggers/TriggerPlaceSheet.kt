package nl.hnogames.domoticz.ui.triggers

import android.app.Activity
import android.app.Dialog
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.os.bundleOf
import androidx.fragment.app.FragmentManager
import com.adevinta.leku.LocationPickerActivity
import com.google.android.gms.maps.model.LatLng
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.android.material.button.MaterialButton
import com.google.android.material.snackbar.Snackbar
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.permissions.Feature
import nl.hnogames.domoticz.permissions.PermissionGate
import nl.hnogames.domoticz.permissions.PermissionManager
import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.triggers.routine.RoutineStore
import nl.hnogames.domoticz.ui.dialog.NumberInputDialogFragment

/** The pure rules of editing the radius of a stored place. */
object TriggerPlaceEditing {
    /** The slider position that shows [stored]. An old entry may hold a radius outside 50..10000: the slider only clamps, for display. */
    fun displayPosition(stored: Int?): Int = TriggerAddPlace.sliderPosition(stored ?: TriggerRadius.DEFAULT)

    /**
     * The edit for a slider that ended at [position], or null when nothing has to be written: the position is the one that already shows
     * [stored] (the user did not change it, so an old radius outside the scale is kept as it is).
     */
    fun slideEdit(stored: Int?, position: Int): TriggerEdit.SetRadius? {
        val p = position.coerceIn(0, TriggerAddPlace.SLIDER_MAX)
        if (p == displayPosition(stored)) return null
        return radiusEdit(stored, TriggerAddPlace.metresAt(p))
    }

    /** The edit for a typed radius, or null when it is the stored one or outside the allowed range. */
    fun radiusEdit(stored: Int?, metres: Int): TriggerEdit.SetRadius? =
        if (metres == stored || metres !in TriggerRadius.RANGE) null else TriggerEdit.SetRadius(metres)
}

/**
 * Edits the place of a stored geofence trigger: a preview with the radius slider, "Enter exact", "Use current location" and "Pick on
 * map". Every change is saved at once through [TriggerEntryEditor]. The radius is written only when the user changed it. The entry is
 * found by the key in the arguments; the place and radius in progress are kept in the saved state as plain numbers.
 */
class TriggerPlaceSheet : BottomSheetDialogFragment() {
    private val key: TriggerKey get() = TriggerKey(requireArguments().getString(ARG_ID), requireArguments().getInt(ARG_OCC))

    private lateinit var repo: TriggerRepository
    private lateinit var editor: TriggerEntryEditor
    private lateinit var permissions: PermissionManager
    private var radiusView: TriggerPlaceRadiusView? = null
    private var fix: TriggerPlaceFix? = null
    private var status = PlaceFixStatus.IDLE
    private var resumed = false

    // the place and radius as shown (a slide in progress too); the stored ones are read from the repository when needed
    private var lat: Double? = null
    private var lng: Double? = null
    private var radius: Int? = null

    private val picker = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) onPicked(result.data)
    }

    override fun getTheme(): Int = R.style.AppTheme_BottomSheetDialog

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        repo = TriggerRepository.create(requireContext())
        editor = TriggerEntryEditor(repo, RoutineStore.claimedBy(requireContext()))
        permissions = PermissionManager.forFragment(this) { feature, granted -> onPermission(feature, granted) }
        if (savedInstanceState != null) {
            if (savedInstanceState.getBoolean(S_HAS_PLACE)) {
                lat = savedInstanceState.getDouble(S_LAT)
                lng = savedInstanceState.getDouble(S_LNG)
            }
            if (savedInstanceState.containsKey(S_RADIUS)) radius = savedInstanceState.getInt(S_RADIUS)
        } else {
            val d = stored()
            lat = d?.latLng?.latitude
            lng = d?.latLng?.longitude
            radius = d?.radius
        }
        NumberInputDialogFragment.listen(childFragmentManager, this) { tag, value -> if (tag == TAG_EXACT) onExact(value) }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        val la = lat
        val ln = lng
        outState.putBoolean(S_HAS_PLACE, la != null && ln != null)
        if (la != null && ln != null) {
            outState.putDouble(S_LAT, la)
            outState.putDouble(S_LNG, ln)
        }
        radius?.let { outState.putInt(S_RADIUS, it) }
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val dialog = super.onCreateDialog(savedInstanceState)
        (dialog as? BottomSheetDialog)?.behavior?.apply {
            skipCollapsed = true
            state = BottomSheetBehavior.STATE_EXPANDED
        }
        return dialog
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View =
        inflater.inflate(R.layout.sheet_trigger_place, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        radiusView = TriggerPlaceRadiusView(
            this, view,
            onSlide = { position ->
                radius = TriggerAddPlace.metresAt(position)
                render()
            },
            onSlideDone = { position -> onSlideDone(position) },
            onExact = { askExact() },
        )
        fix = TriggerPlaceFix(requireContext(), { la, ln -> onFix(la, ln) }, { onNoFix() })
        view.findViewById<MaterialButton>(R.id.place_current).setOnClickListener { onCurrentTap() }
        view.findViewById<MaterialButton>(R.id.place_pick).apply {
            visibility = if (TriggerAddPlace.mapsKeyUsable(getString(R.string.google_maps_key))) View.VISIBLE else View.GONE
            setOnClickListener { onPickTap() }
        }
        view.findViewById<MaterialButton>(R.id.place_location_settings).setOnClickListener { openLocationSettings() }
        render()
    }

    override fun onResume() {
        super.onResume()
        resumed = true
    }

    override fun onPause() {
        resumed = false
        stopFix()
        super.onPause()
    }

    override fun onStop() {
        stopFix()
        super.onStop()
    }

    override fun onDestroyView() {
        stopFix()
        fix = null
        radiusView = null
        super.onDestroyView()
    }

    private fun stopFix() {
        fix?.cancel()
        if (status == PlaceFixStatus.LOCATING) status = PlaceFixStatus.IDLE
    }

    private fun stored(): TriggerDraft? = repo.rows(TriggerKind.GEOFENCE).firstOrNull { it.draft.key == key }?.draft

    private fun render() {
        val view = view ?: return
        val shown = radius ?: TriggerRadius.DEFAULT
        radiusView?.render(lat, lng, shown, TriggerPlaceEditing.displayPosition(radius))
        val text = view.findViewById<TextView>(R.id.place_status)
        text.visibility = if (status.text == 0) View.GONE else View.VISIBLE
        if (status.text != 0) text.setText(status.text)
        view.findViewById<View>(R.id.place_location_settings).visibility = if (status == PlaceFixStatus.LOCATION_OFF) View.VISIBLE else View.GONE
        view.findViewById<View>(R.id.place_current).isEnabled = status != PlaceFixStatus.LOCATING
    }

    /** Writes [edit] and tells the detail screen and the hub. */
    private fun write(edit: TriggerEdit) {
        when (val outcome = editor.apply(TriggerKind.GEOFENCE, key, edit)) {
            is TriggerEntryEditor.Outcome.Saved -> {
                hubHostOf(this)?.onTriggerChanged()
                parentFragmentManager.setFragmentResult(RESULT_KEY, bundleOf())
            }
            is TriggerEntryEditor.Outcome.Refused -> message(TriggerTexts.refusal(requireContext(), outcome.reason))
            TriggerEntryEditor.Outcome.Gone -> {
                message(getString(R.string.trigger_gone))
                hubHostOf(this)?.onTriggerChanged()
                dismissAllowingStateLoss()
            }
            else -> Unit
        }
    }

    // ---- radius ----------------------------------------------------------------------------------------------

    private fun onSlideDone(position: Int) {
        val saved = stored()?.radius
        val edit = TriggerPlaceEditing.slideEdit(saved, position)
        if (edit == null) {
            // not changed: show what is stored, which may lie outside the slider scale
            radius = saved
            render()
            return
        }
        radius = edit.radius
        write(edit)
        render()
    }

    private fun askExact() {
        val current = radius ?: stored()?.radius ?: TriggerRadius.DEFAULT
        NumberInputDialogFragment.show(
            childFragmentManager, TAG_EXACT, getString(R.string.trigger_place_enter_exact), null, getString(R.string.radius),
            current.toString(), TriggerRadius.MIN, TriggerRadius.MAX,
        )
    }

    private fun onExact(value: Int) {
        val edit = TriggerPlaceEditing.radiusEdit(stored()?.radius, value)
        radius = value.coerceIn(TriggerRadius.MIN, TriggerRadius.MAX)
        if (edit != null) write(edit)
        render()
    }

    // ---- location --------------------------------------------------------------------------------------------

    private fun setPlace(la: Double, ln: Double) {
        if (!TriggerAddPlace.validCoordinates(la, ln)) return
        lat = la
        lng = ln
        write(TriggerEdit.SetLocation(LatLng(la, ln)))
        render()
    }

    private fun onCurrentTap() {
        val ctx = requireContext()
        if (!PermissionGate.hasForeground(ctx, Feature.GEOFENCE)) {
            // foreground location only: background location is asked for when the master switch is turned on
            permissions.request(Feature.GEOFENCE, false)
            return
        }
        if (!PlaceFixStatus.locationOn(ctx)) {
            status = PlaceFixStatus.LOCATION_OFF
            render()
            return
        }
        if (!resumed) return
        status = if (fix?.start() == true) PlaceFixStatus.LOCATING else PlaceFixStatus.NO_FIX
        render()
    }

    private fun onFix(la: Double, ln: Double) {
        if (!resumed || view == null) return
        status = PlaceFixStatus.IDLE
        setPlace(la, ln)
    }

    private fun onNoFix() {
        if (!resumed || view == null) return
        status = if (PlaceFixStatus.locationOn(requireContext())) PlaceFixStatus.NO_FIX else PlaceFixStatus.LOCATION_OFF
        render()
    }

    private fun onPermission(feature: Feature, granted: Boolean) {
        if (feature != Feature.GEOFENCE) return
        if (granted) onCurrentTap() else message(getString(PermissionGate.spec(feature).ifDenied))
    }

    private fun onPickTap() {
        val intent = Intent(requireContext(), LocationPickerActivity::class.java)
        val la = lat
        val ln = lng
        if (la != null && ln != null) {
            intent.putExtra(EXTRA_LATITUDE, la)
            intent.putExtra(EXTRA_LONGITUDE, ln)
        }
        picker.launch(intent)
    }

    private fun onPicked(data: Intent?) {
        // the address is not used here: the name of a stored place is not changed by moving it
        val p = TriggerAddPlace.fromLeku(
            data?.hasExtra(EXTRA_LATITUDE) == true, data?.getDoubleExtra(EXTRA_LATITUDE, 0.0) ?: 0.0,
            data?.hasExtra(EXTRA_LONGITUDE) == true, data?.getDoubleExtra(EXTRA_LONGITUDE, 0.0) ?: 0.0, null,
        ) ?: return
        setPlace(p.latitude, p.longitude)
    }

    private fun openLocationSettings() {
        try {
            startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
        } catch (e: Exception) {
            PermissionManager.openAppSettings(requireContext())
        }
    }

    private fun message(text: String) {
        val v = view ?: return
        Snackbar.make(v, text, Snackbar.LENGTH_LONG).show()
    }

    companion object {
        private const val ARG_ID = "id"
        private const val ARG_OCC = "occurrence"
        private const val S_HAS_PLACE = "has_place"
        private const val S_LAT = "lat"
        private const val S_LNG = "lng"
        private const val S_RADIUS = "radius"
        private const val TAG_EXACT = "place_sheet:exact"
        const val TAG = "trigger_place_sheet"

        /** The fragment result a change sets, so the screen that opened the sheet shows the new place. */
        const val RESULT_KEY = "trigger_place_sheet_changed"
        const val EXTRA_LATITUDE = "latitude"
        const val EXTRA_LONGITUDE = "longitude"

        fun show(fm: FragmentManager, key: TriggerKey) {
            if (fm.isStateSaved || fm.findFragmentByTag(TAG) != null) return
            TriggerPlaceSheet().apply { arguments = bundleOf(ARG_ID to key.id, ARG_OCC to key.occurrence) }.show(fm, TAG)
        }
    }
}
