package nl.hnogames.domoticz.sensors

import nl.hnogames.domoticzapi.Containers.HardwareInfo

/** Why a request did not do what it should. */
enum class DeviceFailure { SIGN_IN, FORBIDDEN, REJECTED, NO_CONNECTION, SERVER_ERROR, ADDRESS_CHANGED, REDIRECTED, FAILED }

/** Only the kind of failure: a server's message can quote names and values. */
class DeviceException(val failure: DeviceFailure) : Exception(failure.name)

/** What a run asks of one server. Every call blocks and throws [DeviceException]. */
interface VirtualDevices {
    /** A two-factor code is being waited for: then nothing is sent at all. */
    fun signInAwaited(): Boolean

    /** The location in the server's configuration, asked from the server now; null when it has none there. */
    fun home(): Position?

    /** The location in the server's forecast configuration, for servers which leave it out of the other one. */
    fun forecastHome(): Position?

    fun hardware(): List<HardwareInfo>

    /** Whether the account is an administrator, asked from the server now. */
    fun admin(): Boolean

    /** Those of [idx] which exist. */
    fun devices(idx: List<Int>): List<ListedDevice>

    fun allDevices(): List<ListedDevice>

    /** Adds virtual hardware and gives its idx. */
    fun addHardware(name: String): Int

    fun createDevice(hardwareIdx: Int, name: String, type: SensorDeviceType): Int

    /** The scheme, host and port a request would go to now, or null when that cannot be told. */
    fun origin(): String?

    /** With an [origin], nothing is sent when the request would go to another one. */
    fun update(idx: Int, value: SensorValue, origin: String? = null)

    /** Gives a switch its [icon] and [name]. Leaves it used. */
    fun setIcon(idx: Int, name: String, icon: Int)

    /** Makes a device "not used". It stays on the server, with its history. */
    fun setUnused(idx: Int)

    /**
     * Also hidden devices and those of disabled hardware: those of [idx] which exist, or every device without [idx].
     * For deciding what may be deleted.
     */
    fun completeDevices(idx: List<Int> = emptyList()): List<ListedDevice>

    /** Deletes the device with its history. */
    fun deleteDevice(idx: Int)

    /** Deletes the hardware with everything in it. */
    fun deleteHardware(idx: Int)
}
