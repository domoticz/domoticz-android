package nl.hnogames.domoticz.sensors

/** What the user's answers on the page change in a server's record. The next run acts on it. */
object SensorActions {
    /** The hardware of an earlier install or another phone is used from now on. */
    fun continueWith(record: ServerRecord, phone: FoundPhone): ServerRecord = record.copy(
        code = SensorIdentity.codeOf(phone.name), hardwareName = phone.name, hardwareIdx = phone.idx,
        devices = emptyMap(), found = emptyList(), addAsNew = false, creationRefused = false,
    )

    fun addAsNewPhone(record: ServerRecord): ServerRecord = record.copy(found = emptyList(), addAsNew = true)

    /** The sensor's device is made, or found again, by the next run. */
    fun createAgain(record: ServerRecord, sensor: PhoneSensor): ServerRecord =
        record.copy(devices = record.devices - sensor)

    /**
     * The user turned the sensor on: a device which was made and never seen may be asked for again.
     */
    fun turnedOn(record: ServerRecord, sensor: PhoneSensor): ServerRecord = if (record.devices[sensor]?.ref != null) {
        record
    } else {
        record.changed(sensor) { it.copy(createdIdx = null, refusals = 0, refusedAt = 0) }
    }

    /** For hardware which is gone or no longer ours. */
    fun startOver(): ServerRecord = ServerRecord()

    /** A sign-in or new server settings. With [newSettings] the account can be another one. */
    fun signInChanged(record: ServerRecord, newSettings: Boolean): ServerRecord =
        tryAgain(record).copy(accepted = record.accepted && !newSettings)

    /** Ends every pause: after a refused sign-in, refused creating or a refused device. */
    fun tryAgain(record: ServerRecord): ServerRecord = record.copy(
        authFailures = 0, failedAt = 0, creationRefused = false, hardwareRefusals = 0, hardwareRefusedAt = 0,
        failedRuns = 0, failedRunAt = 0,
        devices = record.devices.mapValues { it.value.copy(refusals = 0, refusedAt = 0) },
    )
}
