package nl.hnogames.domoticz.ui.triggers

import nl.hnogames.domoticz.speech.VoiceSplit
import nl.hnogames.domoticz.speech.VoiceCatalogLoader
import nl.hnogames.domoticz.speech.VoiceRoomPlan
import nl.hnogames.domoticz.speech.VoiceRoomScope
import nl.hnogames.domoticz.speech.VoiceRooms
import android.content.Context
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
import nl.hnogames.domoticz.triggers.routine.TodaysStarts
import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.utils.SharedPrefUtil
import nl.hnogames.domoticz.utils.UsefulBits

/**
 * "What you can say": the enabled voice phrases, the on/off grammar and a tip (see [VoiceHelp]). It takes no arguments: the content is
 * rebuilt from the repository every time the view is created, so a rotation shows the current state.
 */
class TriggerVoiceHelpSheet : BottomSheetDialogFragment() {
    override fun getTheme(): Int = R.style.AppTheme_BottomSheetDialog

    private var roomsWait: VoiceCatalogLoader.Wait? = null

    override fun onDestroyView() {
        roomsWait?.cancel()
        roomsWait = null
        super.onDestroyView()
    }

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
        val rows = TriggerRepository.create(ctx)
            .rows(TriggerKind.SPEECH, TodaysStarts.index(ctx, SharedPrefUtil(ctx)).shownPhrases().orEmpty())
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
                is VoiceHelpLine.SaveAs -> tv.text = getString(R.string.trigger_voice_help_save_as, line.on)
                is VoiceHelpLine.Several -> tv.text = getString(
                    R.string.trigger_voice_help_several, VoiceSplit.MAX_PARTS,
                    "${line.first} ${getString(R.string.speech_tpl_and).substringBefore('|')} ${line.second}",
                )
                is VoiceHelpLine.Rooms -> {} // added once the rooms are known
                is VoiceHelpLine.Questions -> {} // added once the devices are known
                VoiceHelpLine.Safety -> {
                    tv.setText(R.string.trigger_voice_help_safety)
                    tv.setTextColor(subtle)
                }
                VoiceHelpLine.Tip -> {
                    tv.setText(R.string.trigger_voice_help_tip)
                    tv.setTextColor(subtle)
                }
            }
            // the room line comes before the safety note, and only once the catalog is there
            if (line == VoiceHelpLine.Safety) addRooms(box, localized)
            box.addView(tv)
        }
    }

    private fun addRooms(box: LinearLayout, localized: Context) {
        val rooms = LinearLayout(box.context).apply { orientation = LinearLayout.VERTICAL }
        box.addView(rooms)
        roomsWait = VoiceCatalogLoader.get(box.context) { catalog ->
            if (catalog == null) return@get
            val names = catalog.rooms
                .filter { VoiceRooms.plan(catalog, it, VoiceRoomScope.LIGHTS, true) is VoiceRoomPlan.Ready }
                .map { it.name }
            fun add(text: String) {
                val tv = LayoutInflater.from(box.context).inflate(R.layout.item_voice_help_line, rooms, false) as TextView
                tv.text = text
                rooms.addView(tv)
            }
            VoiceHelp.roomLine(
                names, localized.getString(R.string.speech_tpl_room_lights), localized.getString(R.string.speech_tpl_room_all),
                localized.getString(R.string.speech_tpl_on), localized.getString(R.string.speech_tpl_off),
            )?.let { add(getString(R.string.trigger_voice_help_rooms, it.lights, it.all)) }
            VoiceHelp.questionLine(
                catalog, localized.getString(R.string.speech_ask_state), localized.getString(R.string.speech_ask_temperature),
                localized.getString(R.string.speech_ask_setpoint), localized.getString(R.string.speech_ask_power),
            )?.let { line -> add(getString(R.string.trigger_voice_help_questions, line.examples.joinToString { "\u201C$it?\u201D" })) }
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
