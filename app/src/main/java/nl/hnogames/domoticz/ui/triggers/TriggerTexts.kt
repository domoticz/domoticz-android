package nl.hnogames.domoticz.ui.triggers

import android.content.Context
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.triggers.TriggerKind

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

    fun age(c: Context, age: TriggerRowUi.Age, amount: Int): String = when (age) {
        TriggerRowUi.Age.JUST_NOW -> c.getString(R.string.trigger_age_just_now)
        TriggerRowUi.Age.MINUTES -> c.resources.getQuantityString(R.plurals.trigger_age_minutes, amount, amount)
        TriggerRowUi.Age.HOURS -> c.resources.getQuantityString(R.plurals.trigger_age_hours, amount, amount)
        TriggerRowUi.Age.DAYS -> c.resources.getQuantityString(R.plurals.trigger_age_days, amount, amount)
    }
}
