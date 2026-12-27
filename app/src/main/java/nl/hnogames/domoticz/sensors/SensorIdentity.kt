package nl.hnogames.domoticz.sensors

import nl.hnogames.domoticzapi.Containers.DevicesInfo
import nl.hnogames.domoticzapi.Containers.HardwareInfo
import nl.hnogames.domoticzapi.DomoticzValues
import org.json.JSONObject
import java.util.Random

/** A device the app made, as read back from the server. */
data class DeviceRef(val idx: Int, val hardwareIdx: Int, val type: String, val subType: String)

/** A row of the server's device list. */
class ListedDevice(
    val idx: Int,
    val hardwareIdx: Int,
    val hardwareName: String,
    val name: String,
    val type: String,
    val subType: String,
    /** Whether the server shows a switch as on; null when it says neither. */
    val on: Boolean? = null,
    /** Whether the device is "used", and the icon the user sees; null when the server does not say. */
    val used: Boolean? = null,
    val customImage: Int? = null,
) {
    /** Scenes and groups number their idx apart from devices. */
    val isScene: Boolean get() = type == DomoticzValues.Scene.Type.SCENE || type == DomoticzValues.Scene.Type.GROUP

    companion object {
        fun of(device: DevicesInfo): ListedDevice {
            val row = device.jsonObject?.let { runCatching { JSONObject(it) }.getOrNull() }
            fun number(key: String) = (row?.opt(key) as? Number)?.toInt()
            return ListedDevice(
                device.idx, device.hardwareID, device.hardwareName.orEmpty(), device.name.orEmpty(),
                device.type.orEmpty(), device.subType.orEmpty(), switchState(device.status),
                used = number("Used")?.let { it != 0 }, customImage = number("CustomImage"),
            )
        }

        fun switchState(status: String?): Boolean? = when {
            status.equals("On", ignoreCase = true) -> true
            status.equals("Off", ignoreCase = true) -> false
            else -> null
        }
    }
}

enum class Ownership { OWN, MISSING, DIFFERENT }

/** How this install knows its hardware and devices again. Names with the code are made and read only here. */
object SensorIdentity {
    private const val PREFIX = "Phone sensors: "
    private const val ALPHABET = "abcdefghijklmnopqrstuvwxyz0123456789"
    private const val CODE_LENGTH = 6
    private const val NAME_LENGTH = 40
    private val HARDWARE = Regex("^" + Regex.escape(PREFIX) + "(.*) \\[([a-z0-9]{$CODE_LENGTH})]$")

    fun newCode(random: Random): String =
        (1..CODE_LENGTH).map { ALPHABET[random.nextInt(ALPHABET.length)] }.joinToString("")

    /**
     * The phone's name as used in names: at most 40 characters, without what a server may change (control characters,
     * angle brackets, and "%" and "+" as Domoticz decodes the name of new hardware a second time) and without a leading
     * "$", which would hide the device in Domoticz.
     */
    fun cleanName(phoneName: String): String {
        val kept = phoneName.filterNot { it.isISOControl() || it == '<' || it == '>' || it == '%' || it == '+' }
            .trim().trimStart('$').trim()
        val count = kept.codePointCount(0, kept.length)
        val cut = if (count <= NAME_LENGTH) kept else kept.substring(0, kept.offsetByCodePoints(0, NAME_LENGTH)).trim()
        return cut.ifEmpty { "Phone" }
    }

    fun hardwareName(phoneName: String, code: String): String = "$PREFIX${cleanName(phoneName)} [$code]"

    fun deviceName(phoneName: String, sensor: PhoneSensor): String = "${cleanName(phoneName)} ${sensor.deviceLabel}"

    /** The names which an earlier version of the app made this sensor's device with. */
    fun formerNames(phoneName: String, sensor: PhoneSensor): List<String> =
        sensor.formerLabels.map { "${cleanName(phoneName)} $it" }

    /** The install code in a hardware name; null for any other hardware, also one the user renamed. */
    fun codeOf(hardwareName: String): String? = HARDWARE.find(hardwareName)?.groupValues?.get(2)

    fun phoneNameOf(hardwareName: String): String? = HARDWARE.find(hardwareName)?.groupValues?.get(1)

    fun ownHardware(hardware: List<HardwareInfo>, code: String): HardwareInfo? =
        hardware.firstOrNull { codeOf(it.name) == code }

    /** Hardware of another install, or of this phone before it was installed again. */
    fun foreignHardware(hardware: List<HardwareInfo>, code: String): List<HardwareInfo> =
        hardware.filter { val other = codeOf(it.name); other != null && other != code }

    /** A device which was asked for before, and whose reply got lost. */
    fun existingDevice(listed: List<ListedDevice>, hardwareIdx: Int, name: String, sensor: PhoneSensor): ListedDevice? =
        listed.firstOrNull {
            !it.isScene && it.hardwareIdx == hardwareIdx && it.name == name &&
                it.type == sensor.type.replyType && it.subType == sensor.type.replySubType
        }

    /**
     * Only an [Ownership.OWN] device may be written to. Idx and type alone prove nothing, as a restored or rebuilt server
     * gives them to other devices: the hardware also has to carry [code], or the device still the [name] it was made
     * with. Renaming either one keeps it own.
     */
    fun check(stored: DeviceRef, name: String, code: String, listed: List<ListedDevice>): Ownership {
        val found = listed.filter { !it.isScene && it.idx == stored.idx }
        if (found.isEmpty()) return Ownership.MISSING
        val own = found.all {
            it.hardwareIdx == stored.hardwareIdx && it.type == stored.type && it.subType == stored.subType &&
                codeOf(it.hardwareName).let { found -> found == code || (found == null && it.name == name) }
        }
        return if (own) Ownership.OWN else Ownership.DIFFERENT
    }
}
