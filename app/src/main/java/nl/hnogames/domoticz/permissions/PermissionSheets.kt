package nl.hnogames.domoticz.permissions

import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.core.os.bundleOf
import androidx.fragment.app.setFragmentResult
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import nl.hnogames.domoticz.R

/** Common Material 3 modal bottom sheet for permission explanations. Reports its result via the FragmentResult API. */
abstract class BasePermissionSheet : BottomSheetDialogFragment() {
    private var answered = false

    protected val feature: Feature
        get() = Feature.valueOf(requireArguments().getString(ARG_FEATURE)!!)
    protected val mode: String
        get() = requireArguments().getString(ARG_MODE, "")

    override fun getTheme(): Int = R.style.AppTheme_BottomSheetDialog

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View =
        inflater.inflate(R.layout.sheet_permission, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val spec = PermissionGate.spec(feature)
        val content = content(spec)
        view.findViewById<ImageView>(R.id.permission_icon).setImageResource(spec.icon)
        view.findViewById<TextView>(R.id.permission_title).setText(content.title)
        view.findViewById<TextView>(R.id.permission_why).setText(content.why)
        view.findViewById<TextView>(R.id.permission_denied).setText(content.denied)
        view.findViewById<TextView>(R.id.permission_note).apply {
            if (content.note != null) {
                text = content.note
                visibility = View.VISIBLE
            }
        }
        view.findViewById<TextView>(R.id.permission_positive).apply {
            setText(content.positive)
            setOnClickListener { answer(true) }
        }
        view.findViewById<TextView>(R.id.permission_negative).apply {
            setText(content.negative)
            setOnClickListener { answer(false) }
        }
    }

    override fun onCancel(dialog: android.content.DialogInterface) {
        super.onCancel(dialog)
        answer(false)
    }

    private fun answer(confirmed: Boolean) {
        if (answered) return
        answered = true
        val args = requireArguments()
        setFragmentResult(
            RESULT_KEY,
            bundleOf(
                ARG_FEATURE to args.getString(ARG_FEATURE),
                ARG_MODE to args.getString(ARG_MODE),
                RESULT_CONFIRMED to confirmed
            )
        )
        dismissAllowingStateLoss()
    }

    protected abstract fun content(spec: PermissionSpec): Content

    protected class Content(
        val title: Int,
        val why: Int,
        val denied: Int,
        val positive: Int,
        val negative: Int,
        val note: CharSequence? = null
    )

    companion object {
        const val RESULT_KEY = "permission_sheet_result"
        const val RESULT_CONFIRMED = "confirmed"
        const val ARG_FEATURE = "feature"
        const val ARG_MODE = "mode"
        const val TAG = "permission_sheet"
    }
}

/**
 * Explains why a permission is needed before the system dialog. Variants: normal request, approximate
 * location only (precise needed) and permanently denied (button opens the app settings).
 */
class PermissionRationaleSheet : BasePermissionSheet() {
    override fun content(spec: PermissionSpec): Content = when (mode) {
        MODE_SETTINGS -> Content(
            spec.title, spec.why, spec.ifDenied, R.string.perm_open_settings, R.string.perm_not_now,
            getString(R.string.perm_settings_note)
        )
        MODE_PRECISE -> Content(
            R.string.perm_precise_title, spec.why, spec.ifDenied, R.string.perm_continue, R.string.perm_not_now,
            getString(R.string.perm_precise_note)
        )
        else -> Content(spec.title, spec.why, spec.ifDenied, R.string.perm_continue, R.string.perm_not_now)
    }

    companion object {
        const val MODE_REQUEST = "request"
        const val MODE_SETTINGS = "settings"
        const val MODE_PRECISE = "precise"

        fun newInstance(feature: Feature, mode: String) = PermissionRationaleSheet().apply {
            arguments = bundleOf(ARG_FEATURE to feature.name, ARG_MODE to mode)
        }
    }
}

/**
 * Prominent disclosure shown before background location is requested (Google Play policy): names the feature,
 * states that location is used while the app is closed or not in use, and what happens if the user says no.
 */
class BackgroundLocationDisclosureSheet : BasePermissionSheet() {
    override fun content(spec: PermissionSpec): Content {
        val note: CharSequence? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R)
            getString(
                R.string.perm_bg_settings_note,
                requireContext().packageManager.backgroundPermissionOptionLabel
            )
        else null
        return Content(
            R.string.perm_bg_title, spec.disclosure,
            if (spec.backgroundRequired) R.string.perm_bg_denied_required else R.string.perm_bg_denied_optional,
            R.string.perm_continue, R.string.perm_no_thanks, note
        )
    }

    companion object {
        fun newInstance(feature: Feature) = BackgroundLocationDisclosureSheet().apply {
            arguments = bundleOf(ARG_FEATURE to feature.name, ARG_MODE to "background")
        }
    }
}
