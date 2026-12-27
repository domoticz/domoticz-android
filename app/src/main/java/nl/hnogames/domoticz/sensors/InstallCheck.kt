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
     * Nothing is forgotten before [markPending] is written, and it becomes the marker after the forget: a process which
     * dies in between forgets again at the next start.
     */
    fun check(
        store: SensorStore, marked: Boolean, pending: Boolean, updated: Boolean,
        mark: () -> Boolean, markPending: () -> Boolean, markDone: () -> Boolean,
    ): Boolean {
        if (marked) return true
        // data which cannot be read is never used, and can only be reset
        val foreign = (pending || !updated) && store.hasData() && store.state() != null
        if (!pending) {
            if (!foreign) return mark()
            if (!markPending()) return false
        }
        if (foreign && !store.forgetInstall()) return false
        return markDone()
    }

    fun run(app: Context, store: SensorStore): Boolean = try {
        val marker = File(app.noBackupFilesDir, MARKER)
        val pending = File(app.noBackupFilesDir, "$MARKER.pending")
        val info = app.packageManager.getPackageInfo(app.packageName, 0)
        check(
            store, marker.exists(), pending.exists(), info.firstInstallTime != info.lastUpdateTime,
            mark = { marker.createNewFile() || marker.exists() },
            markPending = { pending.createNewFile() || pending.exists() },
            markDone = { pending.renameTo(marker) },
        )
    } catch (e: Exception) {
        Log.e(TAG, "Check failed: ${e.javaClass.simpleName}")
        false
    }
}
