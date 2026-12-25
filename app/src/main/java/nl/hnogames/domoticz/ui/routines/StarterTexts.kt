package nl.hnogames.domoticz.ui.routines

import android.content.Context
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import nl.hnogames.domoticz.R
import nl.hnogames.domoticz.routines.KindFeatureSwitch
import nl.hnogames.domoticz.routines.StarterKind

/** Icon and name of each kind. */
object StarterKindUi {
    /** The name of an entry as shown: it may come from another device, a pasted or heard phrase or an imported file, see [StarterDisplayText]. */
    fun shownName(kind: StarterKind, name: String): String = StarterDisplayText.of(name)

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

    /** What the header of the kind says its switch also controls, null when it is only about routines. */
    @StringRes
    fun note(kind: StarterKind): Int? = when (kind) {
        StarterKind.QR -> R.string.starter_kind_note_qr
        StarterKind.SPEECH -> R.string.starter_kind_note_voice
        else -> null
    }

    /** The label of the kind's switch in its settings sheet. */
    @StringRes
    fun masterLabel(kind: StarterKind): Int = when (kind) {
        StarterKind.QR -> R.string.starter_kind_master_qr
        StarterKind.SPEECH -> R.string.starter_kind_master_voice
        else -> R.string.starter_kind_master
    }

    /** False for a kind this phone has no hardware for. */
    fun isAvailable(context: Context, kind: StarterKind): Boolean =
        kind != StarterKind.NFC || KindFeatureSwitch.isNfcSupported(context)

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
