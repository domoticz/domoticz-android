package nl.hnogames.domoticz.ui.triggers

import android.content.res.Configuration
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.fragment.app.FragmentManager
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.android.material.color.MaterialColors
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.speech.SpeechMatcher
import nl.hnogames.domoticz.speech.VoiceTemplates
import nl.hnogames.domoticz.triggers.routine.RoutineStore
import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.utils.SharedPrefUtil
import nl.hnogames.domoticz.utils.UsefulBits

/**
 * "What you can say": the enabled voice phrases, the on/off grammar and a tip (see [VoiceHelp]). It takes no arguments: the content is
 * rebuilt from the repository every time the view is created, so a rotation shows the current state.
 */
class TriggerVoiceHelpSheet : BottomSheetDialogFragment() {
    override fun getTheme(): Int = R.style.AppTheme_BottomSheetDialog

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View =
        inflater.inflate(R.layout.sheet_voice_help, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val ctx = requireContext()
        // the words are the ones the matcher listens for: display language, not the device language
        val conf = Configuration(ctx.resources.configuration)
        val locale = UsefulBits.getDisplayLocale(ctx)
        conf.setLocale(locale)
        val localized = ctx.createConfigurationContext(conf)
        val on = localized.getString(R.string.button_state_on)
        val off = localized.getString(R.string.button_state_off)
        val matcher = SpeechMatcher(on, off, locale)
        val rows = TriggerRepository.create(ctx).rows(TriggerKind.SPEECH)
        val box = view.findViewById<LinearLayout>(R.id.voice_help_lines)
        box.removeAllViews()
        val subtle = MaterialColors.getColor(box, com.google.android.material.R.attr.colorOnSurfaceVariant)
        val builtin = if (SharedPrefUtil(ctx).isSpeechTemplatesEnabled)
            VoiceTemplates.examples(
                localized.getString(R.string.speech_tpl_on), localized.getString(R.string.speech_tpl_off),
                "\u2039" + localized.getString(R.string.speech_tpl_name) + "\u203A",
            )
        else null
        val valueExample = if (builtin != null)
            VoiceTemplates.valueExample(
                localized.getString(R.string.speech_tpl_set), "\u2039" + localized.getString(R.string.speech_tpl_name) + "\u203A",
                "\u2039" + localized.getString(R.string.speech_tpl_value) + "\u203A",
            )
        else null
        val store = RoutineStore.of(ctx)
        val input = RoutineHubInput(store.list(), store::isClaimed, { null }, { false })
        for (line in VoiceHelp.lines(
            rows, on, off, matcher::normalize, builtin = builtin, valueExample = valueExample,
            usedBy = { RoutineHubSection.usedBy(input, TriggerKind.SPEECH, it.draft.runId) },
        )) {
            val tv = LayoutInflater.from(ctx).inflate(R.layout.item_voice_help_line, box, false) as TextView
            when (line) {
                VoiceHelpLine.Empty -> tv.setText(R.string.trigger_voice_help_empty)
                is VoiceHelpLine.Phrase -> {
                    val device = line.device ?: getString(R.string.trigger_device_unnamed, line.deviceIdx)
                    tv.text = getString(R.string.trigger_voice_help_phrase, line.phrase, device)
                }
                is VoiceHelpLine.Claimed ->
                    tv.text = getString(R.string.trigger_voice_help_phrase, line.phrase, RoutineTexts.usedBy(ctx, line.used))
                VoiceHelpLine.RoutineNote -> {
                    tv.setText(R.string.trigger_voice_help_routine)
                    tv.setTextColor(subtle)
                }
                is VoiceHelpLine.More -> {
                    tv.text = getString(R.string.trigger_voice_help_more, line.count)
                    tv.setTextColor(subtle)
                }
                is VoiceHelpLine.Grammar -> tv.text = getString(R.string.trigger_voice_help_grammar, line.on, line.off)
                is VoiceHelpLine.Builtin -> tv.text = getString(R.string.trigger_voice_help_builtin, line.on, line.off)
                is VoiceHelpLine.BuiltinValue -> tv.text = getString(R.string.trigger_voice_help_builtin_value, line.example)
                VoiceHelpLine.Safety -> {
                    tv.setText(R.string.trigger_voice_help_safety)
                    tv.setTextColor(subtle)
                }
                VoiceHelpLine.Tip -> {
                    tv.setText(R.string.trigger_voice_help_tip)
                    tv.setTextColor(subtle)
                }
            }
            box.addView(tv)
        }
    }

    companion object {
        const val TAG = "trigger_voice_help_sheet"

        fun show(fm: FragmentManager) {
            if (fm.isStateSaved || fm.findFragmentByTag(TAG) != null) return
            TriggerVoiceHelpSheet().show(fm, TAG)
        }
    }
}
