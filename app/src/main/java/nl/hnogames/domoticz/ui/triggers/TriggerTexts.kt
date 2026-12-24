package nl.hnogames.domoticz.ui.triggers

import android.content.Context
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.triggers.TriggerKind
import nl.hnogames.domoticz.triggers.TriggerOutcome

/** Icon and name of each kind. */
object TriggerKindUi {
    /** The name of an entry as shown: a Wi-Fi or Bluetooth name may come from another device and a voice phrase can be pasted or heard (see [TriggerDisplayText]), the others are the user's own. */
    fun shownName(kind: TriggerKind, name: String): String =
        if (kind == TriggerKind.BLUETOOTH || kind == TriggerKind.WIFI || kind == TriggerKind.SPEECH) TriggerDisplayText.of(name) else name

    @DrawableRes
    fun icon(kind: TriggerKind): Int = when (kind) {
        TriggerKind.NFC -> R.drawable.nfc_24px
        TriggerKind.QR -> R.drawable.qr_code_scanner_24px
        TriggerKind.WIFI -> R.drawable.network_wifi_24px
        TriggerKind.BLUETOOTH -> R.drawable.bluetooth_24px
        TriggerKind.BEACON -> R.drawable.wifi_tethering_24px
        TriggerKind.GEOFENCE -> R.drawable.my_location_24px
        TriggerKind.SPEECH -> R.drawable.mic_24px
    }

    @StringRes
    fun name(kind: TriggerKind): Int = when (kind) {
        TriggerKind.NFC -> R.string.trigger_kind_tags
        TriggerKind.QR -> R.string.trigger_kind_qr
        TriggerKind.WIFI -> R.string.trigger_kind_wifi
        TriggerKind.BLUETOOTH -> R.string.trigger_kind_bluetooth
        TriggerKind.BEACON -> R.string.trigger_kind_beacons
        TriggerKind.GEOFENCE -> R.string.trigger_kind_places
        TriggerKind.SPEECH -> R.string.trigger_kind_voice
    }

    /** Short help of the kind settings sheet. */
    @StringRes
    fun help(kind: TriggerKind): Int = when (kind) {
        TriggerKind.NFC -> R.string.trigger_kind_help_nfc
        TriggerKind.QR -> R.string.trigger_kind_help_qr
        TriggerKind.WIFI -> R.string.trigger_kind_help_wifi
        TriggerKind.BLUETOOTH -> R.string.trigger_kind_help_bluetooth
        TriggerKind.BEACON -> R.string.trigger_kind_help_beacon
        TriggerKind.GEOFENCE -> R.string.trigger_kind_help_places
        TriggerKind.SPEECH -> R.string.trigger_kind_help_voice
    }

    /** The empty text of a filtered hub. */
    @StringRes
    fun emptyText(kind: TriggerKind): Int = when (kind) {
        TriggerKind.NFC -> R.string.trigger_empty_nfc
        TriggerKind.QR -> R.string.trigger_empty_qr
        TriggerKind.WIFI -> R.string.trigger_empty_wifi
        TriggerKind.BLUETOOTH -> R.string.trigger_empty_bluetooth
        TriggerKind.BEACON -> R.string.trigger_empty_beacon
        TriggerKind.SPEECH -> R.string.trigger_empty_voice
        else -> R.string.trigger_empty_text
    }
}

/** Turns the pure facts of the trigger screens into localized text. */
object TriggerTexts {
    fun kindName(c: Context, kind: TriggerKind): String = c.getString(TriggerKindUi.name(kind))

    fun outcome(c: Context, o: TriggerOutcome): String = c.getString(
        when (o) {
            TriggerOutcome.SENT -> R.string.trigger_outcome_sent
            TriggerOutcome.WRONG_CODE -> R.string.trigger_outcome_wrong_code
            TriggerOutcome.REJECTED -> R.string.trigger_outcome_rejected
            TriggerOutcome.FAILED -> R.string.trigger_outcome_failed
            TriggerOutcome.SERVER_MISSING -> R.string.trigger_server_missing
            TriggerOutcome.NOTHING_TO_SEND -> R.string.trigger_outcome_nothing
            TriggerOutcome.REFUSED -> R.string.trigger_outcome_refused
        }
    )

    fun age(c: Context, s: TriggerRowUi.Status): String = when (s.age) {
        TriggerRowUi.Age.JUST_NOW -> c.getString(R.string.trigger_age_just_now)
        TriggerRowUi.Age.MINUTES -> c.resources.getQuantityString(R.plurals.trigger_age_minutes, s.amount, s.amount)
        TriggerRowUi.Age.HOURS -> c.resources.getQuantityString(R.plurals.trigger_age_hours, s.amount, s.amount)
        TriggerRowUi.Age.DAYS -> c.resources.getQuantityString(R.plurals.trigger_age_days, s.amount, s.amount)
    }

    /** "Sent · 5 min ago". */
    fun lastRun(c: Context, s: TriggerRowUi.Status): String = c.getString(R.string.trigger_last_run, outcome(c, s.outcome), age(c, s))

    fun deviceLine(c: Context, d: DeviceLine): String = when (d) {
        DeviceLine.ChooseDevice -> c.getString(R.string.trigger_choose_device)
        is DeviceLine.Device -> {
            val name = d.name.ifBlank { c.getString(R.string.trigger_device_unnamed, d.idx) }
            if (d.level == null) name else c.getString(R.string.trigger_device_level, name, d.level)
        }
    }

    fun refusal(c: Context, r: TriggerRefusal): String = c.getString(
        when (r) {
            TriggerRefusal.BLANK_NAME -> R.string.trigger_refused_blank_name
            TriggerRefusal.SERVER_MISSING -> R.string.trigger_refused_server_missing
            TriggerRefusal.NO_SERVER -> R.string.trigger_refused_no_server
            TriggerRefusal.DUPLICATE_NAME -> R.string.trigger_refused_duplicate_name
            TriggerRefusal.LISTS_CLOSED -> R.string.trigger_refused_lists_closed
            TriggerRefusal.NO_DEVICE, TriggerRefusal.BAD_RADIUS -> R.string.trigger_refused_other
        }
    )

    /** The sentence of "What happens" for a device named [device]. */
    fun summary(c: Context, s: TriggerActionSummary, device: String): String = when (s) {
        is TriggerActionSummary.Toggle -> c.getString(R.string.trigger_summary_toggle, device)
        is TriggerActionSummary.SetLevel -> c.getString(R.string.trigger_summary_set_level, device, s.level)
        is TriggerActionSummary.Push -> c.getString(if (s.on) R.string.trigger_summary_push_on else R.string.trigger_summary_push_off, device)
        TriggerActionSummary.Activate -> c.getString(R.string.trigger_summary_activate, device)
        is TriggerActionSummary.Directional ->
            c.getString(R.string.trigger_summary_directional, step(c, s.arrive, device), step(c, s.leave, device))
    }

    private fun step(c: Context, s: TriggerActionSummary.Step, device: String): String = when (s.op) {
        TriggerActionSummary.Op.ON -> c.getString(R.string.trigger_step_on, device)
        TriggerActionSummary.Op.OFF -> c.getString(R.string.trigger_step_off, device)
        TriggerActionSummary.Op.SET_LEVEL -> c.getString(R.string.trigger_step_set_level, device, s.level.orEmpty())
        TriggerActionSummary.Op.CLEAR_LEVEL -> c.getString(R.string.trigger_step_clear_level, device)
        TriggerActionSummary.Op.GROUP_OFF -> c.getString(R.string.trigger_step_group_off, device)
        TriggerActionSummary.Op.NOTHING -> c.getString(R.string.trigger_step_nothing)
    }
}
