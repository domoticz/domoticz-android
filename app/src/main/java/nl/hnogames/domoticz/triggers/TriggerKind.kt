package nl.hnogames.domoticz.triggers

import nl.hnogames.domoticz.containers.BeaconInfo
import nl.hnogames.domoticz.containers.BluetoothInfo
import nl.hnogames.domoticz.containers.LocationInfo
import nl.hnogames.domoticz.containers.NFCInfo
import nl.hnogames.domoticz.containers.QRCodeInfo
import nl.hnogames.domoticz.containers.SpeechInfo
import nl.hnogames.domoticz.containers.WifiInfo

/**
 * The seven trigger kinds that store a list of switch bindings in SharedPreferences.
 * [prefKey] is the stored key and must never change; [idField] is the JSON field that identifies an entry.
 */
enum class TriggerKind(val prefKey: String, val idField: String, val dtoClass: Class<*>) {
    NFC("nfc_tags", "id", NFCInfo::class.java),
    QR("qr_codes", "id", QRCodeInfo::class.java),
    WIFI("wifi", "ssid", WifiInfo::class.java),
    BLUETOOTH("bluetooth", "id", BluetoothInfo::class.java),
    BEACON("beacon", "id", BeaconInfo::class.java),
    GEOFENCE("geofence_locations", "id", LocationInfo::class.java),
    SPEECH("speech_commands", "id", SpeechInfo::class.java),
}
