package nl.hnogames.domoticz.ui.triggers

import nl.hnogames.domoticz.containers.NFCInfo
import nl.hnogames.domoticz.triggers.NfcTagIntent
import nl.hnogames.domoticz.triggers.TriggerKind

/** The pure parts of adding an NFC trigger: reading the tag, the capture step rules, the suggested name and the entry to store. */
object TriggerAddNfc {
    /** Whether the phone can read a tag now. */
    enum class Readiness { READY, OFF, NO_HARDWARE }

    /** Two reads of the same tag closer than this are one touch. */
    const val REPEAT_MS = 2000L

    fun readiness(hasAdapter: Boolean, enabled: Boolean): Readiness = when {
        !hasAdapter -> Readiness.NO_HARDWARE
        !enabled -> Readiness.OFF
        else -> Readiness.READY
    }

    /** The id of a tag read in reader mode: the same text [NfcTagIntent] gives at runtime, so a stored entry matches its tag. Null: no id. */
    fun tagId(bytes: ByteArray?): String? = NfcTagIntent.hex(bytes)

    /** True when reader mode should be on: the screen is in front, the capture step of an NFC trigger shows, and the phone can read. */
    fun readerWanted(s: AddTriggerState, resumed: Boolean, readiness: Readiness): Boolean =
        resumed && s.kind == TriggerKind.NFC && s.step == AddStep.CAPTURE && readiness == Readiness.READY

    /** The same tag read again within [REPEAT_MS] of the last read (a tag that stays on the phone, or a double report). */
    fun isRepeat(lastId: String?, lastAt: Long, id: String, now: Long): Boolean =
        lastId != null && lastId == id && now - lastAt in 0 until REPEAT_MS

    /** The name offered on the last step: the tag id and the device. Empty when neither is known. */
    fun suggestion(s: AddTriggerState): String =
        TriggerNameSuggestion.suggest(TriggerKind.NFC, s.captured, null, s.deviceName)

    /**
     * The entry for [s], enabled only when [turnOn] is set and a device is linked. [password] is the device password from the
     * link chain (null or blank: none).
     */
    fun entry(s: AddTriggerState, serverId: String?, serverName: String?, password: String?, turnOn: Boolean): NFCInfo =
        NFCInfo().apply {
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
