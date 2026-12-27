package nl.hnogames.domoticz.sensors

import android.content.Context
import android.util.Log
import java.io.File

/**
 * Finds sensor data which came from another phone. Backup rules keep it out of a transfer, but not every transfer tool
 * follows them. A marker which no backup or transfer copies says that the data belongs to this install.
 */
object InstallCheck {
    private const val TAG = "InstallCheck"
    private const val MARKER = "phone_sensors_install"

    /**
     * Without the marker: an updated install keeps its data, as it was there before there was a marker. A first install
     * which already has data got it from elsewhere. False when this has to be done again.
     *
     * Nothing is forgotten before the marker is written: without it, every start would forget again.
     */
    fun check(
        store: SensorStore, marked: Boolean, updated: Boolean, mark: () -> Boolean, unmark: () -> Unit,
    ): Boolean {
        if (marked) return true
        if (!mark()) return false
        // data which cannot be read is never used, and can only be reset
        if (!updated && store.hasData() && store.state() != null && !store.forgetInstall()) {
            unmark()
            return false
        }
        return true
    }

    fun run(app: Context, store: SensorStore): Boolean = try {
        val marker = File(app.noBackupFilesDir, MARKER)
        val info = app.packageManager.getPackageInfo(app.packageName, 0)
        check(
            store, marker.exists(), info.firstInstallTime != info.lastUpdateTime,
            mark = { marker.createNewFile() || marker.exists() },
            unmark = { marker.delete() },
        )
    } catch (e: Exception) {
        Log.e(TAG, "Check failed: ${e.javaClass.simpleName}")
        false
    }
}
