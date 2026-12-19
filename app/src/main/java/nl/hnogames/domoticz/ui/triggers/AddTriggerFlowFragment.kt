package nl.hnogames.domoticz.ui.triggers

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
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
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.FragmentManager
import androidx.fragment.app.viewModels
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.color.MaterialColors
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.progressindicator.LinearProgressIndicator
import com.google.android.material.snackbar.Snackbar
import com.google.android.material.textfield.TextInputEditText
import nl.hnogames.domoticz.QRCodeCaptureActivity
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.permissions.Feature
import nl.hnogames.domoticz.permissions.PermissionGate
import nl.hnogames.domoticz.permissions.PermissionManager
import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.ui.dialog.TextInputDialogFragment

/** What the add flow tells the hub that shows it. */
interface TriggerAddHost {
    /** The entry is stored. [turnMasterOn]: the user wants it on while the master switch of [kind] is off; the host runs the switch flow. */
    fun onTriggerAdded(kind: TriggerKind, name: String, turnMasterOn: Boolean)

    /** The scanned code is already a trigger: the host opens it. */
    fun onOpenExisting(kind: TriggerKind, key: TriggerKey)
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

/**
 * Full-screen add flow: Source, Capture, Action, Name. Only QR is wired. Back goes one step back and leaves the flow at the
 * first step; nothing is stored until the last step finishes, and then only through [TriggerRepository].
 */
class AddTriggerFlowFragment : DialogFragment() {
    private val model: AddTriggerViewModel by viewModels()
    private lateinit var repo: TriggerRepository
    private lateinit var chain: TriggerLinkChainController
    private lateinit var permissions: PermissionManager
    private var binding = false

    private val scanner = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) onScanned(result.data?.getStringExtra(QRCodeCaptureActivity_EXTRA))
    }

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
        TextInputDialogFragment.listen(childFragmentManager, this, KEY_PASSWORD) { text ->
            model.password = text
            finish()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        chain.save(outState)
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
            setProgressCompat(s.step.ordinal + 1, true)
            contentDescription = getString(R.string.trigger_add_progress, s.step.ordinal + 1, AddStep.values().size)
        }
        view.findViewById<View>(R.id.add_finish).visibility = if (s.step == AddStep.NAME_REVIEW) View.VISIBLE else View.GONE
        val device = view.findViewById<MaterialButton>(R.id.action_choose)
        device.text = if (s.hasDevice) s.deviceName.ifBlank { getString(R.string.trigger_device_unnamed, s.deviceIdx) } else getString(R.string.trigger_choose_device)
        if (s.step == AddStep.NAME_REVIEW) renderName(view)
        updateFinish()
    }

    private fun renderName(view: View) {
        var s = model.state
        val suggestion = TriggerAddQr.suggestion(s)
        s = AddTriggerFlow.suggestName(s, suggestion)
        model.state = s
        binding = true
        val input = view.findViewById<TextInputEditText>(R.id.name_input)
        if (input.text?.toString() != s.name) input.setText(s.name)
        view.findViewById<TextView>(R.id.name_summary).text =
            if (!s.hasDevice) getString(R.string.trigger_summary_none)
            else TriggerTexts.summary(
                requireContext(), TriggerActionSummary.of(TriggerKind.QR, null, s.isSceneOrGroup, false, s.value),
                s.deviceName.ifBlank { getString(R.string.trigger_device_unnamed, s.deviceIdx) },
            )
        view.findViewById<MaterialSwitch>(R.id.name_turn_on).apply {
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
        val show = s.hasDevice && model.turnOn && !TriggerMasterPrefs.isOn(requireContext(), kind)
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
        if (feature != Feature.QR_SCAN) return
        if (granted) startScan()
        else snackbar(getString(PermissionGate.spec(feature).ifDenied), null, null)
    }

    private fun onScanned(code: String?) {
        if (code.isNullOrEmpty()) return
        val kind = model.state.kind ?: return
        val existing = TriggerAddQr.existing(repo.rows(kind), code)
        if (existing != null) {
            val name = existing.draft.name.ifBlank { TriggerQr.text(code) }
            snackbar(getString(R.string.trigger_add_already, name), getString(R.string.trigger_add_open)) {
                (parentFragment as? TriggerAddHost)?.onOpenExisting(kind, existing.draft.key)
                dismissAllowingStateLoss()
            }
            return
        }
        model.state = AddTriggerFlow.next(AddTriggerFlow.capture(model.state, code))
        render()
    }

    // ---- action and finish ------------------------------------------------------------------------------------

    private fun chooseDevice() {
        val active = repo.activeServer()
        chain.start(null, active?.serverUniqueId, active?.serverName)
    }

    private fun finish() {
        val s = model.state
        val kind = s.kind ?: return
        if (!AddTriggerFlow.canSave(s)) return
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
        if (TriggerAddQr.existing(repo.rows(kind), s.captured) != null) {
            snackbar(getString(R.string.trigger_add_already, s.name), null, null)
            return
        }
        val active = repo.activeServer()
        val turnOn = model.turnOn && s.enabledOnSave
        repo.add(kind, TriggerAddQr.entry(s, active?.serverUniqueId, active?.serverName, model.password, turnOn))
        model.password = null
        val masterOff = !TriggerMasterPrefs.isOn(requireContext(), kind)
        (parentFragment as? TriggerAddHost)?.onTriggerAdded(kind, s.name.trim(), turnOn && masterOff)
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
        private const val KEY_PASSWORD = "add:password_result"
        private const val QRCodeCaptureActivity_EXTRA = "QRCODE"

        fun show(fm: FragmentManager) {
            if (fm.isStateSaved || fm.findFragmentByTag(TAG) != null) return
            AddTriggerFlowFragment().show(fm, TAG)
        }
    }
}
