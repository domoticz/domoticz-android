package nl.hnogames.domoticz.sensors

import com.google.android.gms.tasks.Task
import com.google.android.gms.tasks.TaskCompletionSource
import com.google.android.gms.wearable.WearableListenerService

/** Answers the phone when it asks for the sensors of the watch. The watch never sends them by itself. */
class WatchSensorService : WearableListenerService() {
    override fun onRequest(nodeId: String, path: String, request: ByteArray): Task<ByteArray>? {
        if (path != WatchAnswer.REQUEST_PATH) return null
        val answer = TaskCompletionSource<ByteArray>()
        WatchReader(applicationContext).read { answer.setResult(it.encode()) }
        return answer.task
    }
}
