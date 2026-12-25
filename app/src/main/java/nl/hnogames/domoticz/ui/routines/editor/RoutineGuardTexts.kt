package nl.hnogames.domoticz.ui.routines.editor

import android.content.Context
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.ui.routines.StarterDisplayText
import nl.hnogames.domoticz.routines.StarterKind
import nl.hnogames.domoticz.routines.engine.RoutineAction
import nl.hnogames.domoticz.routines.engine.RoutineCheck
import nl.hnogames.domoticz.routines.engine.RoutineCommand
import nl.hnogames.domoticz.ui.routines.RoutineTexts
import java.util.Locale

/** The words of the confirmation for a lock or protected device. */
object RoutineGuardTexts {
    fun title(summary: GuardSummary): Int = when {
        summary.unchecked -> R.string.routine_guard_title_unchecked
        summary.allUnread -> R.string.routine_guard_title_unread
        else -> R.string.routine_guard_title
    }

    fun message(c: Context, summary: GuardSummary): String {
        val devices = summary.actions.joinToString(", ") { it.name }
        val parts = ArrayList<String>()
        val locale = c.resources.configuration.locales[0]
        val texts = RoutineEditorStrings.texts(c, locale)
        parts.add(summary.actions.joinToString("\n") { action(c, it, texts) })
        if (summary.unread.isNotEmpty()) {
            parts.add(c.getString(R.string.routine_guard_unread, summary.unread.joinToString(", ")))
        }
        parts.add(server(c, summary.activeServer, summary.serverName))
        parts.add(conditions(c, summary.checks))
        summary.starters.groupBy { it.kind to it.name }.forEach { (key, starters) ->
            val (kind, name) = key
            parts.add(
                RoutineTexts.starterLine(c, kind, name) + " (" +
                    starters.joinToString(", ") { RoutineEditorStrings.event(c, kind, it.event) } + ")\n" +
                    c.getString(warning(kind), devices)
            )
        }
        if (summary.starters.isEmpty()) parts.add(c.getString(R.string.routine_guard_no_starter))
        if (summary.voiceOnly) parts.add(c.getString(R.string.routine_guard_voice_only))
        parts.add(c.getString(R.string.routine_guard_again))
        return parts.joinToString("\n\n")
    }

    /** The commands of [actions], one line each, with their values. */
    fun actions(c: Context, actions: List<RoutineAction>): List<String> {
        val texts = RoutineEditorStrings.texts(c, c.resources.configuration.locales[0])
        return actions.map { action(c, it, texts) }
    }

    fun server(c: Context, activeServer: Boolean, serverName: String?): String =
        if (activeServer) c.getString(R.string.routine_guard_server_active)
        else c.getString(R.string.routine_guard_server, StarterDisplayText.of(serverName))

    /** All of [checks] with their values, or that there is none. */
    fun conditions(c: Context, checks: List<RoutineCheck>): String {
        if (checks.isEmpty()) return c.getString(R.string.routine_guard_no_conditions)
        val locale = c.resources.configuration.locales[0]
        val texts = RoutineEditorStrings.texts(c, locale)
        return c.getString(R.string.routine_guard_conditions) + "\n" +
            checks.joinToString("\n") { check(c, it, texts, locale) }
    }

    // the line of the editor names the colour
    private fun action(c: Context, a: RoutineAction, texts: RoutineEditorTexts): String =
        if (a.command == RoutineCommand.COLOR) texts.action(a.copy(name = StarterDisplayText.of(a.name)))
        else c.getString(R.string.routine_guard_command, StarterDisplayText.of(a.name), command(c, a))

    private fun check(c: Context, check: RoutineCheck, texts: RoutineEditorTexts, locale: Locale): String {
        val title = RoutineEditorStrings.check(c, check, texts, locale)
        val detail = when (check) {
            is RoutineCheck.Night ->
                c.getString(R.string.routine_night_detail, check.sunsetOffsetMin, check.sunriseOffsetMin)
            is RoutineCheck.SensorRange ->
                RoutineEditorStrings.field(c, check.field) + " " + RoutineEditorStrings.range(c, check, texts, null)
            else -> return title
        }
        return "$title ($detail)"
    }

    private fun command(c: Context, a: RoutineAction): String {
        val value = a.levelName?.let { StarterDisplayText.of(it) } ?: a.value?.let { RoutineCheckInput.plain(it) }
        return listOfNotNull(RoutineEditorStrings.command(c, a.command), value).joinToString(" ")
    }

    private fun warning(kind: StarterKind) = when (kind) {
        StarterKind.NFC -> R.string.routine_guard_nfc
        StarterKind.QR -> R.string.routine_guard_qr
        StarterKind.WIFI -> R.string.routine_guard_wifi
        StarterKind.BLUETOOTH -> R.string.routine_guard_bluetooth
        StarterKind.BEACON -> R.string.routine_guard_beacon
        StarterKind.GEOFENCE -> R.string.routine_guard_place
        StarterKind.SPEECH -> R.string.routine_guard_voice
    }
}
