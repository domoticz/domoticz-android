package nl.hnogames.domoticz.ui.triggers.routine

import android.content.Context
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.triggers.routine.RoutineAction
import nl.hnogames.domoticz.ui.triggers.RoutineTexts

/** The words of the confirmation for a lock or protected device. */
object RoutineGuardTexts {
    fun title(summary: GuardSummary): Int =
        if (summary.allUnread) R.string.routine_guard_title_unread else R.string.routine_guard_title

    fun message(c: Context, summary: GuardSummary): String {
        val devices = summary.actions.joinToString(", ") { it.name }
        val parts = ArrayList<String>()
        parts.add(summary.actions.joinToString("\n") { c.getString(R.string.routine_guard_command, it.name, command(c, it)) })
        if (summary.unread.isNotEmpty()) {
            parts.add(c.getString(R.string.routine_guard_unread, summary.unread.joinToString(", ")))
        }
        summary.starters.groupBy { it.kind to it.name }.forEach { (key, starters) ->
            val (kind, name) = key
            parts.add(
                RoutineTexts.claim(c, kind, name) + " (" +
                    starters.joinToString(", ") { RoutineEditorStrings.event(c, kind, it.event) } + ")\n" +
                    c.getString(warning(kind), devices)
            )
        }
        if (summary.starters.isEmpty()) parts.add(c.getString(R.string.routine_guard_no_starter))
        if (summary.voiceOnly) parts.add(c.getString(R.string.routine_guard_voice_only))
        parts.add(c.getString(R.string.routine_guard_again))
        return parts.joinToString("\n\n")
    }

    private fun command(c: Context, a: RoutineAction): String {
        val value = a.levelName ?: a.value?.let { RoutineCheckInput.plain(it) }
        return listOfNotNull(RoutineEditorStrings.command(c, a.command), value).joinToString(" ")
    }

    private fun warning(kind: TriggerKind) = when (kind) {
        TriggerKind.NFC -> R.string.routine_guard_nfc
        TriggerKind.QR -> R.string.routine_guard_qr
        TriggerKind.WIFI -> R.string.routine_guard_wifi
        TriggerKind.BLUETOOTH -> R.string.routine_guard_bluetooth
        TriggerKind.BEACON -> R.string.routine_guard_beacon
        TriggerKind.GEOFENCE -> R.string.routine_guard_place
        TriggerKind.SPEECH -> R.string.routine_guard_voice
    }
}
