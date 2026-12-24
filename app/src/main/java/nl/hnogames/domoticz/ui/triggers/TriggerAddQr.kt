package nl.hnogames.domoticz.ui.triggers

import nl.hnogames.domoticz.containers.QRCodeInfo
import nl.hnogames.domoticz.triggers.TriggerKind

/** One tile of the source step. A tile of a kind that is not wired yet is shown but cannot be chosen. */
data class AddSourceTile(val kind: TriggerKind, val enabled: Boolean)

/** The pure parts of adding a QR trigger: tiles, the "already added" check, the suggested name and the entry to store. */
object TriggerAddQr {
    /** All kinds in display order; only [wired] ones can be chosen. */
    fun tiles(wired: Set<TriggerKind> = TriggerHubKinds.WIRED): List<AddSourceTile> =
        TriggerHubKinds.ORDER.map { AddSourceTile(it, it in wired) }

    /** The stored row that already has the scanned [id], if any. */
    fun existing(rows: List<TriggerRow>, id: String?): TriggerRow? =
        if (id.isNullOrEmpty()) null else rows.firstOrNull { it.draft.key.id == id }

    /** The longest scanned id taken from outside: 8192 hex characters (4096 bytes of text). */
    const val MAX_ID_LENGTH = 8192

    /** True when [hex] can be the id of a scanned code: not empty, an even number of hex digits, at most [MAX_ID_LENGTH] characters. */
    fun isValidId(hex: String?): Boolean =
        !hex.isNullOrEmpty() && hex.length <= MAX_ID_LENGTH && hex.length % 2 == 0 &&
            hex.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }

    /** The index in [ids] of the entry that has [code]; -1 when none, or when [code] is null or empty. Entries without an id (old or imported saves) are skipped. */
    fun find(ids: List<String?>, code: String?): Int {
        if (code.isNullOrEmpty()) return -1
        return ids.indexOfLast { it == code }
    }

    /** The name offered on the last step: the scanned text and the device. Empty when neither is known. */
    fun suggestion(s: AddTriggerState): String =
        TriggerNameSuggestion.suggest(TriggerKind.QR, TriggerQr.text(s.captured), null, s.deviceName)

    /**
     * The entry for [s]. It is enabled only when [turnOn] is set and a device is linked: a trigger without a device is
     * never saved enabled. [password] is the device password from the link chain (null or blank: none).
     */
    fun entry(s: AddTriggerState, serverId: String?, serverName: String?, password: String?, turnOn: Boolean): QRCodeInfo =
        QRCodeInfo().apply {
            id = s.captured
            name = s.name.trim()
            switchIdx = if (s.hasDevice) s.deviceIdx else 0
            switchName = if (s.hasDevice) s.deviceName else null
            value = if (s.hasDevice) s.value else null
            isSceneOrGroup = s.hasDevice && s.isSceneOrGroup
            switchPassword = if (s.hasDevice) password.orEmpty() else ""
            isEnabled = turnOn && s.enabledOnSave
            this.serverId = serverId
            this.serverName = serverName
        }
}
