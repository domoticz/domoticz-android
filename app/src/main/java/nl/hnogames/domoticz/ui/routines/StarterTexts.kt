package nl.hnogames.domoticz.ui.routines

import android.content.Context
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.routines.StarterKind

/** Icon and name of each kind. */
object StarterKindUi {
    /** The name of an entry as shown: a Wi-Fi or Bluetooth name may come from another device and a voice phrase can be pasted or heard (see [StarterDisplayText]), the others are the user's own. */
    fun shownName(kind: StarterKind, name: String): String =
        if (kind == StarterKind.BLUETOOTH || kind == StarterKind.WIFI || kind == StarterKind.SPEECH) StarterDisplayText.of(name) else name

    @DrawableRes
    fun icon(kind: StarterKind): Int = when (kind) {
        StarterKind.NFC -> R.drawable.nfc_24px
        StarterKind.QR -> R.drawable.qr_code_scanner_24px
        StarterKind.WIFI -> R.drawable.network_wifi_24px
        StarterKind.BLUETOOTH -> R.drawable.bluetooth_24px
        StarterKind.BEACON -> R.drawable.wifi_tethering_24px
        StarterKind.GEOFENCE -> R.drawable.my_location_24px
        StarterKind.SPEECH -> R.drawable.mic_24px
    }

    @StringRes
    fun name(kind: StarterKind): Int = when (kind) {
        StarterKind.NFC -> R.string.starter_kind_tags
        StarterKind.QR -> R.string.starter_kind_qr
        StarterKind.WIFI -> R.string.starter_kind_wifi
        StarterKind.BLUETOOTH -> R.string.starter_kind_bluetooth
        StarterKind.BEACON -> R.string.starter_kind_beacons
        StarterKind.GEOFENCE -> R.string.starter_kind_places
        StarterKind.SPEECH -> R.string.starter_kind_voice
    }

    /** Short help of the kind settings sheet. */
    @StringRes
    fun help(kind: StarterKind): Int = when (kind) {
        StarterKind.NFC -> R.string.starter_kind_help_nfc
        StarterKind.QR -> R.string.starter_kind_help_qr
        StarterKind.WIFI -> R.string.starter_kind_help_wifi
        StarterKind.BLUETOOTH -> R.string.starter_kind_help_bluetooth
        StarterKind.BEACON -> R.string.starter_kind_help_beacon
        StarterKind.GEOFENCE -> R.string.starter_kind_help_places
        StarterKind.SPEECH -> R.string.starter_kind_help_voice
    }

    /** The empty text of a filtered hub. */
    @StringRes
    fun emptyText(kind: StarterKind): Int = when (kind) {
        StarterKind.NFC -> R.string.starter_empty_nfc
        StarterKind.QR -> R.string.starter_empty_qr
        StarterKind.WIFI -> R.string.starter_empty_wifi
        StarterKind.BLUETOOTH -> R.string.starter_empty_bluetooth
        StarterKind.BEACON -> R.string.starter_empty_beacon
        StarterKind.SPEECH -> R.string.starter_empty_voice
        else -> R.string.starter_empty_text
    }
}

/** Turns the pure facts of the routine screens into localized text. */
object StarterTexts {
    fun kindName(c: Context, kind: StarterKind): String = c.getString(StarterKindUi.name(kind))

    fun age(c: Context, age: StarterRowUi.Age, amount: Int): String = when (age) {
        StarterRowUi.Age.JUST_NOW -> c.getString(R.string.starter_age_just_now)
        StarterRowUi.Age.MINUTES -> c.resources.getQuantityString(R.plurals.starter_age_minutes, amount, amount)
        StarterRowUi.Age.HOURS -> c.resources.getQuantityString(R.plurals.starter_age_hours, amount, amount)
        StarterRowUi.Age.DAYS -> c.resources.getQuantityString(R.plurals.starter_age_days, amount, amount)
    }
}
