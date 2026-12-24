package nl.hnogames.domoticz.triggers.routine

import org.junit.Assert.assertEquals
import org.junit.Test

class OldTriggerBackupsTest {
    private val backups = setOf(
        "nfc_tags_before_routines_unparsed_backup",
        "qr_codes_before_routines_2_unparsed_backup",
        "wifi_discarded_unparsed_backup",
        "bluetooth_discarded_3_unparsed_backup",
        "beacon_unparsed_backup",
        "geofence_locations_before_routines_unparsed_backup",
        "speech_commands_discarded_unparsed_backup",
        "lastWifiConnection_before_routines_unparsed_backup",
        "lastWifiConnection_discarded_unparsed_backup",
        RoutineStore.CLAIMS_KEY + "_before_routines_unparsed_backup",
    )
    private val others = setOf(
        RoutineStore.KEY, RoutineStore.CODES_KEY, RoutineStore.backupKey(RoutineStore.KEY),
        RoutineStore.backupKey(RoutineStore.CODES_KEY), "remote_servers", "nfc_tags_unparsed_backup_note", "my_wifi_unparsed_backup",
    )
    private val all: Map<String, Any?> = (backups + others).associateWith { "x" }

    @Test fun exactlyTheBackupsOfTheOldTriggersMayGo() {
        assertEquals(backups, OldTriggerBackups.deletable(all, UpgradeResult.Nothing))
        assertEquals(backups, OldTriggerBackups.deletable(all, UpgradeResult.Migrated(1)))
    }

    @Test fun nothingGoesWhileTheConversionIsNotFinished() {
        val none = emptySet<String>()
        assertEquals(none, OldTriggerBackups.deletable(all, UpgradeResult.Failed))
        assertEquals(none, OldTriggerBackups.deletable(all, UpgradeResult.Waiting(UpgradeWait.NO_SERVER)))
        assertEquals(none, OldTriggerBackups.deletable(all + ("nfc_tags" to "[]"), UpgradeResult.Nothing))
        assertEquals(none, OldTriggerBackups.deletable(all + ("lastWifiConnection" to "x"), UpgradeResult.Nothing))
    }
}
